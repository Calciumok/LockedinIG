package com.solomensajes;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.CookieManager;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

public class MainActivity extends Activity {
    private static final int ELEGIR_ARCHIVO = 1;

    private WebView web;
    private String script;
    private ValueCallback<Uri[]> pendiente;

    @Override
    protected void onCreate(Bundle estado) {
        super.onCreate(estado);
        script = leerScript();

        web = new WebView(this);
        FrameLayout raiz = new FrameLayout(this);
        raiz.setBackgroundColor(Color.BLACK);
        raiz.addView(web);
        ajustarABarras(raiz);
        setContentView(raiz);

        WebSettings ajustes = web.getSettings();
        ajustes.setJavaScriptEnabled(true);
        ajustes.setDomStorageEnabled(true);
        ajustes.setAllowFileAccess(false);
        CookieManager.getInstance().setAcceptCookie(true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView vista, WebResourceRequest peticion) {
                Uri url = peticion.getUrl();
                String esquema = url.getScheme();
                boolean https = "https".equalsIgnoreCase(esquema);
                // Los iframes (captcha al iniciar sesion) no abren el navegador
                if (!peticion.isForMainFrame()) return !https;
                if (https && (esDe(url, "instagram.com") || esDe(url, "facebook.com"))) return false;
                if (https || "http".equalsIgnoreCase(esquema)) abrirFuera(url);
                return true;
            }

            @Override
            public void onPageFinished(WebView vista, String direccion) {
                Uri url = Uri.parse(direccion);
                if ("https".equalsIgnoreCase(url.getScheme()) && esDe(url, "instagram.com")) {
                    vista.evaluateJavascript(script, null);
                }
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView vista, ValueCallback<Uri[]> respuesta,
                    FileChooserParams params) {
                responder(null);
                pendiente = respuesta;
                Intent elegir = new Intent(Intent.ACTION_GET_CONTENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*")
                        .putExtra(Intent.EXTRA_MIME_TYPES, new String[] {"image/*", "video/*"})
                        .putExtra(Intent.EXTRA_ALLOW_MULTIPLE,
                                params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE);
                try {
                    startActivityForResult(elegir, ELEGIR_ARCHIVO);
                } catch (ActivityNotFoundException e) {
                    responder(null);
                }
                return true;
            }
        });

        web.loadUrl("https://www.instagram.com/direct/inbox/");
    }

    // host igual al dominio o subdominio suyo
    private static boolean esDe(Uri url, String dominio) {
        String host = url.getHost();
        if (host == null) return false;
        host = host.toLowerCase(java.util.Locale.ROOT);
        return host.equals(dominio) || host.endsWith("." + dominio);
    }

    private void abrirFuera(Uri url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, url).addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (ActivityNotFoundException e) {
            // sin navegador: no se hace nada
        }
    }

    private String leerScript() {
        try (InputStream entrada = getAssets().open("solo-mensajes.user.js")) {
            ByteArrayOutputStream salida = new ByteArrayOutputStream();
            byte[] bloque = new byte[4096];
            int n;
            while ((n = entrada.read(bloque)) != -1) salida.write(bloque, 0, n);
            return "(function(){if(window.__solo)return;window.__solo=1;\n"
                    + salida.toString("UTF-8") + "\n})()";
        } catch (IOException e) {
            throw new IllegalStateException("Falta el userscript en assets", e);
        }
    }

    // Desde Android 11 se deja hueco a las barras y al teclado (obligatorio con edge-to-edge)
    private void ajustarABarras(View raiz) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return;
        raiz.setOnApplyWindowInsetsListener((vista, insets) -> {
            Insets hueco = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            vista.setPadding(hueco.left, hueco.top, hueco.right, hueco.bottom);
            return WindowInsets.CONSUMED;
        });
    }

    // Entrega la seleccion (o null si se cancela) y no deja callbacks colgados
    private void responder(Uri[] archivos) {
        if (pendiente == null) return;
        pendiente.onReceiveValue(archivos);
        pendiente = null;
    }

    @Override
    protected void onActivityResult(int codigo, int resultado, Intent datos) {
        super.onActivityResult(codigo, resultado, datos);
        if (codigo != ELEGIR_ARCHIVO) return;
        Uri[] archivos = null;
        if (resultado == RESULT_OK && datos != null) {
            ClipData varios = datos.getClipData();
            if (varios != null) {
                archivos = new Uri[varios.getItemCount()];
                for (int i = 0; i < archivos.length; i++) archivos[i] = varios.getItemAt(i).getUri();
            } else if (datos.getData() != null) {
                archivos = new Uri[] {datos.getData()};
            }
        }
        responder(archivos);
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onPause() {
        CookieManager.getInstance().flush();
        web.onPause(); // que no suene un video en segundo plano
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
    }

    @Override
    protected void onDestroy() {
        responder(null);
        web.destroy();
        super.onDestroy();
    }
}
