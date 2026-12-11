
const JSON_HEADERS = {
  "Content-Type": "application/json; charset=utf-8"
};

const MAX_TOTAL = 25 * 1024 * 1024;
const MAX_HTML = 2 * 1024 * 1024;
const MAX_ICON = 5 * 1024 * 1024;
const MAX_IMAGES = 20 * 1024 * 1024;
const IMAGE_EXT = /\.(png|jpe?g|webp|gif|svg|avif)$/i;

function json(data, status = 200, headers = {}) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { ...JSON_HEADERS, ...headers }
  });
}

function corsHeaders(request, env) {
  const origin = request.headers.get("Origin") || "";
  const allowed = String(env.APP_ORIGIN || "")
    .trim()
    .replace(/\/+$/, "");

  const allowOrigin =
    origin && (allowed === "*" || origin === allowed)
      ? origin
      : "null";

  return {
    "Access-Control-Allow-Origin": allowOrigin,
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type, Accept",
    "Access-Control-Expose-Headers": "Content-Disposition, Content-Type",
    "Access-Control-Max-Age": "86400",
    "Vary": "Origin"
  };
}

function withCors(response, cors) {
  const headers = new Headers(response.headers);

  for (const [key, value] of Object.entries(cors)) {
    headers.set(key, value);
  }

  return new Response(response.body, {
    status: response.status,
    statusText: response.statusText,
    headers
  });
}

function safeName(name) {
  const base = String(name || "image")
    .split(/[\\/]/)
    .pop()
    .replace(/[^A-Za-z0-9._-]/g, "_");

  if (!base || base === "." || base === "..") {
    throw new Error("Invalid filename");
  }

  return base.slice(0, 100);
}

function isFile(value) {
  return value &&
    typeof value.arrayBuffer === "function" &&
    typeof value.size === "number";
}

function b64(bytes) {
  let binary = "";
  const chunk = 0x8000;

  for (let i = 0; i < bytes.length; i += chunk) {
    binary += String.fromCharCode(
      ...bytes.subarray(i, i + chunk)
    );
  }

  return btoa(binary);
}

async function gh(env, path, options = {}) {
  if (!env.GH_TOKEN) {
    throw new Error("Cloudflare secret GH_TOKEN is missing");
  }

  if (!env.GH_OWNER || !env.GH_REPO) {
    throw new Error("GH_OWNER or GH_REPO is missing");
  }

  const response = await fetch(
    "https://api.github.com" + path,
    {
      ...options,
      headers: {
        "Authorization": "Bearer " + env.GH_TOKEN,
        "Accept": "application/vnd.github+json",
        "X-GitHub-Api-Version": "2022-11-28",
        "User-Agent": "HTML-TOOL-PRO",
        ...(options.headers || {})
      }
    }
  );

  if (!response.ok) {
    const body = await response.text();

    throw new Error(
      "GitHub API " + response.status + ": " + body.slice(0, 500)
    );
  }

  if (response.status === 204) return null;

  return response.json();
}

async function uploadFile(env, path, bytes, message) {
  const owner = env.GH_OWNER;
  const repo = env.GH_REPO;
  const branch = env.GH_BRANCH || "main";

  const encodedPath = path
    .split("/")
    .map(encodeURIComponent)
    .join("/");

  await gh(
    env,
    `/repos/${owner}/${repo}/contents/${encodedPath}`,
    {
      method: "PUT",
      headers: {
        "Content-Type": "application/json"
      },
      body: JSON.stringify({
        message,
        content: b64(bytes),
        branch
      })
    }
  );
}

function validateWebsiteUrl(value) {
  const websiteUrl = String(value || "").trim();

  if (!websiteUrl || websiteUrl.length > 2048) {
    throw new Error("Please enter a valid website URL.");
  }

  let parsed;

  try {
    parsed = new URL(websiteUrl);
  } catch {
    throw new Error("Invalid website URL.");
  }

  if (
    parsed.protocol !== "https:" &&
    parsed.protocol !== "http:"
  ) {
    throw new Error("Website URL must start with http:// or https://");
  }

  if (!parsed.hostname) {
    throw new Error("Website URL hostname is missing.");
  }

  return parsed.href;
}

