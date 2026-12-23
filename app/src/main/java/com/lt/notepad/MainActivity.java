
package com.lt.notepad;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebChromeClient;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebSettings;
import android.provider.OpenableColumns;
import android.database.Cursor;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.widget.Toast;

import java.io.InputStream;
import java.io.OutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {

    private WebView webView;
    private ValueCallback<Uri[]> fileCallback;
    private static final int FILE_PICKER = 1001;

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

        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new WebChromeClient() {

            @Override
            public boolean onShowFileChooser(
                WebView view,
                ValueCallback<Uri[]> callback,
                FileChooserParams params
            ) {
                if (fileCallback != null) {
                    fileCallback.onReceiveValue(null);
                }

                fileCallback = callback;

                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
                intent.putExtra(Intent.EXTRA_MIME_TYPES,
                    new String[]{
                        "text/html",
                        "text/plain",
                        "application/xhtml+xml"
                    }
                );

                startActivityForResult(intent, FILE_PICKER);
                return true;
            }
        });

        webView.addJavascriptInterface(
            new AndroidBridge(), "Android"
        );

        if (savedInstanceState == null) {
            webView.loadUrl(
                "file:///android_asset/site/index.html"
            );
            handleIncomingFile(getIntent());
        } else {
            webView.restoreState(savedInstanceState);
        }
    }

    private void handleIncomingFile(Intent intent) {
        if (intent == null) return;

        Uri uri = intent.getData();

        if (uri == null) return;

        if (!Intent.ACTION_VIEW.equals(intent.getAction())
            && !Intent.ACTION_SEND.equals(intent.getAction())) {
            return;
        }

        try {
            getContentResolver().takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
            );
        } catch (Exception ignored) {}

        webView.postDelayed(() -> {
            try {
                String content = readFile(uri);
                String name = getFileName(uri);

                String js =
                    "if(window.openExternalFile){" +
                    "window.openExternalFile(" +
                    JSONObjectEscape(name) + "," +
                    JSONObjectEscape(content) +
                    ");}";

                webView.evaluateJavascript(js, null);

            } catch (Exception e) {
                Toast.makeText(this,
                    "File open failed",
                    Toast.LENGTH_LONG).show();
            }
        }, 800);
    }

    private String readFile(Uri uri) throws IOException {
        InputStream input = getContentResolver()
            .openInputStream(uri);

        if (input == null) throw new IOException();

        ByteArrayOutputStream output =
            new ByteArrayOutputStream();

        byte[] buffer = new byte[8192];
        int count;

        while ((count = input.read(buffer)) != -1) {
            output.write(buffer, 0, count);
        }

        input.close();

        return output.toString("UTF-8");
    }

    private String getFileName(Uri uri) {
        String name = "document.txt";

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

        return name;
    }

    private String JSONObjectEscape(String value) {
        StringBuilder result = new StringBuilder("\"");

        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);

            switch (c) {
                case '"': result.append("\\\""); break;
                case '\\': result.append("\\\\"); break;
                case '\n': result.append("\\n"); break;
                case '\r': result.append("\\r"); break;
                case '\t': result.append("\\t"); break;
                default:
                    if (c < 32) {
                        result.append(String.format("\\u%04x", (int)c));
                    } else {
                        result.append(c);
                    }
            }
        }

        result.append("\"");
        return result.toString();
    }

    private class AndroidBridge {

        @JavascriptInterface
        public void saveFile(String fileName, String content, String mime) {
            runOnUiThread(() -> {
                try {
                    ContentValues values = new ContentValues();

                    values.put(MediaStore.MediaColumns.DISPLAY_NAME,
                        fileName);

                    values.put(MediaStore.MediaColumns.MIME_TYPE,
                        mime);

                    values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                        Environment.DIRECTORY_DOWNLOADS + "/LT Note Pad");

                    Uri uri = getContentResolver().insert(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        values
                    );

                    if (uri == null) throw new IOException();

                    OutputStream stream =
                        getContentResolver().openOutputStream(uri);

                    if (stream == null) throw new IOException();

                    stream.write(content.getBytes(
                        StandardCharsets.UTF_8
                    ));

                    stream.close();

                    Toast.makeText(MainActivity.this,
                        "File saved in Downloads",
                        Toast.LENGTH_LONG).show();

                } catch (Exception e) {
                    Toast.makeText(MainActivity.this,
                        "Save failed",
                        Toast.LENGTH_LONG).show();
                }
            });
        }

        @JavascriptInterface
        public void openFile() {
            runOnUiThread(() -> {
                Intent intent = new Intent(
                    Intent.ACTION_OPEN_DOCUMENT
                );

                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");

                intent.putExtra(Intent.EXTRA_MIME_TYPES,
                    new String[]{
                        "text/html",
                        "text/plain",
                        "application/xhtml+xml"
                    });

                startActivityForResult(intent, FILE_PICKER);
            });
        }
    }

    @Override
    protected void onActivityResult(
        int requestCode, int resultCode, Intent data
    ) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == FILE_PICKER) {

            if (fileCallback != null) {
                Uri[] result = null;

                if (resultCode == RESULT_OK && data != null
                    && data.getData() != null) {
                    result = new Uri[]{data.getData()};
                }

                fileCallback.onReceiveValue(result);
                fileCallback = null;
            }

            if (resultCode == RESULT_OK && data != null
                && data.getData() != null) {
                handlePickedFile(data.getData());
            }
        }
    }

    private void handlePickedFile(Uri uri) {
        try {
            String name = getFileName(uri);
            String content = readFile(uri);

            String js = "if(window.openExternalFile){" +
                "window.openExternalFile(" +
                JSONObjectEscape(name) + "," +
                JSONObjectEscape(content) +
                ");}";

            webView.evaluateJavascript(js, null);

        } catch (Exception e) {
            Toast.makeText(this,
                "Unable to open file",
                Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingFile(intent);
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        webView.saveState(state);
        super.onSaveInstanceState(state);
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
        if (fileCallback != null) {
            fileCallback.onReceiveValue(null);
            fileCallback = null;
        }

        if (webView != null) {
            webView.destroy();
        }

        super.onDestroy();
    }
}
