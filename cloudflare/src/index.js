
/**
 * HTML TOOL PRO API
 * Cloudflare Worker
 */

const MAX_TOTAL = 25 * 1024 * 1024;
const MAX_FILE = 18 * 1024 * 1024;

export default {
  async fetch(request, env) {
    const cors = {
      "Access-Control-Allow-Origin": env.APP_ORIGIN || "*",
      "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
      "Access-Control-Allow-Headers": "Content-Type",
      "Content-Type": "application/json"
    };

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: cors });
    }

    try {
      const url = new URL(request.url);

      if (url.pathname === "/" && request.method === "GET") {
        return new Response(JSON.stringify({
          ok: true,
          service: "HTML TOOL PRO API"
        }), { headers: cors });
      }

      if (url.pathname === "/api/build" && request.method === "POST") {
        return await build(request, env, cors);
      }

      if (url.pathname === "/api/status" && request.method === "GET") {
        return await status(url, env, cors);
      }

      if (url.pathname === "/api/download" && request.method === "GET") {
        return await download(url, env, cors);
      }

      return response({ ok: false, error: "API not found" }, 404, cors);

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

async function gh(path, env, options = {}) {
  const c = config(env);

  const r = await fetch("https://api.github.com" + path, {
    ...options,
    headers: {
      "Accept": "application/vnd.github+json",
      "Authorization": "Bearer " + c.token,
      "X-GitHub-Api-Version": "2022-11-28",
      "User-Agent": "HTML-TOOL-PRO",
      ...(options.headers || {})
    }
  });

  if (!r.ok) {
    throw new Error("GitHub API " + r.status + ": " + (await r.text()).slice(0, 500));
  }

  return r;
}

function makeId() {
  const a = new Uint8Array(16);
  crypto.getRandomValues(a);
  return [...a].map(x => x.toString(16).padStart(2, "0")).join("");
}

function base64(bytes) {
  let s = "";
  for (let i = 0; i < bytes.length; i += 32768) {
    s += String.fromCharCode(...bytes.subarray(i, i + 32768));
  }
  return btoa(s);
}

async function upload(path, file, env) {
  const c = config(env);
  const bytes = new Uint8Array(await file.arrayBuffer());

  await gh(
    `/repos/${c.owner}/${c.repo}/contents/${path}`,
    env,
    {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        message: "HTML TOOL PRO build input",
        content: base64(bytes),
        branch: c.branch
      })
    }
  );
}

async function build(request, env, cors) {
  const c = config(env);
  const form = await request.formData();

  const type = String(form.get("content_type") || "");
  const appType = String(form.get("app_type") || "normal");
  const appName = String(form.get("app_name") || "My HTML App");
  const packageName = String(form.get("package_name") || "com.example.myapp");
  const version = String(form.get("version_name") || "1.0.0");
  const websiteUrl = String(form.get("website_url") || "");

  if (!["html", "url", "website_zip", "android_project_zip"].includes(type)) {
    return response({ ok: false, error: "Invalid build mode" }, 400, cors);
  }

  if (!["normal", "website"].includes(appType)) {
    return response({ ok: false, error: "Invalid app type" }, 400, cors);
  }

  if (!/^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$/.test(packageName)) {
    return response({ ok: false, error: "Invalid package name" }, 400, cors);
  }

  if (type === "url") {
    try {
      const u = new URL(websiteUrl);
      if (!["http:", "https:"].includes(u.protocol)) throw new Error();
    } catch {
      return response({ ok: false, error: "Invalid website URL" }, 400, cors);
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

    if (file.size > max) throw new Error(field + " is too large");

    total += file.size;
    if (total > MAX_TOTAL) throw new Error("Total upload limit is 25 MB");

    await upload(folder + path, file, env);
  }

  try {
    if (type === "html") {
      await save("html_file", "website.html", 2 * 1024 * 1024);
    }

    if (type === "website_zip") {
      await save("website_zip", "website_zip.zip", MAX_FILE);
    }

    if (type === "android_project_zip") {
      await save("android_project_zip", "android_project_zip.zip", MAX_FILE);
    }

    const icon = form.get("app_icon");
    if (icon instanceof File && icon.size) {
      const ext = (icon.name.split(".").pop() || "png").toLowerCase();
      if (!["png", "jpg", "jpeg", "webp"].includes(ext)) {
        throw new Error("Icon must be PNG, JPG, JPEG or WEBP");
      }
      await save("app_icon", "icon/icon." + ext, 5 * 1024 * 1024);
    }

    const images = form.getAll("images");
    for (const file of images) {
      if (!(file instanceof File) || !file.size) continue;

      total += file.size;
      if (total > MAX_TOTAL) throw new Error("Total upload limit is 25 MB");

      const name = file.name.split(/[\\/]/).pop().replace(/[^a-zA-Z0-9._-]/g, "_");
      await upload(folder + "images/" + name, file, env);
    }

    await gh(
      `/repos/${c.owner}/${c.repo}/actions/workflows/${c.workflow}/dispatches`,
      env,
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          ref: c.branch,
          inputs: {
            content_type: type,
            app_type: appType,
            app_name: appName,
            package_name: packageName,
            version_name: version,
            build_id: id,
            website_url: type === "url" ? websiteUrl : ""
          }
        })
      }
    );

    return response({
      ok: true,
      build_id: id,
      message: "Build request submitted"
    }, 200, cors);

  } catch (e) {
    return response({ ok: false, error: e.message }, 500, cors);
  }
}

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
    return response({ ok: false, error: "Invalid build ID" }, 400, cors);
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

async function download(url, env, cors) {
  const id = url.searchParams.get("build_id");

  if (!validId(id)) {
    return response({ ok: false, error: "Invalid build ID" }, 400, cors);
  }

  const c = config(env);
  const run = await findRun(id, env);

  if (!run || run.status !== "completed" || run.conclusion !== "success") {
    return response({
      ok: false,
      error: "Build is not successful yet"
    }, 409, cors);
  }

  const ar = await gh(
    `/repos/${c.owner}/${c.repo}/actions/runs/${run.id}/artifacts`,
    env
  );

  const data = await ar.json();
  const artifact = (data.artifacts || []).find(a =>
    a.name === "HTML-TOOL-PRO-" + id && !a.expired
  );

  if (!artifact) {
    return response({ ok: false, error: "APK artifact not found" }, 404, cors);
  }

  const file = await gh(
    `/repos/${c.owner}/${c.repo}/actions/artifacts/${artifact.id}/zip`,
    env
  );

  const headers = new Headers(cors);
  headers.set("Content-Type", "application/zip");
  headers.set("Content-Disposition", `attachment; filename="HTML-TOOL-PRO-${id}.zip"`);

  return new Response(file.body, {
    status: 200,
    headers
  });
}
