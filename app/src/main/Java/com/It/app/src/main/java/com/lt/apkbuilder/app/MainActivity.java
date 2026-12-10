
package com.lt.apkbuilder.app;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.Context;
import android.content.ContentValues;
import android.content.Intent;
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
import android.widget.FrameLayout;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.net.URL;

public class MainActivity extends Activity {

    private WebView webView;
    private FrameLayout rootLayout;
    private FrameLayout fullscreenContainer;

    private View customView;
    private WebChromeClient.CustomViewCallback customViewCallback;

    private ValueCallback<Uri[]> uploadCallback;

    private static final int FILE_REQUEST = 1001;

    private static final String WEBSITE_URL =
        "https://jaydebbarua05-ship-it.github.io/HTML-TOOL-PRO/";

    private static final String TRUSTED_HOST =
        "jaydebbarua05-ship-it.github.io";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        rootLayout = new FrameLayout(this);

        webView = new WebView(this);
        fullscreenContainer = new FrameLayout(this);

        rootLayout.addView(
            webView,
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

        WebSettings settings = webView.getSettings();

        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);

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
                    startActivityForResult(
                        params.createIntent(),
                        FILE_REQUEST
                    );

                    return true;

                } catch (Exception e) {
                    uploadCallback = null;
                    callback.onReceiveValue(null);
                    showToast("File selection failed");
                    return true;
                }
            }

            // Video Full Screen support
            @Override
            public void onShowCustomView(
                View view,
                CustomViewCallback callback) {

                if (customView != null) {
                    callback.onCustomViewHidden();
                    return;
                }

                customView = view;
                customViewCallback = callback;

                webView.setVisibility(View.GONE);
                fullscreenContainer.setVisibility(View.VISIBLE);

                fullscreenContainer.addView(
                    customView,
                    new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                );

                getWindow().setFlags(
                    WindowManager.LayoutParams.FLAG_FULLSCREEN,
                    WindowManager.LayoutParams.FLAG_FULLSCREEN
                );
            }

            @Override
            public void onHideCustomView() {
                hideCustomView();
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
                showToast("Download failed: " + e.getMessage());
            }
        });

        webView.loadUrl(WEBSITE_URL);
    }

    private void hideCustomView() {

        if (customView == null) {
            return;
        }

        fullscreenContainer.removeView(customView);
        fullscreenContainer.setVisibility(View.GONE);

        customView = null;

        webView.setVisibility(View.VISIBLE);

        getWindow().clearFlags(
            WindowManager.LayoutParams.FLAG_FULLSCREEN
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

            if ("https".equalsIgnoreCase(scheme) &&
                TRUSTED_HOST.equalsIgnoreCase(host)) {

                return false;
            }

            if ("http".equalsIgnoreCase(scheme) ||
                "https".equalsIgnoreCase(scheme)) {

                showToast("External link opened in browser");

                Intent intent = new Intent(
                    Intent.ACTION_VIEW,
                    uri
                );

                startActivity(intent);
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
                showToast(
                    "Download failed: " + e.getMessage()
                );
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

                if (data.getData() != null) {

                    results = new Uri[]{
                        data.getData()
                    };

                } else if (data.getClipData() != null) {

                    int count =
                        data.getClipData().getItemCount();

                    results = new Uri[count];

                    for (int i = 0; i < count; i++) {

                        results[i] = data.getClipData()
                            .getItemAt(i)
                            .getUri();
                    }
                }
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
