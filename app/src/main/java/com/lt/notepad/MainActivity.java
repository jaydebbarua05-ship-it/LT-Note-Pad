
package com.lt.notepad;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.*;
import android.database.Cursor;
import android.provider.OpenableColumns;
import android.util.Base64;

import java.io.*;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {
    WebView webView;
    byte[] saveBytes;
    ValueCallback<Uri[]> fileCallback;

    static final int OPEN_FILE = 101;
    static final int SAVE_FILE = 102;
    static final int WEB_FILE = 103;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        webView = new WebView(this);
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);
        webView.getSettings().setAllowFileAccess(true);
        webView.getSettings().setAllowContentAccess(true);

        webView.addJavascriptInterface(new Bridge(), "AndroidBridge");

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                deliverIncomingFile();
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(
                WebView view,
                ValueCallback<Uri[]> callback,
                FileChooserParams params
            ) {
                if (fileCallback != null)
                    fileCallback.onReceiveValue(null);

                fileCallback = callback;

                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                i.putExtra(Intent.EXTRA_MIME_TYPES,
                    new String[]{"text/html","text/plain","application/xhtml+xml"});

                startActivityForResult(i, WEB_FILE);
                return true;
            }
        });

        setContentView(webView);
        webView.loadUrl("file:///android_asset/site/index.html");

        if (state != null) webView.restoreState(state);

        handleIntent(getIntent());
    }

    class Bridge {
        @JavascriptInterface
        public void openFile() {
            runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                i.putExtra(Intent.EXTRA_MIME_TYPES,
                    new String[]{"text/html","text/plain","application/xhtml+xml"});
                startActivityForResult(i, OPEN_FILE);
            });
        }

        @JavascriptInterface
        public void saveFile(String name, String mime, String base64) {
            try {
                saveBytes = Base64.decode(base64, Base64.DEFAULT);

                runOnUiThread(() -> {
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType(mime == null ? "text/plain" : mime);
                    i.putExtra(Intent.EXTRA_TITLE,
                        name == null ? "My Note.txt" : name);
                    startActivityForResult(i, SAVE_FILE);
                });
            } catch (Exception e) {
                message("File preparation failed.");
            }
        }
    }

    void handleIntent(Intent intent) {
        if (intent == null) return;

        Uri uri = intent.getData();

        if (Intent.ACTION_VIEW.equals(intent.getAction()) && uri != null) {
            readFile(uri);
        } else if (Intent.ACTION_SEND.equals(intent.getAction())) {
            Uri stream = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (stream != null) readFile(stream);
            else {
                CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
                if (text != null) {
                    incoming("Shared Note.txt", text.toString());
                }
            }
        }
    }

    String displayName(Uri uri) {
        String name = "My Note.txt";
        Cursor c = null;
        try {
            c = getContentResolver().query(uri, null, null, null, null);
            if (c != null && c.moveToFirst()) {
                int col = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (col >= 0) name = c.getString(col);
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        return name;
    }

    void readFile(Uri uri) {
        try {
            InputStream in = getContentResolver().openInputStream(uri);
            if (in == null) {
                message("Cannot open file.");
                return;
            }

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            in.close();

            incoming(displayName(uri),
                new String(out.toByteArray(), StandardCharsets.UTF_8));

        } catch (Exception e) {
            message("File opening failed.");
        }
    }

    String pendingName, pendingContent;

    void incoming(String name, String content) {
        pendingName = name;
        pendingContent = content;
        deliverIncomingFile();
    }

    void deliverIncomingFile() {
        if (webView == null || pendingContent == null) return;

        String n = org.json.JSONObject.quote(pendingName);
        String c = org.json.JSONObject.quote(pendingContent);

        webView.evaluateJavascript(
            "window.receiveOpenedFile && window.receiveOpenedFile(" + n + "," + c + ");",
            null
        );

        pendingName = null;
        pendingContent = null;
    }

    void message(String text) {
        if (webView == null) return;
        String value = org.json.JSONObject.quote(text);
        webView.post(() -> webView.evaluateJavascript(
            "document.getElementById('message').textContent=" + value + ";",
            null
        ));
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);

        if (request == WEB_FILE) {
            if (fileCallback != null) {
                Uri[] resultUris = null;
                if (result == RESULT_OK && data != null && data.getData() != null)
                    resultUris = new Uri[]{data.getData()};
                fileCallback.onReceiveValue(resultUris);
                fileCallback = null;
            }
            return;
        }

        if (result != RESULT_OK || data == null || data.getData() == null) {
            if (request == SAVE_FILE) message("Save cancelled.");
            return;
        }

        if (request == OPEN_FILE) {
            readFile(data.getData());
        } else if (request == SAVE_FILE && saveBytes != null) {
            try {
                OutputStream out = getContentResolver().openOutputStream(data.getData());
                if (out == null) throw new IOException("Cannot open output");
                out.write(saveBytes);
                out.flush();
                out.close();
                message("File saved successfully.");
            } catch (Exception e) {
                message("File saving failed.");
            } finally {
                saveBytes = null;
            }
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        if (webView != null) webView.saveState(state);
        super.onSaveInstanceState(state);
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack())
            webView.goBack();
        else
            super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (fileCallback != null) fileCallback.onReceiveValue(null);
        if (webView != null) {
            webView.removeJavascriptInterface("AndroidBridge");
            webView.destroy();
        }
        super.onDestroy();
    }
}