async function build(request, env) {
  const form = await request.formData();

  const contentType = String(
    form.get("content_type") || "html"
  ).trim().toLowerCase();

  const appName = String(
    form.get("app_name") || ""
  ).trim();

  const packageName = String(
    form.get("package_name") || ""
  ).trim();

  const versionName = String(
    form.get("version_name") || ""
  ).trim();

  const html = String(form.get("html") || "");

  let websiteUrl = "";

  if (!["html", "url"].includes(contentType)) {
    return json({
      error: "Invalid content type. Use html or url."
    }, 400);
  }

  if (!appName || appName.length > 40) {
    return json({
      error: "App Name is required and must be 40 characters or fewer."
    }, 400);
  }

  if (
    !/^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$/.test(packageName)
  ) {
    return json({
      error: "Invalid Android package name."
    }, 400);
  }

  if (!/^\d+(\.\d+){0,2}$/.test(versionName)) {
    return json({
      error: "Invalid version name."
    }, 400);
  }

  let htmlBytes = new Uint8Array(0);

  if (contentType === "html") {
    if (!html.trim()) {
      return json({
        error: "HTML content is empty."
      }, 400);
    }

    htmlBytes = new TextEncoder().encode(html);

    if (htmlBytes.length > MAX_HTML) {
      return json({
        error: "HTML file exceeds 2 MB."
      }, 413);
    }
  }

  if (contentType === "url") {
    try {
      websiteUrl = validateWebsiteUrl(
        form.get("website_url")
      );
    } catch (error) {
      return json({
        error: error.message
      }, 400);
    }
  }

  const images = form.getAll("images").filter(
    file => isFile(file) && file.size > 0
  );

  const icon = form.get("icon");

  if (contentType === "url" && images.length > 0) {
    return json({
      error: "Website images are not uploaded in URL mode. The app opens the live website."
    }, 400);
  }

  let total = htmlBytes.length;
  let imageTotal = 0;

  if (isFile(icon) && icon.size > 0) {
    total += icon.size;
  }

  for (const file of images) {
    total += file.size;
    imageTotal += file.size;
  }

  if (
    total > MAX_TOTAL ||
    imageTotal > MAX_IMAGES
  ) {
    return json({
      error: "Uploaded files exceed the allowed size."
    }, 413);
  }

  if (
    isFile(icon) &&
    icon.size > MAX_ICON
  ) {
    return json({
      error: "App icon exceeds 5 MB."
    }, 413);
  }

  if (images.length > 30) {
    return json({
      error: "Maximum 30 images per build."
    }, 400);
  }

  const buildId = crypto.randomUUID().replace(/-/g, "");
  const base = `build-input/${buildId}`;

  // HTML mode: upload the website and its images.
  if (contentType === "html") {
    await uploadFile(
      env,
      `${base}/website.html`,
      htmlBytes,
      `Upload HTML TOOL PRO website ${buildId}`
    );

    for (const file of images) {
      const name = safeName(file.name);

      if (!IMAGE_EXT.test(name)) {
        throw new Error("Unsupported image type: " + name);
      }

      const bytes = new Uint8Array(
        await file.arrayBuffer()
      );

      await uploadFile(
        env,
        `${base}/images/${name}`,
        bytes,
        `Upload website image ${name} for ${buildId}`
      );
    }
  }

  // Optional app icon for both modes.
  if (isFile(icon) && icon.size > 0) {
    const type = icon.type || "";

    if (!["image/png", "image/jpeg", "image/webp"].includes(type)) {
      throw new Error("App icon must be PNG, JPG, or WebP.");
    }

    const ext =
      type === "image/png" ? "png" :
      type === "image/jpeg" ? "jpg" : "webp";

    const bytes = new Uint8Array(
      await icon.arrayBuffer()
    );

    await uploadFile(
      env,
      `${base}/icon/icon.${ext}`,
      bytes,
      `Store app icon ${buildId}`
    );
  }

  // Start the GitHub Actions APK build.
  await gh(
    env,
    `/repos/${env.GH_OWNER}/${env.GH_REPO}/actions/workflows/${encodeURIComponent(env.GH_WORKFLOW || "build-apk.yml")}/dispatches`,
    {
      method: "POST",
      headers: {
        "Content-Type": "application/json"
      },
      body: JSON.stringify({
        ref: env.GH_BRANCH || "main",
        inputs: {
          content_type: contentType,
          app_name: appName,
          package_name: packageName,
          version_name: versionName,
          build_id: buildId,
          website_url: contentType === "url" ? websiteUrl : ""
        }
      })
    }
  );

  return json({
    ok: true,
    build_id: buildId,
    content_type: contentType,
    message: "Files uploaded and GitHub Actions dispatched."
  });
}

function isBuildArtifact(item, buildId) {
  if (!item || item.expired) return false;

  return (
    item.name === `HTML-TOOL-PRO-${buildId}` ||
    item.name === `LT-APK-${buildId}`
  );
}

