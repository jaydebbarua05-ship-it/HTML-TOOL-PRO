package com.lt.mediaplayer;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.Context;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Build;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.webkit.*;
import android.widget.Toast;
import android.util.Base64;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.MotionEvent;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.VideoView;
import android.widget.MediaController;
import android.widget.TextView;
import android.graphics.Color;
import android.view.Gravity;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {

    private WebView webView;
    private FrameLayout rootLayout;
    private FrameLayout fullscreenContainer;

    private FrameLayout mediaContainer;
    private VideoView mediaView;
    private MediaController mediaController;
    private TextView mediaTitle;

    private View customView;
    private WebChromeClient.CustomViewCallback customViewCallback;

    private ValueCallback<Uri[]> uploadCallback;

    private static final int FILE_REQUEST = 1001;
    private static final int MAX_TEXT_FILE_SIZE = 15 * 1024 * 1024;

    private String pendingDocumentText;
    private String pendingDocumentName;
    private boolean editorPageReady = false;

    private int previousRequestedOrientation =
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;

    private int previousSystemUiVisibility =
            View.SYSTEM_UI_FLAG_VISIBLE;

    private boolean previousFullscreenFlag = false;
    private boolean navigationBarsVisible = false;

    private float touchDownX;
    private float touchDownY;
    private boolean fullscreenTouchStarted = false;

    private final int touchSlop = 24;

    private static final String WEBSITE_URL =
            "https://jaydebbarua05-ship-it.github.io/JAYDEB-DIGITAL-APPS/";

    private static final String TRUSTED_HOST =
            "jaydebbarua05-ship-it.github.io";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().setFlags(
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        );

        rootLayout = new FrameLayout(this);

        webView = new WebView(this);
        fullscreenContainer = new FrameLayout(this);

        mediaContainer = new FrameLayout(this);
        mediaContainer.setBackgroundColor(Color.BLACK);
        mediaContainer.setVisibility(View.GONE);

        mediaView = new VideoView(this);

        mediaTitle = new TextView(this);
        mediaTitle.setTextColor(Color.WHITE);
        mediaTitle.setTextSize(18);
        mediaTitle.setGravity(Gravity.CENTER);
        mediaTitle.setText("LB MEDIA PLAYER");
        mediaTitle.setBackgroundColor(Color.BLACK);

        mediaContainer.addView(
                mediaView,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                )
        );

        FrameLayout.LayoutParams titleParams =
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.TOP
                );

        mediaContainer.addView(mediaTitle, titleParams);

        rootLayout.addView(
                webView,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                )
        );

        rootLayout.addView(
                mediaContainer,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                )
        );

        rootLayout.addView(
                fullscreenContainer,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                )
        );

        fullscreenContainer.setVisibility(View.GONE);

        setContentView(rootLayout);

        setupMediaPlayer();
        setupWebView();

        try {
            getAssets().open("index.html").close();
            webView.loadUrl("file:///android_asset/index.html");
        } catch (Exception e) {
            webView.loadUrl(WEBSITE_URL);
        }

        handleIncomingIntent(getIntent());
    }

    private void setupWebView() {

        WebSettings settings = webView.getSettings();

        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);

        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);

        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setSupportMultipleWindows(false);

        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setLoadsImagesAutomatically(true);
        settings.setDefaultTextEncodingName("UTF-8");

        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            settings.setMixedContentMode(
                    WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            );
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            settings.setSafeBrowsingEnabled(true);
        }

        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null);

        webView.addJavascriptInterface(
                new AndroidDownloader(),
                "AndroidDownloader"
        );

        webView.setWebViewClient(new WebViewClient() {

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);

                editorPageReady = true;
                deliverPendingDocument();
            }

            @Override
            public boolean shouldOverrideUrlLoading(
                    WebView view,
                    WebResourceRequest request) {

                return handleNavigation(
                        request.getUrl().toString()
                );
            }

            @Override
            public boolean shouldOverrideUrlLoading(
                    WebView view,
                    String url) {

                return handleNavigation(url);
            }

            @Override
            public void onReceivedError(
                    WebView view,
                    WebResourceRequest request,
                    WebResourceError error) {

                super.onReceivedError(view, request, error);

                if (request.isForMainFrame()) {
                    showToast("Page loading failed");
                }
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {

            @Override
            public boolean onShowFileChooser(
                    WebView view,
                    ValueCallback<Uri[]> callback,
                    FileChooserParams params) {

                if (uploadCallback != null) {
                    uploadCallback.onReceiveValue(null);
                }

                uploadCallback = callback;

                try {
                    Intent intent = params.createIntent();

                    startActivityForResult(
                            intent,
                            FILE_REQUEST
                    );

                    return true;

                } catch (Exception e) {

                    try {
                        Intent intent = new Intent(
                                Intent.ACTION_OPEN_DOCUMENT
                        );

                        intent.addCategory(
                                Intent.CATEGORY_OPENABLE
                        );

                        intent.setType("*/*");

                        intent.putExtra(
                                Intent.EXTRA_ALLOW_MULTIPLE,
                                true
                        );

                        startActivityForResult(
                                intent,
                                FILE_REQUEST
                        );

                        return true;

                    } catch (Exception ex) {

                        uploadCallback.onReceiveValue(null);
                        uploadCallback = null;

                        showToast("File selection failed");
                        return true;
                    }
                }
            }

            @Override
            public void onShowCustomView(
                    View view,
                    CustomViewCallback callback) {

                if (customView != null) {
                    callback.onCustomViewHidden();
                    return;
                }

                previousRequestedOrientation =
                        getRequestedOrientation();

                previousSystemUiVisibility =
                        getWindow().getDecorView()
                                .getSystemUiVisibility();

                previousFullscreenFlag =
                        (getWindow().getAttributes().flags
                                & WindowManager.LayoutParams.FLAG_FULLSCREEN) != 0;

                customView = view;
                customViewCallback = callback;

                navigationBarsVisible = false;

                setRequestedOrientation(
                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                );

                webView.setVisibility(View.GONE);

                fullscreenContainer.removeAllViews();
                fullscreenContainer.setVisibility(View.VISIBLE);

                fullscreenContainer.addView(
                        customView,
                        new FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                        )
                );

                getWindow().addFlags(
                        WindowManager.LayoutParams.FLAG_FULLSCREEN
                );

                applySystemBarsMode();
            }

            @Override
            public void onHideCustomView() {
                hideCustomView();
            }

            @Override
            public void onPermissionRequest(PermissionRequest request) {
                request.deny();
            }
        });

        // APK और सामान्य फाइल डाउनलोड सिस्टम
        webView.setDownloadListener((
                url,
                userAgent,
                contentDisposition,
                mimeType,
                contentLength
        ) -> {

            try {
                if (url == null ||
                        !(url.startsWith("https://") ||
                          url.startsWith("http://"))) {
                    showToast("Unsupported download link");
                    return;
                }

                DownloadManager manager =
                        (DownloadManager) getSystemService(
                                Context.DOWNLOAD_SERVICE
                        );

                if (manager == null) {
                    showToast("Download service unavailable");
                    return;
                }

                String name = getDownloadFileName(
                        url,
                        contentDisposition,
                        mimeType
                );

                boolean apkDownload = isApkDownload(
                        url,
                        name,
                        mimeType,
                        contentDisposition
                );

                if (apkDownload) {
                    name = normalizeApkFileName(name);
                }

                String extension = "";
                int dotIndex = name.lastIndexOf(".");

                if (dotIndex >= 0) {
                    extension = name.substring(dotIndex + 1)
                            .toLowerCase();
                }

                String finalMimeType;

                if (apkDownload) {
                    finalMimeType =
                            "application/vnd.android.package-archive";
                } else {
                    finalMimeType =
                            MimeTypeMap.getSingleton()
                                    .getMimeTypeFromExtension(extension);

                    if (finalMimeType == null) {
                        finalMimeType =
                                (mimeType != null && !mimeType.trim().isEmpty())
                                        ? mimeType
                                        : "application/octet-stream";
                    }
                }

                DownloadManager.Request request =
                        new DownloadManager.Request(Uri.parse(url));

                request.setTitle(name);
                request.setDescription("Downloading file...");
                request.setMimeType(finalMimeType);

                if (userAgent != null && !userAgent.isEmpty()) {
                    request.addRequestHeader("User-Agent", userAgent);
                }

                String cookies =
                        CookieManager.getInstance().getCookie(url);

                if (cookies != null) {
                    request.addRequestHeader("Cookie", cookies);
                }

                request.setNotificationVisibility(
                        DownloadManager.Request
                                .VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                );

                request.setDestinationInExternalPublicDir(
                        Environment.DIRECTORY_DOWNLOADS,
                        name
                );

                manager.enqueue(request);

                showToast("Download started: " + name);

            } catch (Exception e) {
                showToast("Download failed: " + e.getMessage());
            }
        });
    }

    // APK पहचानना: URL, फाइल नाम, MIME Type और Content-Disposition से
    private boolean isApkDownload(
            String url,
            String fileName,
            String mimeType,
            String contentDisposition
    ) {

        String mime = mimeType == null
                ? ""
                : mimeType.toLowerCase();

        String name = fileName == null
                ? ""
                : fileName.toLowerCase();

        String pathName = "";

        String disposition = contentDisposition == null
                ? ""
                : contentDisposition.toLowerCase();

        Uri uri = Uri.parse(url);

        try {
            String path = uri.getLastPathSegment();

            if (path != null) {
                pathName = Uri.decode(path).toLowerCase();
            }
        } catch (Exception ignored) {}

        if (mime.contains("android.package-archive")) {
            return true;
        }

        if (name.endsWith(".apk") ||
                pathName.endsWith(".apk") ||
                disposition.contains(".apk")) {
            return true;
        }

        String host = uri.getHost();

        // GitHub Raw से APK का नाम .bin आने पर भी APK पहचानें
        return host != null &&
                host.equalsIgnoreCase("raw.githubusercontent.com") &&
                (name.endsWith(".bin") || pathName.endsWith(".bin"));
    }

    // APK फाइल का नाम हमेशा .apk रखना
    private String normalizeApkFileName(String fileName) {

        String name = fileName;

        if (name == null || name.trim().isEmpty()) {
            name = "download.apk";
        }

        try {
            name = Uri.decode(name.trim());
        } catch (Exception ignored) {}

        name = name.substring(name.lastIndexOf("/") + 1);

        name = name.replaceAll(
                "[\\\\/:*?\"<>|]",
                "_"
        ).trim();

        String lower = name.toLowerCase();

        if (lower.endsWith(".apk.bin")) {
            name = name.substring(0, name.length() - 4);
        } else if (lower.endsWith(".bin")) {
            name = name.substring(0, name.length() - 4) + ".apk";
        } else if (!lower.endsWith(".apk")) {
            name += ".apk";
        }

        return name;
    }

    private String getDownloadFileName(
            String url,
            String contentDisposition,
            String mimeType
    ) {

        String name = null;

        if (contentDisposition != null) {

            java.util.regex.Matcher matcher =
                    java.util.regex.Pattern.compile(
                            "(?i)filename\\*=UTF-8''([^;]+)"
                    ).matcher(contentDisposition);

            if (matcher.find()) {
                name = Uri.decode(matcher.group(1).trim());
            }

            if (name == null || name.trim().isEmpty()) {

                matcher = java.util.regex.Pattern.compile(
                        "(?i)filename\\s*=\\s*\"?([^;\\\"]+)"
                ).matcher(contentDisposition);

                if (matcher.find()) {
                    name = matcher.group(1).trim();
                }
            }
        }

        if (name == null || name.trim().isEmpty()) {

            try {
                name = Uri.parse(url).getLastPathSegment();

                if (name != null) {
                    name = Uri.decode(name);
                }

            } catch (Exception ignored) {}
        }

        if (name == null || name.trim().isEmpty()) {
            name = URLUtil.guessFileName(
                    url,
                    contentDisposition,
                    mimeType
            );
        }

        if (name == null || name.trim().isEmpty()) {
            name = "download";
        }

        name = name.replaceAll(
                "[\\\\/:*?\"<>|]",
                "_"
        ).trim();

        if (!name.contains(".")) {

            String type = mimeType == null
                    ? ""
                    : mimeType.toLowerCase();

            if (type.contains("android.package-archive")) {
                name += ".apk";
            } else if (type.contains("video/mp4")) {
                name += ".mp4";
            } else if (type.contains("text/html")) {
                name += ".html";
            } else if (type.contains("text/plain")) {
                name += ".txt";
            } else if (type.contains("application/pdf")) {
                name += ".pdf";
            }
        }

        return name;
    }

    private boolean handleIncomingIntent(Intent intent) {

        if (intent == null) return false;

        if (!Intent.ACTION_VIEW.equals(intent.getAction())) {
            return false;
        }

        Uri uri = intent.getData();

        if (uri == null) return false;

        String mime = intent.getType();

        if (mime == null) {
            mime = getContentResolver().getType(uri);
        }

        if (mime == null) mime = "";

        String name = getDocumentName(uri);
        String lowerName = name.toLowerCase();

        boolean isTextDocument =
                mime.startsWith("text/") ||
                mime.equals("application/xhtml+xml") ||
                lowerName.endsWith(".html") ||
                lowerName.endsWith(".htm") ||
                lowerName.endsWith(".txt") ||
                lowerName.endsWith(".text");

        if (isTextDocument) {
            openTextDocument(uri, name);
            return true;
        }

        if (mime.startsWith("video/") ||
                mime.startsWith("audio/")) {

            openMedia(uri, mime);
            return true;
        }

        showToast("Unsupported file type");
        return true;
    }

    private String getDocumentName(Uri uri) {

        String name = "Opened Note";

        try (Cursor cursor = getContentResolver().query(
                uri,
                new String[]{OpenableColumns.DISPLAY_NAME},
                null,
                null,
                null
        )) {

            if (cursor != null && cursor.moveToFirst()) {

                int index = cursor.getColumnIndex(
                        OpenableColumns.DISPLAY_NAME
                );

                if (index >= 0) {

                    String result = cursor.getString(index);

                    if (result != null && !result.isEmpty()) {
                        name = result;
                    }
                }
            }

        } catch (Exception ignored) {}

        return name;
    }

    private void openTextDocument(Uri uri, String name) {

        showToast("Opening " + name);

        new Thread(() -> {

            try (InputStream input =
                         getContentResolver().openInputStream(uri);
                 ByteArrayOutputStream output =
                         new ByteArrayOutputStream()) {

                if (input == null) {
                    throw new Exception("Cannot read file");
                }

                byte[] buffer = new byte[8192];
                int count;
                int total = 0;

                while ((count = input.read(buffer)) != -1) {

                    total += count;

                    if (total > MAX_TEXT_FILE_SIZE) {
                        throw new Exception(
                                "File is larger than 15 MB"
                        );
                    }

                    output.write(buffer, 0, count);
                }

                String content = new String(
                        output.toByteArray(),
                        StandardCharsets.UTF_8
                );

                runOnUiThread(() -> {

                    pendingDocumentText = content;
                    pendingDocumentName = name;

                    mediaContainer.setVisibility(View.GONE);
                    webView.setVisibility(View.VISIBLE);

                    deliverPendingDocument();
                });

            } catch (Exception e) {

                runOnUiThread(() ->
                        showToast("Cannot open file: " + e.getMessage())
                );
            }

        }).start();
    }

    private void deliverPendingDocument() {

        if (!editorPageReady ||
                pendingDocumentText == null ||
                pendingDocumentName == null ||
                webView == null) {
            return;
        }

        final String content = pendingDocumentText;
        final String name = pendingDocumentName;

        pendingDocumentText = null;
        pendingDocumentName = null;

        String script =
                "if(typeof window.loadTextFromAndroid==='function'){" +
                "window.loadTextFromAndroid(" +
                JSONObject.quote(content) + "," +
                JSONObject.quote(name) +
                ");" +
                "}else{" +
                "console.error('LT Note Pad editor function not found');" +
                "}";

        webView.evaluateJavascript(script, result -> {

            if (result != null && result.contains("error")) {
                showToast("Editor could not load document");
            } else {
                showToast("File opened in LT Note Pad");
            }
        });
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {

        if (customView != null) {

            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {

                touchDownX = event.getX();
                touchDownY = event.getY();

                fullscreenTouchStarted = true;
            }

            boolean handled = super.dispatchTouchEvent(event);

            if (event.getActionMasked() == MotionEvent.ACTION_UP
                    && fullscreenTouchStarted
                    && customView != null) {

                float dx = Math.abs(event.getX() - touchDownX);
                float dy = Math.abs(event.getY() - touchDownY);

                float limit = Math.max(
                        touchSlop,
                        24 * getResources().getDisplayMetrics().density
                );

                if (dx < limit && dy < limit) {
                    toggleNavigationBars();
                }

                fullscreenTouchStarted = false;
            }

            if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                fullscreenTouchStarted = false;
            }

            return handled;
        }

        return super.dispatchTouchEvent(event);
    }

    private void applySystemBarsMode() {

        View decor = getWindow().getDecorView();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {

            WindowInsetsController controller =
                    getWindow().getInsetsController();

            if (controller != null) {

                controller.setSystemBarsBehavior(
                        WindowInsetsController
                                .BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                );

                controller.hide(
                        WindowInsets.Type.systemBars()
                );
            }

        } else {

            decor.setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            );
        }
    }

    private void showSystemBarsMode() {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {

            WindowInsetsController controller =
                    getWindow().getInsetsController();

            if (controller != null) {

                controller.setSystemBarsBehavior(
                        WindowInsetsController
                                .BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                );

                controller.hide(
                        WindowInsets.Type.statusBars()
                );

                controller.show(
                        WindowInsets.Type.navigationBars()
                );
            }

        } else {

            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            );
        }
    }

    private void toggleNavigationBars() {

        if (customView == null) return;

        if (navigationBarsVisible) {

            navigationBarsVisible = false;
            applySystemBarsMode();

        } else {

            navigationBarsVisible = true;
            showSystemBarsMode();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);

        if (hasFocus && customView != null) {

            if (navigationBarsVisible) {
                showSystemBarsMode();
            } else {
                applySystemBarsMode();
            }
        }
    }

    private void hideCustomView() {

        if (customView == null) return;

        View oldView = customView;

        customView = null;
        fullscreenTouchStarted = false;
        navigationBarsVisible = false;

        fullscreenContainer.removeView(oldView);
        fullscreenContainer.setVisibility(View.GONE);

        webView.setVisibility(View.VISIBLE);

        if (previousFullscreenFlag) {

            getWindow().addFlags(
                    WindowManager.LayoutParams.FLAG_FULLSCREEN
            );

        } else {

            getWindow().clearFlags(
                    WindowManager.LayoutParams.FLAG_FULLSCREEN
            );
        }

        getWindow().getDecorView().setSystemUiVisibility(
                previousSystemUiVisibility
        );

        setRequestedOrientation(previousRequestedOrientation);

        if (customViewCallback != null) {
            customViewCallback.onCustomViewHidden();
            customViewCallback = null;
        }
    }

    private void setupMediaPlayer() {

        mediaController = new MediaController(this);
        mediaController.setAnchorView(mediaView);

        mediaView.setMediaController(mediaController);

        mediaView.setOnPreparedListener(player -> {
            mediaView.start();
            mediaController.show();
        });

        mediaView.setOnCompletionListener(player ->
                showToast("Playback completed")
        );

        mediaView.setOnErrorListener((player, what, extra) -> {
            showToast("This media format may not be supported");
            return true;
        });
    }

    private void openMedia(Uri uri, String mimeType) {

        try {

            mediaTitle.setText(
                    mimeType.startsWith("audio/")
                            ? "LB MEDIA PLAYER - Audio"
                            : "LB MEDIA PLAYER - Video"
            );

            webView.setVisibility(View.GONE);
            mediaContainer.setVisibility(View.VISIBLE);

            mediaView.setVideoURI(uri);
            mediaView.requestFocus();

        } catch (Exception e) {

            mediaContainer.setVisibility(View.GONE);
            webView.setVisibility(View.VISIBLE);

            showToast("Unable to open media file");
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);

        handleIncomingIntent(intent);
    }

    private boolean handleNavigation(String url) {

        try {

            Uri uri = Uri.parse(url);

            String scheme = uri.getScheme();
            String host = uri.getHost();

            if ("file".equalsIgnoreCase(scheme) &&
                    url.startsWith("file:///android_asset/")) {
                return false;
            }

            if ("https".equalsIgnoreCase(scheme) &&
                    TRUSTED_HOST.equalsIgnoreCase(host)) {
                return false;
            }

            if ("http".equalsIgnoreCase(scheme) ||
                    "https".equalsIgnoreCase(scheme)) {

                Intent intent = new Intent(
                        Intent.ACTION_VIEW,
                        uri
                );

                try {
                    startActivity(intent);
                } catch (Exception e) {
                    showToast("Cannot open external link");
                }

                return true;
            }

            return true;

        } catch (Exception e) {
            return true;
        }
    }

    private class AndroidDownloader {

        @JavascriptInterface
        public void downloadApk(String downloadUrl, String fileName) {

            try {

                if (downloadUrl == null ||
                        downloadUrl.trim().isEmpty()) {
                    throw new Exception("APK download URL is empty");
                }

                Uri apkUri = Uri.parse(downloadUrl);

                String scheme = apkUri.getScheme();
                String host = apkUri.getHost();

                boolean trustedHost = host != null &&
                        (TRUSTED_HOST.equalsIgnoreCase(host) ||
                         "raw.githubusercontent.com".equalsIgnoreCase(host) ||
                         "github.com".equalsIgnoreCase(host) ||
                         host.toLowerCase().endsWith(".githubusercontent.com"));

                if (!"https".equalsIgnoreCase(scheme) || !trustedHost) {
                    throw new Exception("APK link is not trusted");
                }

                String urlName = apkUri.getLastPathSegment();

                if (urlName != null) {
                    urlName = Uri.decode(urlName);
                }

                String apkName = fileName;

                if (apkName == null || apkName.trim().isEmpty()) {
                    apkName = urlName;
                }

                if (apkName == null || apkName.trim().isEmpty()) {
                    apkName = "download.apk";
                }

                // इस method से डाउनलोड होने वाली फाइल APK ही है।
                // इसलिए नाम को हमेशा .apk में बदलें।
                apkName = normalizeApkFileName(apkName);

                showToast("Saving APK: " + apkName);

                DownloadManager manager = (DownloadManager)
                        getSystemService(Context.DOWNLOAD_SERVICE);

                if (manager == null) {
                    throw new Exception("Download service unavailable");
                }

                DownloadManager.Request request =
                        new DownloadManager.Request(apkUri);

                request.setTitle(apkName);
                request.setDescription("Downloading APK...");

                request.setMimeType(
                        "application/vnd.android.package-archive"
                );

                request.setNotificationVisibility(
                        DownloadManager.Request
                                .VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                );

                request.setDestinationInExternalPublicDir(
                        Environment.DIRECTORY_DOWNLOADS,
                        apkName
                );

                manager.enqueue(request);

                showToast("APK download started: " + apkName);

            } catch (Exception e) {
                showToast("APK download failed: " + e.getMessage());
            }
        }

        @JavascriptInterface
        public void saveBase64File(
                String base64,
                String fileName,
                String mimeType) {

            try {

                if (base64 == null || base64.isEmpty()) {
                    throw new Exception("Empty file data");
                }

                byte[] data = Base64.decode(
                        base64,
                        Base64.DEFAULT
                );

                if (data.length == 0) {
                    throw new Exception("File is empty");
                }

                if (data.length > 30 * 1024 * 1024) {
                    throw new Exception("File exceeds 30 MB limit");
                }

                String safeName = sanitizeFileName(fileName);

if (safeMimeType.toLowerCase().contains("android.package-archive")) {
    safeName = normalizeApkFileName(safeName);
}

                String safeMimeType =
                        (mimeType == null || mimeType.trim().isEmpty())
                                ? "application/octet-stream"
                                : mimeType;

                if (Build.VERSION.SDK_INT >= 29) {

                    saveUsingMediaStore(
                            data,
                            safeName,
                            safeMimeType
                    );

                } else {

                    saveUsingAppFolder(
                            data,
                            safeName
                    );
                }

                showToast("Download saved: " + safeName);

            } catch (Exception e) {
                showToast("Download failed: " + e.getMessage());
            }
        }
    }

    private String sanitizeFileName(String name) {

        if (name == null || name.trim().isEmpty()) {
            return "download.bin";
        }

        String safe = name.replaceAll(
                "[^a-zA-Z0-9._-]",
                "_"
        );

        if (safe.equals(".") || safe.equals("..")) {
            return "download.bin";
        }

        return safe;
    }

    private void saveUsingMediaStore(
            byte[] data,
            String fileName,
            String mimeType
    ) throws Exception {

        ContentValues values = new ContentValues();

        values.put(
                MediaStore.MediaColumns.DISPLAY_NAME,
                fileName
        );

        values.put(
                MediaStore.MediaColumns.MIME_TYPE,
                mimeType
        );

        values.put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS
        );

        values.put(
                MediaStore.MediaColumns.IS_PENDING,
                1
        );

        Uri uri = getContentResolver().insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                values
        );

        if (uri == null) {
            throw new Exception("Cannot create download file");
        }

        try {

            OutputStream out =
                    getContentResolver().openOutputStream(uri);

            if (out == null) {
                throw new Exception("Cannot open output file");
            }

            try (OutputStream stream = out) {
                stream.write(data);
                stream.flush();
            }

            ContentValues done = new ContentValues();

            done.put(
                    MediaStore.MediaColumns.IS_PENDING,
                    0
            );

            getContentResolver().update(
                    uri,
                    done,
                    null,
                    null
            );

        } catch (Exception e) {

            getContentResolver().delete(
                    uri,
                    null,
                    null
            );

            throw e;
        }
    }

    private void saveUsingAppFolder(
            byte[] data,
            String fileName
    ) throws Exception {

        File folder = getExternalFilesDir(
                Environment.DIRECTORY_DOWNLOADS
        );

        if (folder == null) {
            throw new Exception("Downloads folder unavailable");
        }

        if (!folder.exists() && !folder.mkdirs()) {
            throw new Exception("Cannot create download folder");
        }

        File file = new File(folder, fileName);

        try (FileOutputStream out =
                     new FileOutputStream(file)) {

            out.write(data);
            out.flush();
        }
    }

    private void showToast(String message) {

        runOnUiThread(() ->
                Toast.makeText(
                        MainActivity.this,
                        message,
                        Toast.LENGTH_LONG
                ).show()
        );
    }

    @Override
    protected void onActivityResult(
            int requestCode,
            int resultCode,
            Intent data) {

        super.onActivityResult(
                requestCode,
                resultCode,
                data
        );

        if (requestCode == FILE_REQUEST &&
                uploadCallback != null) {

            Uri[] results = null;

            if (resultCode == RESULT_OK && data != null) {

                results = WebChromeClient.FileChooserParams
                        .parseResult(resultCode, data);
            }

            uploadCallback.onReceiveValue(results);
            uploadCallback = null;
        }
    }

    @Override
    public void onBackPressed() {

        if (customView != null) {
            hideCustomView();
            return;
        }

        if (mediaContainer != null &&
                mediaContainer.getVisibility() == View.VISIBLE) {

            mediaView.stopPlayback();
            mediaContainer.setVisibility(View.GONE);
            webView.setVisibility(View.VISIBLE);
            return;
        }

        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {

        if (uploadCallback != null) {
            uploadCallback.onReceiveValue(null);
            uploadCallback = null;
        }

        if (mediaView != null) {
            mediaView.stopPlayback();
        }

        if (customView != null) {
            fullscreenContainer.removeView(customView);
            customView = null;
        }

        if (webView != null) {

            webView.removeJavascriptInterface(
                    "AndroidDownloader"
            );

            webView.destroy();
            webView = null;
        }

        super.onDestroy();
    }
}
