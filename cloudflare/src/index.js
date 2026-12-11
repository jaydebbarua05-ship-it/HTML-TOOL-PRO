const JSON_HEADERS = {
  "Content-Type": "application/json; charset=utf-8"
};

const MAX_TOTAL = 25 * 1024 * 1024;
const MAX_HTML = 2 * 1024 * 1024;
const MAX_ICON = 5 * 1024 * 1024;
const MAX_IMAGES = 20 * 1024 * 1024;
const MAX_ARCHIVE = 18 * 1024 * 1024;

function json(data, status = 200, extra = {}) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { ...JSON_HEADERS, ...extra }
  });
}

function corsHeaders(request, env) {
  const origin = request.headers.get("Origin") || "";
  const allowed = env.APP_ORIGIN || "*";
  const allowOrigin = allowed === "*" || origin === allowed ? origin || "*" : "null";

  return {
    "Access-Control-Allow-Origin": allowOrigin,
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type, Authorization",
    "Access-Control-Max-Age": "86400",
    "Vary": "Origin"
  };
}

function safeName(name) {
  return String(name || "file")
    .replace(/[^a-zA-Z0-9._-]/g, "_")
    .slice(0, 100);
}

function randomId() {
  return crypto.randomUUID().replace(/-/g, "");
}

function base64(bytes) {
  let binary = "";
  const chunk = 0x8000;
  for (let i = 0; i < bytes.length; i += chunk) {
    binary += String.fromCharCode(...bytes.subarray(i, i + chunk));
  }
  return btoa(binary);
}

async function gh(env, path, options = {}) {
  if (!env.GH_TOKEN || !env.GH_OWNER || !env.GH_REPO) {
    throw new Error("GitHub Worker variables are missing.");
  }

  const response = await fetch(`https://api.github.com${path}`, {
    ...options,
    headers: {
      "Accept": "application/vnd.github+json",
      "Authorization": `Bearer ${env.GH_TOKEN}`,
      "X-GitHub-Api-Version": "2022-11-28",
      "User-Agent": "HTML-TOOL-PRO",
      ...(options.headers || {})
    }
  });

  const body = await response.text();
  let data;
  try {
    data = body ? JSON.parse(body) : {};
  } catch {
    data = { message: body };
  }

  if (!response.ok) {
    throw new Error(`GitHub API ${response.status}: ${data.message || body}`);
  }

  return data;
}

async function uploadFile(env, path, bytes, message) {
  const owner = env.GH_OWNER;
  const repo = env.GH_REPO;
  const branch = env.GH_BRANCH || "main";

  return gh(env, `/repos/${owner}/${repo}/contents/${path}`, {
    method: "PUT",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({
      message,
      content: base64(bytes),
      branch
    })
  });
}

async function dispatchWorkflow(env, inputs) {
  const owner = env.GH_OWNER;
  const repo = env.GH_REPO;
  const workflow = env.GH_WORKFLOW || "build-apk.yml";
  const branch = env.GH_BRANCH || "main";

  await gh(env, `/repos/${owner}/${repo}/actions/workflows/${workflow}/dispatches`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ ref: branch, inputs })
  });
}

function getExtension(name, fallback) {
  const match = String(name || "").match(/\.([a-zA-Z0-9]+)$/);
  return match ? match[1].toLowerCase() : fallback;
}

