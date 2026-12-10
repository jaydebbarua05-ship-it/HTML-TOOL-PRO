
package com.lt.apkbuilder.app;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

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
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);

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
                    Intent intent = params.createIntent();
                    startActivityForResult(intent, FILE_REQUEST);
                    return true;
                } catch (Exception e) {
                    uploadCallback = null;
                    Toast.makeText(
                        MainActivity.this,
                        "File picker failed",
                        Toast.LENGTH_LONG
                    ).show();
                    return false;
                }
            }
        });

        webView.setDownloadListener(new DownloadListener() {
            @Override
            public void onDownloadStart(
                String url,
                String userAgent,
                String contentDisposition,
                String mimeType,
                long contentLength) {

                downloadFile(url, userAgent, contentDisposition, mimeType);
            }
        });

        webView.loadUrl(WEBSITE_URL);
    }

    private void downloadFile(
        String url,
        String userAgent,
        String contentDisposition,
        String mimeType) {

        try {
            if (url == null ||
                !(url.startsWith("https://") ||
                  url.startsWith("http://"))) {

                Toast.makeText(
                    this,
                    "Unsupported download link",
                    Toast.LENGTH_LONG
                ).show();
                return;
            }

            DownloadManager manager =
                (DownloadManager) getSystemService(
                    Context.DOWNLOAD_SERVICE
                );

            if (manager == null) {
                Toast.makeText(
                    this,
                    "Download service unavailable",
                    Toast.LENGTH_LONG
                ).show();
                return;
            }

            String fileName = URLUtil.guessFileName(
                url,
                contentDisposition,
                mimeType
            );

            DownloadManager.Request request =
                new DownloadManager.Request(Uri.parse(url));

            request.setTitle(fileName);
            request.setDescription("HTML TOOL PRO download");
            request.setNotificationVisibility(
                DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
            );

            request.setDestinationInExternalPublicDir(
                Environment.DIRECTORY_DOWNLOADS,
                fileName
            );

            if (mimeType != null) {
                request.setMimeType(mimeType);
            }

            if (userAgent != null) {
                request.addRequestHeader("User-Agent", userAgent);
            }

            String cookies =
                CookieManager.getInstance().getCookie(url);

            if (cookies != null) {
                request.addRequestHeader("Cookie", cookies);
            }

            manager.enqueue(request);

            Toast.makeText(
                this,
                "Download started. Check Downloads folder.",
                Toast.LENGTH_LONG
            ).show();

        } catch (Exception e) {
            Toast.makeText(
                this,
                "Download failed: " + e.getMessage(),
                Toast.LENGTH_LONG
            ).show();
        }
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
            webView.destroy();
            webView = null;
        }

        super.onDestroy();
    }
}
