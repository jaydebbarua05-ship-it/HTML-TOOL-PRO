
/**
 * HTML TOOL PRO API
 * Cloudflare Worker
 * Premium Payment + Admin Approval + APK Builder
 * ADMIN FREE PREMIUM ACCESS
 */

const MAX_TOTAL = 25 * 1024 * 1024;
const MAX_FILE = 18 * 1024 * 1024;

const UPI_ID = "7008220472@ptyes";
const PREMIUM_AMOUNT = 99;
const PREMIUM_DAYS = 30;

export default {
  async fetch(request, env) {
    const cors = {
      "Access-Control-Allow-Origin": env.APP_ORIGIN || "*",
      "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
      "Access-Control-Allow-Headers": "Content-Type, Authorization, apikey",
      "Access-Control-Max-Age": "86400",
      "Content-Type": "application/json"
    };

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: cors });
    }

    try {
      const url = new URL(request.url);
      const path = url.pathname;

      if (path === "/" && request.method === "GET") {
        return response({
          ok: true,
          service: "HTML TOOL PRO API"
        }, 200, cors);
      }

      if (path === "/api/config" && request.method === "GET") {
        return response({
          ok: true,
          upi_id: UPI_ID,
          amount: PREMIUM_AMOUNT,
          days: PREMIUM_DAYS
        }, 200, cors);
      }

      if (path === "/api/payment/submit" && request.method === "POST") {
        return await submitPayment(request, env, cors);
      }

      if (path === "/api/payment/my" && request.method === "GET") {
        return await myPayments(request, env, cors);
      }

      if (path === "/api/admin/payments" && request.method === "GET") {
        await requireAdmin(request, env);

        const data = await db(
          env,
          "premium_payments?select=*&status=eq.pending&order=created_at.desc",
          "GET"
        );

        return response({ ok: true, payments: data }, 200, cors);
      }

      if (path === "/api/admin/payment/decision" && request.method === "POST") {
        return await paymentDecision(request, env, cors);
      }

      if (path === "/api/build" && request.method === "POST") {
        const user = await requirePremium(request, env);
        return await build(request, env, cors, user);
      }

      if (path === "/api/status" && request.method === "GET") {
        return await status(url, env, cors);
      }

      if (path === "/api/download" && request.method === "GET") {
        return await download(url, env, cors);
      }

      return response({
        ok: false,
        error: "API not found"
      }, 404, cors);

    } catch (e) {
      return response({
        ok: false,
        error: e.message || "Server error"
      }, 500, cors);
    }
  }
};

function response(data, status, cors) {
  return new Response(JSON.stringify(data), {
    status,
    headers: cors
  });
}

/* =========================
   ADMIN ACCESS
========================= */

function isAdminUser(user, env) {
  const adminEmail = String(env.ADMIN_EMAIL || "")
    .trim()
    .toLowerCase();

  const userEmail = String(user.email || "")
    .trim()
    .toLowerCase();

  return Boolean(adminEmail && userEmail === adminEmail);
}

async function requireAdmin(request, env) {
  const user = await getUser(request, env);

  if (!isAdminUser(user, env)) {
    throw new Error("Admin access denied.");
  }

  return user;
}

/* =========================
   GITHUB CONFIG
========================= */

function config(env) {
  if (!env.GH_TOKEN || !env.GH_OWNER || !env.GH_REPO) {
    throw new Error("GitHub Cloudflare settings are missing.");
  }

  return {
    owner: env.GH_OWNER,
    repo: env.GH_REPO,
    branch: env.GH_BRANCH || "main",
    workflow: env.GH_WORKFLOW || "build-apk.yml",
    token: env.GH_TOKEN
  };
}

/* =========================
   SUPABASE CONFIG
========================= */

function supabaseConfig(env) {
  if (
    !env.SUPABASE_URL ||
    !env.SUPABASE_ANON_KEY ||
    !env.SUPABASE_SERVICE_ROLE_KEY
  ) {
    throw new Error("Supabase Cloudflare settings are missing.");
  }

  return {
    url: env.SUPABASE_URL.replace(/\/$/, ""),
    anon: env.SUPABASE_ANON_KEY,
    service: env.SUPABASE_SERVICE_ROLE_KEY
  };
}

async function getUser(request, env) {
  const s = supabaseConfig(env);
  const auth = request.headers.get("Authorization") || "";

  if (!auth.startsWith("Bearer ")) {
    throw new Error("Please login first.");
  }

  const r = await fetch(s.url + "/auth/v1/user", {
    headers: {
      "apikey": s.anon,
      "Authorization": auth
    }
  });

  if (!r.ok) {
    throw new Error("Login expired. Please login again.");
  }

  return await r.json();
}

/* =========================
   DATABASE
========================= */

