package com.examia.app;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.ConsoleMessage;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.content.ContentValues;
import android.content.Intent;
import android.os.Environment;
import android.provider.MediaStore;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import android.net.Uri;
import android.widget.Button;
import android.widget.Toast;
import java.io.IOException;
import java.net.URL;

public class MainActivity extends Activity {

    private WebView webView;
    private Button saveAsWebAppButton;
    private static final String APP_URL = "https://yuniereltanke80-code.github.io/ExamIA/";
    private static final String PROGRAM_NAME = "ExamIA";
    private static final String FALLBACK_URL = "file:///android_asset/ExamIA.html";
    private static final int FILE_REQ = 1001;
    private ValueCallback<Uri[]> fileCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(
            WindowManager.LayoutParams.FLAG_FULLSCREEN,
            WindowManager.LayoutParams.FLAG_FULLSCREEN
        );
        // Prevenir capturas de pantalla y grabaciones durante exámenes
        getWindow().setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        );
        // Prevenir capturas de pantalla y grabaciones durante exámenes
        getWindow().setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        );

        setContentView(R.layout.activity_main);

        webView = findViewById(R.id.webView);
        saveAsWebAppButton = findViewById(R.id.addWebAppButton);

        setupWebView();

        saveAsWebAppButton.setOnClickListener(v -> {
            saveCurrentAppAsWebApp();
        });

        // Determinar URL a cargar
        String urlToLoad = APP_URL;

        // Si la app fue abierta con un deep link (enlace compartido)
        Intent intent = getIntent();
        if (intent != null && Intent.ACTION_VIEW.equals(intent.getAction())) {
            Uri data = intent.getData();
            if (data != null) {
                urlToLoad = data.toString();
            }
        }

        webView.loadUrl(urlToLoad);
    }

    private void setupWebView() {
        WebSettings settings = webView.getSettings();

        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setMediaPlaybackRequiresUserGesture(false);

        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);

        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);

        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                // Abrir enlaces externos (WhatsApp, etc.) en el navegador
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    if (url.contains("wa.me") || url.contains("whatsapp")) {
                        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                        startActivity(intent);
                        return true;
                    }
                    return false; // Cargar en el WebView
                }
                return super.shouldOverrideUrlLoading(view, url);
            }

            @Override
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                if (failingUrl != null && failingUrl.equals(APP_URL)) {
                    // Fallback a archivo local si no hay internet
                    view.loadUrl(FALLBACK_URL);
                }
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(ConsoleMessage consoleMessage) {
                return true;
            }

            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                try {
                    Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    String[] acc = params.getAcceptTypes();
                    boolean images = acc != null && acc.length > 0 && acc[0] != null && acc[0].startsWith("image");
                    intent.setType(images ? "image/*" : "*/*");
                    startActivityForResult(intent, FILE_REQ);
                } catch (Exception e) {
                    fileCallback = null;
                    return false;
                }
                return true;
            }

            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                runOnUiThread(() -> request.grant(request.getResources()));
            }
        });

        webView.addJavascriptInterface(new AndroidBridge(), "AndroidBridge");

        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null);
    }

    // ── Puente JS: guardar y compartir archivos (.json) desde la app ──
    public class AndroidBridge {
        @JavascriptInterface
        public String saveFile(String name, String content, String mime) {
            try {
                String finalName = cleanName(name);
                writeToDownloads(finalName, content, mime);
                return "OK:" + finalName;
            } catch (Exception e) {
                return "ERR:" + e.getClass().getSimpleName() + " " + e.getMessage();
            }
        }

        @JavascriptInterface
        public String shareFile(String name, String content, final String mime) {
            try {
                final String finalName = cleanName(name);
                final Uri uri = writeToDownloads(finalName, content, mime);
                runOnUiThread(() -> {
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType(mime);
                    send.putExtra(Intent.EXTRA_STREAM, uri);
                    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(send, "Compartir " + finalName));
                });
                return "OK:" + finalName;
            } catch (Exception e) {
                return "ERR:" + e.getClass().getSimpleName() + " " + e.getMessage();
            }
        }
    }

    private String cleanName(String name) {
        String n = name == null ? "" : name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        return n.isEmpty() ? "examia.json" : n;
    }

    private Uri writeToDownloads(String name, String content, String mime) throws Exception {
        ContentValues values = new ContentValues();
        values.put(MediaStore.Downloads.DISPLAY_NAME, name);
        values.put(MediaStore.Downloads.MIME_TYPE, mime);
        values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
        Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new Exception("MediaStore no creo el archivo");
        try (OutputStream os = getContentResolver().openOutputStream(uri)) {
            if (os == null) throw new Exception("No se pudo abrir el archivo");
            os.write(content.getBytes(StandardCharsets.UTF_8));
        }
        return uri;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == FILE_REQ) {
            if (fileCallback != null) {
                Uri[] results = null;
                if (resultCode == RESULT_OK && data != null) {
                    results = WebChromeClient.FileChooserParams.parseResult(resultCode, data);
                }
                fileCallback.onReceiveValue(results);
                fileCallback = null;
            }
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public void onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        webView.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        webView.onResume();
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.destroy();
        }
        super.onDestroy();
    }

    private void saveCurrentAppAsWebApp() {
        new android.app.AlertDialog.Builder(this)
            .setTitle("Guardar como Aplicación Web")
            .setMessage("¿Estás seguro de que deseas agregar este sitio web como aplicación a tu escritorio?")
            .setPositiveButton("Sí", (dialog, which) -> {
                showInstallInstructions();
            })
            .setNegativeButton("No", (dialog, which) -> {
                dialog.dismiss();
            })
            .show();
    }

    private void showInstallInstructions() {
        String message = "Para instalar cualquier sitio web como aplicación en Android:\n\n"
            + "1. Mantén presionado el botón de menú/acciones\n"
            + "2. Selecciona 'Agregar a la pantalla de inicio'\n"
            + "3. O visita a través de Firefox/Chrome y selecciona 'Instalar aplicación web'\n\n"
            + "El sitio actual será agregado como aplicación fácilmente.";

        new android.app.AlertDialog.Builder(this)
            .setTitle("Instalar como aplicación web")
            .setMessage(message)
            .setPositiveButton("Aceptar", (dialog, which) -> {
                Toast.makeText(this, "Puedes instalarlo manualmente ahora", Toast.LENGTH_LONG).show();
                dialog.dismiss();
            })
            .show();
    }
}
