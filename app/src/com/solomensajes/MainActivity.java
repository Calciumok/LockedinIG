package com.solomensajes;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.CookieManager;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    private static final int ELEGIR_ARCHIVO = 1;

    // Mismas rutas en las que el userscript no muestra su barra
    private static final Pattern SIN_BARRA = Pattern.compile(
            "^/(?:direct/t|accounts|reels?|tv|p|[^/]+/(?:reel|tv|p))(?:/|$)");
    private static final String[] ACCIONES = {"mensajes", "notificaciones", "perfil", "candado"};

    private WebView web;
    private FrameLayout tapa; // cubre la web mientras carga
    private int carga; // descarta respuestas del script de una carga anterior
    private final Runnable destapar = this::destapar;
    private LinearLayout barra;
    private final ImageButton[] botones = new ImageButton[ACCIONES.length];
    private boolean panelAbierto;
    private String script;
    private ValueCallback<Uri[]> pendiente;

    @Override
    protected void onCreate(Bundle estado) {
        super.onCreate(estado);
        script = leerScript();

        web = new WebView(this);
        LinearLayout raiz = new LinearLayout(this);
        raiz.setOrientation(LinearLayout.VERTICAL);
        raiz.setBackgroundColor(Color.BLACK);
        // No se usa INVISIBLE en el WebView: pararia requestAnimationFrame y el script
        tapa = new FrameLayout(this);
        tapa.setBackgroundColor(Color.BLACK);
        tapa.setClickable(true); // los toques no llegan a la web
        tapa.addView(new ProgressBar(this), new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        FrameLayout hueco = new FrameLayout(this);
        hueco.addView(web);
        hueco.addView(tapa);
        raiz.addView(hueco, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        barra = crearBarra();
        raiz.addView(barra, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                Math.round(56 * getResources().getDisplayMetrics().density)));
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
            public void onPageStarted(WebView vista, String direccion, Bitmap icono) {
                panelAbierto = false; // una carga completa cierra el panel
                tapar();
            }

            @Override
            public void onReceivedError(WebView vista, WebResourceRequest peticion, WebResourceError error) {
                if (peticion.isForMainFrame()) destapar();
            }

            // Tambien se llama con pushState
            @Override
            public void doUpdateVisitedHistory(WebView vista, String direccion, boolean recarga) {
                actualizarBarra(direccion);
            }

            @Override
            public void onPageFinished(WebView vista, String direccion) {
                if (!esInstagram(direccion)) {
                    destapar();
                    return;
                }
                int actual = carga;
                vista.evaluateJavascript(script, resultado -> {
                    if (actual != carga) return;
                    // Un momento para que el script oculte la barra de Instagram
                    tapa.removeCallbacks(destapar);
                    tapa.postDelayed(destapar, 300);
                });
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

    private void tapar() {
        carga++;
        tapa.setVisibility(View.VISIBLE);
        web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        tapa.removeCallbacks(destapar);
        tapa.postDelayed(destapar, 10000); // tope: nunca se queda tapado
    }

    private void destapar() {
        tapa.removeCallbacks(destapar);
        tapa.setVisibility(View.GONE);
        web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
    }

    // host igual al dominio o subdominio suyo
    private static boolean esDe(Uri url, String dominio) {
        String host = url.getHost();
        if (host == null) return false;
        host = host.toLowerCase(Locale.ROOT);
        return host.equals(dominio) || host.endsWith("." + dominio);
    }

    private static boolean esInstagram(String direccion) {
        if (direccion == null) return false;
        Uri url = Uri.parse(direccion);
        return "https".equalsIgnoreCase(url.getScheme()) && esDe(url, "instagram.com");
    }

    private LinearLayout crearBarra() {
        LinearLayout fila = new LinearLayout(this);
        fila.setBackgroundColor(0xFF111111);
        int[] iconos = {R.drawable.ic_mensajes, R.drawable.ic_avisos, R.drawable.ic_perfil,
                R.drawable.ic_candado};
        int[] textos = {R.string.mensajes, R.string.avisos, R.string.perfil, R.string.candado};
        TypedValue pulsacion = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, pulsacion, true);
        for (int i = 0; i < botones.length; i++) {
            int accion = i;
            ImageButton boton = new ImageButton(this);
            boton.setImageResource(iconos[i]);
            boton.setScaleType(ImageView.ScaleType.CENTER);
            boton.setColorFilter(0xFF888888);
            boton.setBackgroundResource(pulsacion.resourceId);
            boton.setContentDescription(getString(textos[i]));
            boton.setOnClickListener(v -> pulsar(accion));
            fila.addView(boton, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1));
            botones[i] = boton;
        }
        return fila;
    }

    private void pulsar(int accion) {
        if (!esInstagram(web.getUrl())) return;
        web.evaluateJavascript("window.__lockedin&&window.__lockedin." + ACCIONES[accion] + "()",
                resultado -> {
                    if (accion != 3) return;
                    panelAbierto = "true".equals(resultado);
                    actualizarBarra(web.getUrl());
                });
    }

    private void actualizarBarra(String direccion) {
        String camino = esInstagram(direccion) ? Uri.parse(direccion).getPath() : null;
        String ruta = camino == null ? null : camino.toLowerCase(Locale.ROOT);
        if (ruta == null || SIN_BARRA.matcher(ruta).find()) {
            panelAbierto = false;
            barra.setVisibility(View.GONE);
            return;
        }
        barra.setVisibility(View.VISIBLE);
        web.evaluateJavascript("localStorage.getItem('solo-usuario')", guardado -> {
            // Llega como texto JSON: "usuario" o null
            if (guardado == null) return;
            String usuario = guardado.replace("\"", "").toLowerCase(Locale.ROOT);
            boolean[] activos = {
                ruta.startsWith("/direct/"),
                ruta.startsWith("/notifications"),
                !"null".equals(guardado) && (ruta + "/").startsWith("/" + usuario + "/"),
                panelAbierto,
            };
            for (int i = 0; i < botones.length; i++) {
                // Con el panel abierto solo se marca el candado
                boolean activo = activos[i] && (!panelAbierto || i == 3);
                botones[i].setColorFilter(activo ? Color.WHITE : 0xFF888888);
                botones[i].setSelected(activo);
            }
        });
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
            return "(function(){if(window.__solo)return;window.__solo=1;window.__barraNativa=true;\n"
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
