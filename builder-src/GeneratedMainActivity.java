package com.tunacan.htmlapk;

import android.app.Activity;
import android.content.Intent;
import android.content.ClipData;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.database.Cursor;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.ValueCallback;
import android.util.Base64;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.util.ArrayList;
import org.json.JSONArray;

public class MainActivity extends Activity {
    private static final int REQUEST_BACKUP_FOLDER = 9201;
    private static final int REQUEST_WEB_FILE = 9202;
    private WebView web;
    private ValueCallback<Uri[]> fileChooserCallback;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(true);
        web.addJavascriptInterface(new BackupBridge(), "AndroidBackup");
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileChooserCallback != null) fileChooserCallback.onReceiveValue(null);
                fileChooserCallback = callback;
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
                intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false);
                try {
                    startActivityForResult(intent, REQUEST_WEB_FILE);
                } catch (Exception e) {
                    fileChooserCallback = null;
                    callback.onReceiveValue(null);
                    return false;
                }
                return true;
            }
        });
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_BACKUP_FOLDER) {
            boolean ok = resultCode == RESULT_OK && data != null && data.getData() != null;
            if (ok) {
                Uri tree = data.getData();
                int flags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                try { getContentResolver().takePersistableUriPermission(tree, flags); } catch (Exception ignored) {}
                getSharedPreferences("tunacan_backup", MODE_PRIVATE).edit().putString("tree_uri", tree.toString()).apply();
            }
            if (web != null) web.evaluateJavascript("window.__tcFolderSelected && window.__tcFolderSelected(" + (ok ? "true" : "false") + ")", null);
        } else if (requestCode == REQUEST_WEB_FILE && fileChooserCallback != null) {
            Uri[] results = null;
            if (resultCode == RESULT_OK && data != null) {
                if (data.getClipData() != null) {
                    ClipData clip = data.getClipData();
                    results = new Uri[clip.getItemCount()];
                    for (int i = 0; i < clip.getItemCount(); i++) results[i] = clip.getItemAt(i).getUri();
                } else if (data.getData() != null) {
                    results = new Uri[]{data.getData()};
                }
            }
            fileChooserCallback.onReceiveValue(results);
            fileChooserCallback = null;
        }
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    public class BackupBridge {
        private Uri folderUri() {
            String value = getSharedPreferences("tunacan_backup", MODE_PRIVATE).getString("tree_uri", "");
            if (value.isEmpty()) return null;
            try { return Uri.parse(value); } catch (Exception e) { return null; }
        }

        @JavascriptInterface
        public void selectFolder() {
            runOnUiThread(() -> {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                try { startActivityForResult(intent, REQUEST_BACKUP_FOLDER); }
                catch (Exception e) {
                    if (web != null) web.evaluateJavascript("window.__tcFolderSelected && window.__tcFolderSelected(false)", null);
                }
            });
        }

        @JavascriptInterface
        public boolean hasFolder() { return folderUri() != null; }

        @JavascriptInterface
        public String getFolderName() {
            Uri tree = folderUri();
            if (tree == null) return "";
            Uri doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
            try (Cursor c = getContentResolver().query(doc, new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst()) return c.getString(0);
            } catch (Exception ignored) {}
            return "Yedekleme klasörü";
        }

        private String safeName(String name) {
            if (name == null) return "yedek.json";
            String clean = name.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
            return clean.isEmpty() ? "yedek.json" : clean;
        }

        private Uri findFile(Uri tree, String name) {
            String parentId = DocumentsContract.getTreeDocumentId(tree);
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId);
            try (Cursor c = getContentResolver().query(children,
                    new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                    null, null, null)) {
                if (c != null) while (c.moveToNext()) {
                    if (name.equals(c.getString(1))) return DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0));
                }
            } catch (Exception ignored) {}
            return null;
        }

        @JavascriptInterface
        public String writeFile(String fileName, String base64Data) {
            Uri tree = folderUri();
            if (tree == null) return "ERROR:Önce yedekleme klasörü seçin.";
            try {
                String name = safeName(fileName);
                Uri file = findFile(tree, name);
                if (file == null) {
                    Uri parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
                    file = DocumentsContract.createDocument(getContentResolver(), parent, "application/octet-stream", name);
                }
                if (file == null) return "ERROR:Dosya oluşturulamadı.";
                byte[] bytes = Base64.decode(base64Data, Base64.DEFAULT);
                try (OutputStream out = getContentResolver().openOutputStream(file, "wt")) {
                    if (out == null) return "ERROR:Dosya yazılamadı.";
                    out.write(bytes);
                    out.flush();
                }
                return "OK";
            } catch (Exception e) { return "ERROR:" + e.getMessage(); }
        }

        @JavascriptInterface
        public String readFile(String fileName) {
            Uri tree = folderUri();
            if (tree == null) return "";
            Uri file = findFile(tree, safeName(fileName));
            if (file == null) return "";
            try (InputStream in = getContentResolver().openInputStream(file);
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                if (in == null) return "";
                byte[] buffer = new byte[8192];
                int count;
                while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
            } catch (Exception e) { return ""; }
        }

        @JavascriptInterface
        public String listFiles() {
            Uri tree = folderUri();
            JSONArray names = new JSONArray();
            if (tree == null) return names.toString();
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
            try (Cursor c = getContentResolver().query(children,
                    new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
                if (c != null) while (c.moveToNext()) names.put(c.getString(0));
            } catch (Exception ignored) {}
            return names.toString();
        }

        @JavascriptInterface
        public boolean deleteFile(String fileName) {
            Uri tree = folderUri();
            if (tree == null) return false;
            Uri file = findFile(tree, safeName(fileName));
            if (file == null) return false;
            try { return DocumentsContract.deleteDocument(getContentResolver(), file); }
            catch (Exception e) { return false; }
        }
    }
}