async function getBuildArtifact(env, run, buildId) {
  const data = await gh(
    env,
    `/repos/${env.GH_OWNER}/${env.GH_REPO}/actions/runs/${run.id}/artifacts`
  );

  return (data.artifacts || []).find(
    item => isBuildArtifact(item, buildId)
  ) || null;
}

async function findRun(env, buildId) {
  if (!/^[a-f0-9]{32}$/.test(buildId)) {
    throw new Error("Invalid build ID.");
  }

  const workflow = encodeURIComponent(
    env.GH_WORKFLOW || "build-apk.yml"
  );

  const data = await gh(
    env,
    `/repos/${env.GH_OWNER}/${env.GH_REPO}/actions/workflows/${workflow}/runs?event=workflow_dispatch&per_page=100`
  );

  const runs = data.workflow_runs || [];

  return runs.find(run => {
    const title = String(run.display_title || "");
    const name = String(run.name || "");

    return (
      title.includes(buildId) ||
      name.includes(buildId)
    );
  }) || null;
}

async function status(env, buildId) {
  const run = await findRun(env, buildId);

  if (!run) {
    return json({
      status: "queued",
      message: "Waiting for GitHub Actions to register the run."
    });
  }

  const result = {
    status: run.status,
    conclusion: run.conclusion,
    run_number: run.run_number
  };

  if (
    run.status === "completed" &&
    run.conclusion === "success"
  ) {
    const artifact = await getBuildArtifact(
      env,
      run,
      buildId
    );

    if (artifact) {
      result.artifact_id = artifact.id;
      result.artifact_name = artifact.name;
    } else {
      result.message =
        "Build succeeded, but its ZIP artifact was not found.";
    }
  }

  if (
    run.status === "completed" &&
    run.conclusion !== "success"
  ) {
    result.message = "GitHub Actions build failed.";
  }

  return json(result);
}

async function download(env, buildId) {
  const run = await findRun(env, buildId);

  if (
    !run ||
    run.status !== "completed" ||
    run.conclusion !== "success"
  ) {
    return json({
      error: "APK build is not complete or did not succeed."
    }, 409);
  }

  const artifact = await getBuildArtifact(
    env,
    run,
    buildId
  );

  if (!artifact) {
    return json({
      error: "Build artifact was not found. Check GitHub Actions artifact name."
    }, 404);
  }

  const response = await fetch(
    `https://api.github.com/repos/${env.GH_OWNER}/${env.GH_REPO}/actions/artifacts/${artifact.id}/zip`,
    {
      headers: {
        "Authorization": "Bearer " + env.GH_TOKEN,
        "Accept": "application/vnd.github+json",
        "X-GitHub-Api-Version": "2022-11-28",
        "User-Agent": "HTML-TOOL-PRO"
      },
      redirect: "follow"
    }
  );

  if (!response.ok) {
    const details = await response.text();

    return json({
      error: "Artifact download failed: HTTP " +
        response.status + ". " + details.slice(0, 300)
    }, 502);
  }

  return new Response(response.body, {
    status: 200,
    headers: {
      "Content-Type": "application/zip",
      "Content-Disposition":
        `attachment; filename="HTML-TOOL-PRO-${buildId}.zip"`,
      "Cache-Control": "no-store",
      "X-Content-Type-Options": "nosniff"
    }
  });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const cors = corsHeaders(request, env);

    if (request.method === "OPTIONS") {
      return new Response(null, {
        status: 204,
        headers: cors
      });
    }

    try {
      let response;

      if (
        url.pathname === "/" &&
        request.method === "GET"
      ) {
        response = json({
          ok: true,
          service: "HTML TOOL PRO API",
          status: "running"
        });
      } else if (
        url.pathname === "/api/health" &&
        request.method === "GET"
      ) {
        response = json({
          ok: true,
          service: "HTML TOOL PRO API",
          status: "running"
        });
      } else if (
        url.pathname === "/api/build" &&
        request.method === "POST"
      ) {
        response = await build(request, env);
      } else if (
        url.pathname === "/api/status" &&
        request.method === "GET"
      ) {
        response = await status(
          env,
          url.searchParams.get("build_id") || ""
        );
      } else if (
        url.pathname === "/api/download" &&
        request.method === "GET"
      ) {
        response = await download(
          env,
          url.searchParams.get("build_id") || ""
        );
      } else {
        response = json({
          error: "API route not found."
        }, 404);
      }

      return withCors(response, cors);

    } catch (error) {
      return withCors(
        json({
          error: error?.message || "Unexpected server error."
        }, 500),
        cors
      );
    }
  }
};