async function db(env, path, method = "GET", body = null) {
  const s = supabaseConfig(env);

  const options = {
    method,
    headers: {
      "apikey": s.service,
      "Authorization": "Bearer " + s.service,
      "Content-Type": "application/json",
      "Prefer": "return=representation"
    }
  };

  if (body !== null) {
    options.body = JSON.stringify(body);
  }

  const r = await fetch(
    s.url + "/rest/v1/" + path,
    options
  );

  const text = await r.text();

  if (!r.ok) {
    throw new Error(
      "Database error: " + text.slice(0, 500)
    );
  }

  return text ? JSON.parse(text) : [];
}

/* =========================
   MEMBERSHIP
========================= */

async function membership(userId, env) {
  const rows = await db(
    env,
    "premium_members?select=status,expires_at&user_id=eq." +
    encodeURIComponent(userId),
    "GET"
  );

  if (!rows.length) return false;

  const m = rows[0];

  return (
    m.status === "active" &&
    m.expires_at &&
    new Date(m.expires_at).getTime() > Date.now()
  );
}

async function requirePremium(request, env) {
  const user = await getUser(request, env);

  // ADMIN: FREE PREMIUM ACCESS
  if (isAdminUser(user, env)) {
    return user;
  }

  // NORMAL USERS: PAID MEMBERSHIP REQUIRED
  if (!(await membership(user.id, env))) {
    throw new Error(
      "Premium membership required. Please activate Premium."
    );
  }

  return user;
}

/* =========================
   PAYMENT SUBMISSION
========================= */

async function submitPayment(request, env, cors) {
  const user = await getUser(request, env);
  const body = await request.json();

  const transactionId = String(
    body.transaction_id || ""
  ).trim();

  if (
    transactionId.length < 6 ||
    transactionId.length > 100
  ) {
    return response({
      ok: false,
      error: "Enter a valid transaction ID."
    }, 400, cors);
  }

  const existing = await db(
    env,
    "premium_payments?select=id&transaction_id=eq." +
    encodeURIComponent(transactionId),
    "GET"
  );

  if (existing.length) {
    return response({
      ok: false,
      error: "This transaction ID has already been submitted."
    }, 409, cors);
  }

  const inserted = await db(
    env,
    "premium_payments",
    "POST",
    {
      user_id: user.id,
      amount: PREMIUM_AMOUNT,
      transaction_id: transactionId,
      status: "pending"
    }
  );

  return response({
    ok: true,
    message: "Payment submitted. Waiting for admin verification.",
    payment: inserted[0] || null
  }, 200, cors);
}

/* =========================
   MY ACCOUNT / PAYMENT HISTORY
========================= */

async function myPayments(request, env, cors) {
  const user = await getUser(request, env);

  const payments = await db(
    env,
    "premium_payments?select=id,amount,transaction_id,status,created_at,verified_at&user_id=eq." +
    encodeURIComponent(user.id) +
    "&order=created_at.desc",
    "GET"
  );

  const admin = isAdminUser(user, env);

  // Admin gets free active Premium without a database membership row.
  if (admin) {
    return response({
      ok: true,
      payments,
      premium_active: true,
      admin_access: true,
      membership: {
        status: "active",
        started_at: new Date().toISOString(),
        expires_at: "2099-12-31T23:59:59.999Z",
        plan: "admin_free"
      }
    }, 200, cors);
  }

  const active = await membership(user.id, env);

  const members = await db(
    env,
    "premium_members?select=status,started_at,expires_at&user_id=eq." +
    encodeURIComponent(user.id),
    "GET"
  );

  return response({
    ok: true,
    payments,
    premium_active: active,
    admin_access: false,
    membership: members[0] || null
  }, 200, cors);
}

/* =========================
   ADMIN PAYMENT APPROVAL
========================= */

