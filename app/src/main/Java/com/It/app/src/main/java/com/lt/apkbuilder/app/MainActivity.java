
package com.lt.apkbuilder.app;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.Context;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.webkit.*;
import android.widget.Toast;
import android.database.Cursor;
import android.util.Base64;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;

public class MainActivity extends Activity {

    private WebView webView;
    private ValueCallback<Uri[]> uploadCallback;
    private static final int FILE_REQUEST = 1001;

    private static final String WEBSITE_URL =
        "https://jaydebbarua05-ship-it.github.io/HTML-TOOL-PRO/";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        webView = new WebView(this);
        setContentView(webView);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);

        webView.addJavascriptInterface(
            new AndroidDownloader(),
            "AndroidDownloader"
        );

        webView.setWebViewClient(new WebViewClient());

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
                    return false;
                }
            }
        });

        webView.setDownloadListener((url, userAgent,
            contentDisposition, mimeType, contentLength) -> {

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

                DownloadManager.Request request =
                    new DownloadManager.Request(Uri.parse(url));

                String name = URLUtil.guessFileName(
                    url, contentDisposition, mimeType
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

                request.addRequestHeader("User-Agent", userAgent);
                request.setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_DOWNLOADS, name
                );

                manager.enqueue(request);
                showToast("Download started");

            } catch (Exception e) {
                showToast("Download failed: " + e.getMessage());
            }
        });

        webView.loadUrl(WEBSITE_URL);
    }

    private class AndroidDownloader {

        @JavascriptInterface
        public void saveBase64File(
            String base64,
            String fileName,
            String mimeType) {

            try {
                byte[] data = Base64.decode(base64, Base64.DEFAULT);

                if (data.length > 30 * 1024 * 1024) {
                    showToast("File is too large");
                    return;
                }

                String safeName = fileName.replaceAll(
                    "[^a-zA-Z0-9._-]", "_"
                );

                if (android.os.Build.VERSION.SDK_INT >= 29) {

                    ContentValues values = new ContentValues();
                    values.put(MediaStore.MediaColumns.DISPLAY_NAME, safeName);
                    values.put(
                        MediaStore.MediaColumns.MIME_TYPE,
                        mimeType == null ? "application/octet-stream" : mimeType
                    );
                    values.put(
                        MediaStore.MediaColumns.RELATIVE_PATH,
                        Environment.DIRECTORY_DOWNLOADS
                    );
                    values.put(MediaStore.MediaColumns.IS_PENDING, 1);

                    Uri uri = getContentResolver().insert(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        values
                    );

                    if (uri == null) {
                        throw new Exception("Cannot create download file");
                    }

                    try (OutputStream out =
                        getContentResolver().openOutputStream(uri)) {
                        if (out == null) {
                            throw new Exception("Cannot write file");
                        }
                        out.write(data);
                    }

                    ContentValues done = new ContentValues();
                    done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                    getContentResolver().update(uri, done, null, null);

                } else {

                    File folder = getExternalFilesDir(
                        Environment.DIRECTORY_DOWNLOADS
                    );

                    if (folder == null) {
                        throw new Exception("Downloads folder unavailable");
                    }

                    File file = new File(folder, safeName);

                    try (FileOutputStream out =
                        new FileOutputStream(file)) {
                        out.write(data);
                    }
                }

                showToast("Download saved: " + safeName);

            } catch (Exception e) {
                showToast("Download failed: " + e.getMessage());
            }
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

        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == FILE_REQUEST && uploadCallback != null) {
            Uri[] results = null;

            if (resultCode == RESULT_OK && data != null) {
                if (data.getData() != null) {
                    results = new Uri[]{data.getData()};
                } else if (data.getClipData() != null) {
                    int count = data.getClipData().getItemCount();
                    results = new Uri[count];

                    for (int i = 0; i < count; i++) {
                        results[i] = data.getClipData()
                            .getItemAt(i).getUri();
                    }
                }
            }

            uploadCallback.onReceiveValue(results);
            uploadCallback = null;
        }
    }

    @Override
    public void onBackPressed() {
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

        if (webView != null) {
            webView.removeJavascriptInterface("AndroidDownloader");
            webView.destroy();
            webView = null;
        }

        super.onDestroy();
    }
}