async function handleBuild(request, env) {
  const form = await request.formData();

  const contentType = String(form.get("content_type") || "");
  const appType = String(form.get("app_type") || "normal");
  const appName = String(form.get("app_name") || "My HTML App").trim();
  const packageName = String(form.get("package_name") || "com.example.myhtmlapp").trim();
  const versionName = String(form.get("version_name") || "1.0.0").trim();
  const websiteUrl = String(form.get("website_url") || "").trim();

  const validContentTypes = ["html", "url", "website_zip", "android_project_zip"];
  const validAppTypes = ["normal", "html_viewer", "media_player"];

  if (!validContentTypes.includes(contentType)) {
    return json({ error: "Invalid build type." }, 400);
  }

  if (!validAppTypes.includes(appType)) {
    return json({ error: "Invalid app type." }, 400);
  }

  if (!appName || appName.length > 60) {
    return json({ error: "App name must be 1–60 characters." }, 400);
  }

  if (!/^[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z][a-zA-Z0-9_]*)+$/.test(packageName)) {
    return json({ error: "Invalid Android package name." }, 400);
  }

  if (!/^[0-9A-Za-z][0-9A-Za-z._+-]{0,29}$/.test(versionName)) {
    return json({ error: "Invalid version name." }, 400);
  }

  const buildId = randomId();
  const prefix = `build-input/${buildId}/`;

  let total = 0;
  const addSize = (size, limit, label) => {
    total += size;
    if (size > limit) throw new Error(`${label} is too large.`);
    if (total > MAX_TOTAL) throw new Error("Total upload size is too large.");
  };

  try {
    if (contentType === "html") {
      const html = form.get("html_file");
      if (!(html instanceof File) || html.size === 0) {
        return json({ error: "Please upload an HTML file." }, 400);
      }

      addSize(html.size, MAX_HTML, "HTML file");
      const bytes = new Uint8Array(await html.arrayBuffer());
      await uploadFile(env, `${prefix}website.html`, bytes, `Upload HTML build ${buildId}`);

      const images = form.getAll("images").filter(x => x instanceof File && x.size > 0);
      let imageTotal = 0;

      for (const file of images) {
        imageTotal += file.size;
        if (imageTotal > MAX_IMAGES) throw new Error("Images total size exceeds 20 MB.");

        addSize(file.size, MAX_IMAGES, "Image");
        const ext = getExtension(file.name, "png");
        if (!["png", "jpg", "jpeg", "webp", "gif", "svg", "avif"].includes(ext)) {
          throw new Error(`Unsupported image type: ${file.name}`);
        }

        const bytes = new Uint8Array(await file.arrayBuffer());
        await uploadFile(
          env,
          `${prefix}images/${safeName(file.name)}`,
          bytes,
          `Upload image for build ${buildId}`
        );
      }
    }

    if (contentType === "url") {
      let parsed;
      try {
        parsed = new URL(websiteUrl);
      } catch {
        return json({ error: "Please enter a valid website URL." }, 400);
      }

      if (!["http:", "https:"].includes(parsed.protocol)) {
        return json({ error: "Only HTTP and HTTPS website URLs are supported." }, 400);
      }
    }

    if (contentType === "website_zip" || contentType === "android_project_zip") {
      const fieldName = contentType === "website_zip" ? "website_zip" : "android_project_zip";
      const archive = form.get(fieldName);

      if (!(archive instanceof File) || archive.size === 0) {
        return json({ error: "Please select the ZIP file." }, 400);
      }

      addSize(archive.size, MAX_ARCHIVE, "ZIP file");

      const bytes = new Uint8Array(await archive.arrayBuffer());
      await uploadFile(
        env,
        `${prefix}${fieldName}.zip`,
        bytes,
        `Upload ${fieldName} for build ${buildId}`
      );
    }

    if (contentType === "android_project_zip") {
      // The supplied Android project retains its own app name, package and icon.
    }

    if (contentType !== "android_project_zip") {
      const icon = form.get("app_icon");

      if (icon instanceof File && icon.size > 0) {
        addSize(icon.size, MAX_ICON, "App icon");

        const ext = getExtension(icon.name, "png");
        if (!["png", "jpg", "jpeg", "webp"].includes(ext)) {
          throw new Error("App icon must be PNG, JPG or WEBP.");
        }

        const bytes = new Uint8Array(await icon.arrayBuffer());
        await uploadFile(
          env,
          `${prefix}icon/icon.${ext}`,
          bytes,
          `Upload app icon for build ${buildId}`
        );
      }
    }

    await dispatchWorkflow(env, {
      content_type: contentType,
      app_type: appType,
      app_name: appName,
      package_name: packageName,
      version_name: versionName,
      build_id: buildId,
      website_url: websiteUrl
    });

    return json({
      ok: true,
      build_id: buildId,
      message: "Build request submitted."
    });
  } catch (error) {
    return json({ error: error.message || "Build request failed." }, 500);
  }
}