async function paymentDecision(request, env, cors) {
  await requireAdmin(request, env);

  const body = await request.json();

  const paymentId = String(body.payment_id || "");
  const decision = String(body.decision || "");

  if (!/^[0-9a-f-]{36}$/i.test(paymentId)) {
    return response({
      ok: false,
      error: "Invalid payment ID."
    }, 400, cors);
  }

  if (!["approved", "rejected"].includes(decision)) {
    return response({
      ok: false,
      error: "Invalid decision."
    }, 400, cors);
  }

  const rows = await db(
    env,
    "premium_payments?select=*&id=eq." +
    encodeURIComponent(paymentId),
    "GET"
  );

  if (!rows.length || rows[0].status !== "pending") {
    return response({
      ok: false,
      error: "Payment not found or already processed."
    }, 404, cors);
  }

  const payment = rows[0];

  if (decision === "approved") {
    const now = new Date();

    const expiry = new Date(
      now.getTime() + PREMIUM_DAYS * 86400000
    );

    const s = supabaseConfig(env);

    const memberResponse = await fetch(
      s.url + "/rest/v1/premium_members?on_conflict=user_id",
      {
        method: "POST",
        headers: {
          "apikey": s.service,
          "Authorization": "Bearer " + s.service,
          "Content-Type": "application/json",
          "Prefer": "resolution=merge-duplicates,return=representation"
        },
        body: JSON.stringify({
          user_id: payment.user_id,
          plan: "30_days",
          status: "active",
          started_at: now.toISOString(),
          expires_at: expiry.toISOString()
        })
      }
    );

    if (!memberResponse.ok) {
      const errorText = await memberResponse.text();

      throw new Error(
        "Membership activation failed: " +
        errorText.slice(0, 500)
      );
    }
  }

  await db(
    env,
    "premium_payments?id=eq." +
    encodeURIComponent(paymentId),
    "PATCH",
    {
      status: decision,
      verified_at: new Date().toISOString()
    }
  );

  return response({
    ok: true,
    message: decision === "approved"
      ? "Payment approved. Premium activated for 30 days."
      : "Payment rejected."
  }, 200, cors);
}

/* =========================
   GITHUB API
========================= */

async function gh(path, env, options = {}) {
  const c = config(env);

  const r = await fetch(
    "https://api.github.com" + path,
    {
      ...options,
      headers: {
        "Accept": "application/vnd.github+json",
        "Authorization": "Bearer " + c.token,
        "X-GitHub-Api-Version": "2022-11-28",
        "User-Agent": "HTML-TOOL-PRO",
        ...(options.headers || {})
      }
    }
  );

  if (!r.ok) {
    throw new Error(
      "GitHub API " + r.status + ": " +
      (await r.text()).slice(0, 500)
    );
  }

  return r;
}

function makeId() {
  const a = new Uint8Array(16);

  crypto.getRandomValues(a);

  return [...a]
    .map(x => x.toString(16).padStart(2, "0"))
    .join("");
}

function base64(bytes) {
  let s = "";

  for (let i = 0; i < bytes.length; i += 32768) {
    s += String.fromCharCode(
      ...bytes.subarray(i, i + 32768)
    );
  }

  return btoa(s);
}

async function upload(path, file, env) {
  const c = config(env);
  const bytes = new Uint8Array(
    await file.arrayBuffer()
  );

  await gh(
    `/repos/${c.owner}/${c.repo}/contents/${path}`,
    env,
    {
      method: "PUT",
      headers: {
        "Content-Type": "application/json"
      },
      body: JSON.stringify({
        message: "HTML TOOL PRO build input",
        content: base64(bytes),
        branch: c.branch
      })
    }
  );
}

/* =========================
   APK BUILD
========================= */

