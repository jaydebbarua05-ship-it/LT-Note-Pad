
package com.lt.notepad;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import android.database.Cursor;
import android.provider.OpenableColumns;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebChromeClient;

import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {

    private WebView webView;
    private String pendingName;
    private String pendingContent;
    private boolean pageReady = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        webView = new WebView(this);
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);
        webView.getSettings().setAllowFileAccess(true);
        webView.getSettings().setAllowContentAccess(true);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                pageReady = true;
                deliverFile();
            }
        });

        webView.setWebChromeClient(new WebChromeClient());
        setContentView(webView);

        webView.loadUrl("file:///android_asset/site/index.html");

        handleFileIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleFileIntent(intent);
    }

    private void handleFileIntent(Intent intent) {
        if (intent == null) return;

        Uri uri = null;
        String action = intent.getAction();

        if (Intent.ACTION_VIEW.equals(action)) {
            uri = intent.getData();
        } else if (Intent.ACTION_SEND.equals(action)) {
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                uri = intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class);
            } else {
                uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            }

            if (uri == null) {
                CharSequence shared = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
                if (shared != null) {
                    pendingName = "Shared Note.txt";
                    pendingContent = shared.toString();
                    deliverFile();
                    return;
                }
            }
        }

        if (uri != null) readFile(uri);
    }

    private void readFile(Uri uri) {
        try {
            String name = "Opened File.txt";

            Cursor cursor = getContentResolver().query(
                uri, null, null, null, null
            );

            if (cursor != null) {
                try {
                    if (cursor.moveToFirst()) {
                        int index = cursor.getColumnIndex(
                            OpenableColumns.DISPLAY_NAME
                        );
                        if (index >= 0) {
                            name = cursor.getString(index);
                        }
                    }
                } finally {
                    cursor.close();
                }
            }

            InputStream input = getContentResolver().openInputStream(uri);
            if (input == null) return;

            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int count;

            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
            }

            input.close();

            pendingName = name;
            pendingContent = new String(
                output.toByteArray(),
                StandardCharsets.UTF_8
            );

            deliverFile();

        } catch (Exception e) {
            showError();
        }
    }

    private void deliverFile() {
        if (!pageReady || pendingContent == null || webView == null) return;

        String name = org.json.JSONObject.quote(pendingName);
        String content = org.json.JSONObject.quote(pendingContent);

        webView.evaluateJavascript(
            "window.receiveOpenedFile(" + name + "," + content + ");",
            null
        );

        pendingName = null;
        pendingContent = null;
    }

    private void showError() {
        if (webView != null) {
            webView.evaluateJavascript(
                "window.showMessage('Unable to open file');",
                null
            );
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
}