async function findRun(env, buildId) {
  const owner = env.GH_OWNER;
  const repo = env.GH_REPO;

  const data = await gh(
    env,
    `/repos/${owner}/${repo}/actions/runs?per_page=30`
  );

  const runs = data.workflow_runs || [];
  return runs.find(run =>
    String(run.display_title || "").includes(buildId) ||
    String(run.name || "").includes(buildId)
  ) || null;
}

async function handleStatus(url, env) {
  const buildId = url.searchParams.get("build_id") || "";

  if (!/^[a-f0-9]{32}$/.test(buildId)) {
    return json({ error: "Invalid build ID." }, 400);
  }

  try {
    const run = await findRun(env, buildId);

    if (!run) {
      return json({ ok: true, status: "queued", message: "Waiting for GitHub Actions." });
    }

    return json({
      ok: true,
      build_id: buildId,
      status: run.status,
      conclusion: run.conclusion,
      run_url: run.html_url,
      run_id: run.id
    });
  } catch (error) {
    return json({ error: error.message || "Status check failed." }, 500);
  }
}

async function handleDownload(url, env) {
  const buildId = url.searchParams.get("build_id") || "";

  if (!/^[a-f0-9]{32}$/.test(buildId)) {
    return json({ error: "Invalid build ID." }, 400);
  }

  try {
    const run = await findRun(env, buildId);

    if (!run) {
      return json({ error: "Build not found yet." }, 404);
    }

    if (run.status !== "completed" || run.conclusion !== "success") {
      return json({ error: "Build is not ready yet." }, 409);
    }

    const artifacts = await gh(
      env,
      `/repos/${env.GH_OWNER}/${env.GH_REPO}/actions/runs/${run.id}/artifacts`
    );

    const artifact = (artifacts.artifacts || []).find(item =>
      item.name === `HTML-TOOL-PRO-${buildId}` && !item.expired
    );

    if (!artifact) {
      return json({ error: "APK package artifact was not found." }, 404);
    }

    const downloadUrl = `https://api.github.com/repos/${env.GH_OWNER}/${env.GH_REPO}/actions/artifacts/${artifact.id}/zip`;

    const response = await fetch(downloadUrl, {
      headers: {
        "Authorization": `Bearer ${env.GH_TOKEN}`,
        "Accept": "application/vnd.github+json",
        "User-Agent": "HTML-TOOL-PRO"
      },
      redirect: "follow"
    });

    if (!response.ok) {
      return json({ error: `Artifact download failed: ${response.status}` }, 502);
    }

    return new Response(response.body, {
      headers: {
        "Content-Type": "application/zip",
        "Content-Disposition": `attachment; filename="HTML-TOOL-PRO-${buildId}.zip"`,
        "Cache-Control": "no-store"
      }
    });
  } catch (error) {
    return json({ error: error.message || "Download failed." }, 500);
  }
}

export default {
  async fetch(request, env) {
    const cors = corsHeaders(request, env);

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: cors });
    }

    const url = new URL(request.url);

    try {
      let response;

      if (url.pathname === "/" || url.pathname === "/api/health") {
        response = json({ ok: true, service: "HTML TOOL PRO API" });
      } else if (url.pathname === "/api/build" && request.method === "POST") {
        response = await handleBuild(request, env);
      } else if (url.pathname === "/api/status" && request.method === "GET") {
        response = await handleStatus(url, env);
      } else if (url.pathname === "/api/download" && request.method === "GET") {
        response = await handleDownload(url, env);
      } else {
        response = json({ error: "Not found." }, 404);
      }

      const headers = new Headers(response.headers);
      for (const [key, value] of Object.entries(cors)) {
        headers.set(key, value);
      }

      return new Response(response.body, {
        status: response.status,
        statusText: response.statusText,
        headers
      });
    } catch (error) {
      return json({ error: error.message || "Worker error." }, 500, cors);
    }
  }
};
