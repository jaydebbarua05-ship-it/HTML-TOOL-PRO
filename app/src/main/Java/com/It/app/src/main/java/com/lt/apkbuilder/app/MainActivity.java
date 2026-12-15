package com.lt.mediaplayer;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.Context;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Build;
import android.provider.MediaStore;
import android.webkit.*;
import android.widget.Toast;
import android.util.Base64;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.MotionEvent;
import android.widget.FrameLayout;
import android.widget.VideoView;
import android.widget.MediaController;
import android.widget.TextView;
import android.graphics.Color;
import android.view.Gravity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.net.URL;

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

    private int previousRequestedOrientation =
        ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;

    private int previousSystemUiVisibility =
        View.SYSTEM_UI_FLAG_VISIBLE;

    private boolean navigationBarsVisible = false;

    private float touchDownX;
    private float touchDownY;

    private static final String WEBSITE_URL =
        "https://jaydebbarua05-ship-it.github.io/HTML-TOOL-PRO/";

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
        mediaTitle.setText("LT Media Player");
        mediaTitle.setBackgroundColor(Color.BLACK);

        FrameLayout.LayoutParams titleParams =
            new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            );

        mediaContainer.addView(
            mediaView,
            new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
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

        WebSettings settings = webView.getSettings();

        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setSupportMultipleWindows(false);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setLoadsImagesAutomatically(true);
        settings.setDatabaseEnabled(true);
        settings.setDefaultTextEncodingName("UTF-8");

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            settings.setMixedContentMode(
                WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            );
        }

        webView.addJavascriptInterface(
            new AndroidDownloader(),
            "AndroidDownloader"
        );

        webView.setWebViewClient(new WebViewClient() {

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

                customView = view;
                customViewCallback = callback;
                navigationBarsVisible = false;

                setRequestedOrientation(
                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                );

                webView.setVisibility(View.GONE);
                fullscreenContainer.setVisibility(View.VISIBLE);

                fullscreenContainer.addView(
                    customView,
                    new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                );

                // Screen touch par navigation buttons toggle honge.
                customView.setOnTouchListener((v, event) -> {

                    if (event.getAction() == MotionEvent.ACTION_DOWN) {
                        touchDownX = event.getX();
                        touchDownY = event.getY();
                    }

                    if (event.getAction() == MotionEvent.ACTION_UP) {

                        float dx = Math.abs(event.getX() - touchDownX);
                        float dy = Math.abs(event.getY() - touchDownY);

                        float touchLimit =
                            30 * getResources().getDisplayMetrics().density;

                        // Sirf tap par buttons toggle honge,
                        // swipe gesture ko disturb nahi karenge.
                        if (dx < touchLimit && dy < touchLimit) {
                            toggleNavigationBars();
                        }
                    }

                    // Video ke original touch controls ko kaam karne dein.
                    return false;
                });

                getWindow().addFlags(
                    WindowManager.LayoutParams.FLAG_FULLSCREEN
                );

                applyImmersiveMode();
            }

            @Override
            public void onHideCustomView() {
                hideCustomView();
            }

            @Override
            public void onPermissionRequest(PermissionRequest request) {
                runOnUiThread(() ->
                    request.grant(request.getResources())
                );
            }
        });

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

                DownloadManager.Request request =
                    new DownloadManager.Request(Uri.parse(url));

                String name = URLUtil.guessFileName(
                    url,
                    contentDisposition,
                    mimeType
                );

                request.setTitle(name);
                request.setDescription("Downloading...");

                request.setNotificationVisibility(
                    DownloadManager.Request
                    .VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                );

                String cookies =
                    CookieManager.getInstance().getCookie(url);

                if (cookies != null) {
                    request.addRequestHeader("Cookie", cookies);
                }

                if (userAgent != null) {
                    request.addRequestHeader(
                        "User-Agent",
                        userAgent
                    );
                }

                request.setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_DOWNLOADS,
                    name
                );

                manager.enqueue(request);

                showToast("Download started");

            } catch (Exception e) {
                showToast("Download failed");
            }
        });

        try {
            getAssets().open("index.html").close();
            webView.loadUrl("file:///android_asset/index.html");

        } catch (Exception e) {
            webView.loadUrl(WEBSITE_URL);
        }

        handleMediaIntent(getIntent());
    }

    // Fullscreen mein Back, Home aur Recent Apps chhupana.
    private void applyImmersiveMode() {

        navigationBarsVisible = false;

        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        );
    }

    // Screen touch par navigation buttons dikhana/chhupana.
    private void toggleNavigationBars() {

        if (customView == null) return;

        if (navigationBarsVisible) {

            applyImmersiveMode();

        } else {

            navigationBarsVisible = true;

            // Status bar hidden rahegi, neeche ke
            // Back, Home aur Recent Apps buttons dikhenge.
            getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            );
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);

        if (hasFocus && customView != null) {

            if (navigationBarsVisible) {
                getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                );
            } else {
                applyImmersiveMode();
            }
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
            showToast(
                "This media format may not be supported"
            );
            return true;
        });
    }

    private void handleMediaIntent(Intent intent) {

        if (intent == null) return;

        String action = intent.getAction();

        if (!Intent.ACTION_VIEW.equals(action)) return;

        Uri mediaUri = intent.getData();

        if (mediaUri == null) return;

        String mimeType = intent.getType();

        if (mimeType == null) {
            mimeType = getContentResolver().getType(mediaUri);
        }

        if (mimeType == null) mimeType = "";

        if (!mimeType.startsWith("video/") &&
            !mimeType.startsWith("audio/")) {

            showToast("Unsupported media file");
            return;
        }

        try {
            getContentResolver().takePersistableUriPermission(
                mediaUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            );
        } catch (Exception ignored) {}

        openMedia(mediaUri, mimeType);
    }

    private void openMedia(Uri uri, String mimeType) {

        try {
            mediaTitle.setText(
                mimeType.startsWith("audio/")
                    ? "LT Media Player - Audio"
                    : "LT Media Player - Video"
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
        handleMediaIntent(intent);
    }

    private void hideCustomView() {

        if (customView == null) return;

        fullscreenContainer.removeView(customView);
        fullscreenContainer.setVisibility(View.GONE);

        customView = null;
        navigationBarsVisible = false;

        webView.setVisibility(View.VISIBLE);

        getWindow().clearFlags(
            WindowManager.LayoutParams.FLAG_FULLSCREEN
        );

        getWindow().getDecorView().setSystemUiVisibility(
            previousSystemUiVisibility
        );

        setRequestedOrientation(
            previousRequestedOrientation
        );

        if (customViewCallback != null) {
            customViewCallback.onCustomViewHidden();
            customViewCallback = null;
        }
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