async function build(request, env, cors, user) {
  const c = config(env);
  const form = await request.formData();

  const type = String(
    form.get("content_type") || ""
  );

  const appType = String(
    form.get("app_type") || "normal"
  );

  const appName = String(
    form.get("app_name") || "My HTML App"
  );

  const packageName = String(
    form.get("package_name") || "com.example.myapp"
  );

  const version = String(
    form.get("version_name") || "1.0.0"
  );

  const websiteUrl = String(
    form.get("website_url") || ""
  );

  if (![
    "html",
    "url",
    "website_zip",
    "android_project_zip"
  ].includes(type)) {
    return response({
      ok: false,
      error: "Invalid build mode"
    }, 400, cors);
  }

  if (!["normal", "website"].includes(appType)) {
    return response({
      ok: false,
      error: "Invalid app type"
    }, 400, cors);
  }

  if (!/^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$/.test(packageName)) {
    return response({
      ok: false,
      error: "Invalid package name"
    }, 400, cors);
  }

  if (type === "url") {
    try {
      const u = new URL(websiteUrl);

      if (!["http:", "https:"].includes(u.protocol)) {
        throw new Error();
      }
    } catch {
      return response({
        ok: false,
        error: "Invalid website URL"
      }, 400, cors);
    }
  }

  const id = makeId();
  const folder = "build-input/" + id + "/";
  let total = 0;

  async function save(field, path, max) {
    const file = form.get(field);

    if (!(file instanceof File) || !file.size) {
      throw new Error("Please select " + field);
    }

    if (file.size > max) {
      throw new Error(field + " is too large");
    }

    total += file.size;

    if (total > MAX_TOTAL) {
      throw new Error("Total upload limit is 25 MB");
    }

    await upload(folder + path, file, env);
  }

  try {
    if (type === "html") {
      await save(
        "html_file",
        "website.html",
        2 * 1024 * 1024
      );
    }

    if (type === "website_zip") {
      await save(
        "website_zip",
        "website_zip.zip",
        MAX_FILE
      );
    }

    if (type === "android_project_zip") {
      await save(
        "android_project_zip",
        "android_project_zip.zip",
        MAX_FILE
      );
    }

    const icon = form.get("app_icon");

    if (icon instanceof File && icon.size) {
      const ext = (
        icon.name.split(".").pop() || "png"
      ).toLowerCase();

      if (!["png", "jpg", "jpeg", "webp"].includes(ext)) {
        throw new Error(
          "Icon must be PNG, JPG, JPEG or WEBP"
        );
      }

      await save(
        "app_icon",
        "icon/icon." + ext,
        5 * 1024 * 1024
      );
    }

    const images = form.getAll("images");

    for (const file of images) {
      if (!(file instanceof File) || !file.size) {
        continue;
      }

      total += file.size;

      if (total > MAX_TOTAL) {
        throw new Error("Total upload limit is 25 MB");
      }

      const name = file.name
        .split(/[\\/]/)
        .pop()
        .replace(/[^a-zA-Z0-9._-]/g, "_");

      await upload(
        folder + "images/" + name,
        file,
        env
      );
    }

    await gh(
      `/repos/${c.owner}/${c.repo}/actions/workflows/${c.workflow}/dispatches`,
      env,
      {
        method: "POST",
        headers: {
          "Content-Type": "application/json"
        },
        body: JSON.stringify({
          ref: c.branch,
          inputs: {
            content_type: type,
            app_type: appType,
            app_name: appName,
            package_name: packageName,
            version_name: version,
            build_id: id,
            website_url: type === "url"
              ? websiteUrl
              : ""
          }
        })
      }
    );

    return response({
      ok: true,
      build_id: id,
      message: "Build request submitted",
      user_id: user.id,
      admin_access: isAdminUser(user, env)
    }, 200, cors);

  } catch (e) {
    return response({
      ok: false,
      error: e.message
    }, 500, cors);
  }
}

/* =========================
   BUILD STATUS
========================= */

function validId(id) {
  return /^[a-f0-9]{32}$/.test(id || "");
}

async function findRun(id, env) {
  const c = config(env);

  const r = await gh(
    `/repos/${c.owner}/${c.repo}/actions/workflows/${c.workflow}/runs?per_page=100`,
    env
  );

  const data = await r.json();

  return (data.workflow_runs || []).find(run =>
    String(run.name || "").includes(id) ||
    String(run.display_title || "").includes(id)
  );
}

async function status(url, env, cors) {
  const id = url.searchParams.get("build_id");

  if (!validId(id)) {
    return response({
      ok: false,
      error: "Invalid build ID"
    }, 400, cors);
  }

  const run = await findRun(id, env);

  if (!run) {
    return response({
      ok: true,
      found: false,
      status: "queued"
    }, 200, cors);
  }

  return response({
    ok: true,
    found: true,
    build_id: id,
    status: run.status,
    conclusion: run.conclusion,
    run_url: run.html_url,
    run_id: run.id
  }, 200, cors);
}

/* =========================
   APK DOWNLOAD
========================= */

async function download(url, env, cors) {
  const id = url.searchParams.get("build_id");

  if (!validId(id)) {
    return response({
      ok: false,
      error: "Invalid build ID"
    }, 400, cors);
  }

  const c = config(env);
  const run = await findRun(id, env);

  if (
    !run ||
    run.status !== "completed" ||
    run.conclusion !== "success"
  ) {
    return response({
      ok: false,
      error: "Build is not successful yet"
    }, 409, cors);
  }

  // Find GitHub Release using build ID
  const releaseResponse = await gh(
    `/repos/${c.owner}/${c.repo}/releases/tags/apk-${id}`,
    env
  );

  const release = await releaseResponse.json();

  // Find direct APK asset
  const asset = (release.assets || []).find(a =>
    a.name.toLowerCase().endsWith(".apk") &&
    a.state === "uploaded"
  );

  if (!asset) {
    return response({
      ok: false,
      error: "APK file not found in GitHub Release"
    }, 404, cors);
  }

  // Download APK from GitHub Release asset API
  const file = await gh(
    `/repos/${c.owner}/${c.repo}/releases/assets/${asset.id}`,
    env,
    {
      headers: {
        "Accept": "application/octet-stream"
      }
    }
  );

  const headers = new Headers(cors);

  headers.set(
    "Content-Type",
    "application/vnd.android.package-archive"
  );

  headers.set(
    "Content-Disposition",
    `attachment; filename="${asset.name.replace(/["\r\n]/g, "_")}"`
  );

  headers.set("Cache-Control", "no-store");

  return new Response(file.body, {
    status: 200,
    headers
  });
}
