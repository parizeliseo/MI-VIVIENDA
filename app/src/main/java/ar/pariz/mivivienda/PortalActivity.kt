package ar.pariz.mivivienda

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.print.PrintAttributes
import android.print.PrintManager
import android.util.Base64
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.snackbar.Snackbar
import java.util.concurrent.Executors

/**
 * Abre el portal oficial del servicio dentro de la app. Copia el número de cuenta y lo
 * pega en la página con un toque. Cada PDF que entrega el portal (boleta, factura,
 * cupón) se guarda en el servicio y se abre la boleta para confirmar los datos.
 * Los pagos (Mercado Pago, Pago Mis Cuentas, bancos…) se abren en el navegador del teléfono.
 */
class PortalActivity : Pantalla() {

    companion object {
        const val EXTRA_SERVICIO = "servicio"

        /** Sitios de pago: siempre en el navegador, nunca dentro de la app. */
        private val PAGOS = listOf("mercadopago", "mercadolibre", "pagomiscuentas", "linkpagos", "redlink", "pagofacil",
            "rapipago", "macro", "bancobpn", "bpn.com", "santander", "galicia", "bbva", "nacion", "modo.com.ar", "todopago",
            "payway", "decidir", "prismamediosdepago", "naranjax", "uala", "cuentadni")
    }

    private lateinit var web: WebView
    private lateinit var progreso: ProgressBar
    private lateinit var servicio: Servicio
    private val cola = Executors.newSingleThreadExecutor()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        servicio = Datos.servicio(this, intent.getStringExtra(EXTRA_SERVICIO)) ?: run { finish(); return }
        title = servicio.empresa.ifBlank { servicio.nombre }
        supportActionBar?.subtitle = listOf(servicio.nombre, servicio.numero).filter { it.isNotBlank() }.joinToString(" · ")
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        progreso = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { isIndeterminate = false; max = 100 }
        val franja = fila().apply {
            setPadding(dp(14), dp(6), dp(8), dp(6))
            setBackgroundColor(AMARILLO_CLARO)
            addView(texto(if (servicio.numero.isBlank()) "Cargá tu ${servicio.tipo.rotuloNumero} en el servicio para pegarlo acá."
                else "${servicio.tipo.rotuloNumero}: ${servicio.numero}", 13f, true, android.graphics.Color.parseColor("#6B5300")),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if (servicio.numero.isNotBlank()) {
                addView(boton("Pegar", relleno = false) { pegarNumero() })
                addView(boton("Copiar", relleno = false) { copiar(servicio.tipo.rotuloNumero, servicio.numero) },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(6) })
            }
        }
        web = WebView(this)
        val refresco = SwipeRefreshLayout(this).apply {
            addView(web)
            setOnRefreshListener { web.reload(); isRefreshing = false }
            // solo se refresca tirando desde arriba de la página, no al desplazar un mapa o una tabla
            setOnChildScrollUpCallback { _, _ -> web.scrollY > 0 }
        }
        setContentView(vertical().apply {
            addView(progreso, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)))
            addView(franja)
            addView(refresco, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        })

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            builtInZoomControls = true
            displayZoomControls = false
            loadWithOverviewMode = true
            useWideViewPort = true
            setSupportMultipleWindows(false)          // las ventanas nuevas abren acá mismo
            javaScriptCanOpenWindowsAutomatically = true
            allowFileAccess = false
        }
        web.addJavascriptInterface(Puente(), "MiVivienda")
        web.webViewClient = Cliente()
        web.webChromeClient = object : android.webkit.WebChromeClient() {
            override fun onProgressChanged(view: WebView, p: Int) {
                progreso.progress = p
                progreso.visibility = if (p >= 100) View.GONE else View.VISIBLE
            }
        }
        web.setDownloadListener { url, ua, disp, mime, _ -> descargar(url, ua, disp, mime) }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (web.canGoBack()) web.goBack() else finish() }
        })

        if (servicio.numero.isNotBlank()) copiarSilencioso()
        if (savedInstanceState == null) web.loadUrl(servicio.portal) else web.restoreState(savedInstanceState)
        Snackbar.make(web, servicio.tipo.ayuda, Snackbar.LENGTH_LONG).show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    private fun copiarSilencioso() = runCatching {
        (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
            .setPrimaryClip(android.content.ClipData.newPlainText(servicio.tipo.rotuloNumero, servicio.numero))
    }

    private fun js(s: String) = s.replace("\\", "\\\\").replace("'", "\\'").replace("\n", " ")

    /** Pone el número en el campo que tiene el foco o en el primer campo de texto vacío de la página. */
    private fun pegarNumero() {
        web.evaluateJavascript("""
            (function(){
              var v = '${js(servicio.numero)}';
              function visible(e){ var r = e.getBoundingClientRect(); return r.width > 0 && r.height > 0 && !e.disabled && !e.readOnly; }
              var a = document.activeElement;
              var ok = a && a.tagName === 'INPUT' && /^(text|number|search|tel|)$/i.test(a.type || '') && visible(a) ? a : null;
              if (!ok) {
                var ins = document.querySelectorAll('input');
                for (var i = 0; i < ins.length; i++) {
                  var e = ins[i];
                  if (/^(text|number|search|tel|)$/i.test(e.type || '') && visible(e) && !e.value && !/captcha|codigo|code|security/i.test((e.name||'') + (e.id||''))) { ok = e; break; }
                }
              }
              if (!ok) return 'no';
              ok.focus();
              var set = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set;
              set.call(ok, v);
              ok.dispatchEvent(new Event('input', {bubbles:true}));
              ok.dispatchEvent(new Event('change', {bubbles:true}));
              return 'ok';
            })();
        """.trimIndent()) { r ->
            if (r?.contains("ok") == true) Toast.makeText(this, "Número pegado. Completá lo demás y consultá.", Toast.LENGTH_SHORT).show()
            else Toast.makeText(this, "Tocá el campo del número y volvé a tocar «Pegar» (o mantené apretado y pegá).", Toast.LENGTH_LONG).show()
        }
    }

    // ---------- Menú ----------

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.agregarInicio()
        menu.add(0, 1, 1, "Guardar la página como PDF")
        menu.add(0, 2, 2, "Abrir en el navegador")
        menu.add(0, 3, 3, "Volver al inicio del portal")
        menu.add(0, 4, 4, "Boletas de ${servicio.nombre}")
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> finish()
            MENU_INICIO -> irAlInicio()
            1 -> imprimirPagina()
            2 -> (web.url ?: servicio.portal).let { abrirAfuera(Uri.parse(it)) }
            3 -> web.loadUrl(servicio.portal)
            4 -> { startActivity(Intent(this, ServicioActivity::class.java).putExtra(ServicioActivity.EXTRA_SERVICIO, servicio.id)); finish() }
        }
        return true
    }

    /** Si el portal muestra la boleta como página (sin PDF), se guarda con el diálogo de impresión → "Guardar como PDF". */
    private fun imprimirPagina() {
        val pm = getSystemService(Context.PRINT_SERVICE) as PrintManager
        val nombre = "Boleta_${servicio.tipo.name.lowercase()}_${periodoActual()}"
        pm.print(nombre, web.createPrintDocumentAdapter(nombre), PrintAttributes.Builder().build())
        Toast.makeText(this, "Elegí «Guardar como PDF». Después cargalo con «Cargar boleta → Elegir el PDF».", Toast.LENGTH_LONG).show()
    }

    private fun abrirAfuera(uri: Uri) {
        try { startActivity(Intent(Intent.ACTION_VIEW, uri)) }
        catch (_: Exception) { Toast.makeText(this, "No hay una app para abrir ese enlace", Toast.LENGTH_SHORT).show() }
    }

    private inner class Cliente : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
            val uri = req.url
            val esquema = uri.scheme?.lowercase()
            if (esquema != "http" && esquema != "https") {
                // tel:, mailto:, whatsapp:, intent: … van a la app del teléfono
                if (esquema == "intent") {
                    runCatching { Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME) }.getOrNull()?.let { i ->
                        i.addCategory(Intent.CATEGORY_BROWSABLE); i.component = null; i.selector = null
                        runCatching { startActivity(i) }.onFailure { i.getStringExtra("browser_fallback_url")?.let { u -> view.loadUrl(u) } }
                    }
                } else abrirAfuera(uri)
                return true
            }
            val host = uri.host.orEmpty().lowercase()
            if (PAGOS.any { host.contains(it) }) { abrirAfuera(uri); return true }
            if (uri.path?.endsWith(".pdf", true) == true) { descargar(uri.toString(), view.settings.userAgentString, null, "application/pdf"); return true }
            return false
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) { progreso.visibility = View.VISIBLE }

        override fun onPageFinished(view: WebView, url: String) {
            // Algunos portales arman el PDF en el navegador (blob:) y lo abren en otra ventana:
            // se intercepta para poder guardarlo.
            view.evaluateJavascript("""
                (function(){
                  if (window.__mv) return; window.__mv = true;
                  var abrir = window.open;
                  window.open = function(u){ if (u && String(u).indexOf('blob:') === 0) { MiVivienda.blob(String(u)); return null; } return abrir.apply(window, arguments); };
                  document.addEventListener('click', function(ev){
                    var a = ev.target.closest && ev.target.closest('a[href^="blob:"],a[href^="data:application/pdf"]');
                    if (a) { ev.preventDefault(); MiVivienda.blob(a.href); }
                  }, true);
                })();
            """.trimIndent(), null)
        }
    }

    // ---------- PDF ----------

    private fun descargar(url: String, ua: String?, disp: String?, mime: String?) {
        when {
            url.startsWith("blob:") || url.startsWith("data:") -> leerBlob(url)
            else -> {
                Snackbar.make(web, "Descargando…", Snackbar.LENGTH_SHORT).show()
                val ref = web.url
                cola.execute {
                    val r = runCatching { Archivos.guardarPdf(this, Archivos.bajar(url, ua, ref), servicio) }
                    runOnUiThread { r.fold({ listo(it) }, { fallo(it.message ?: "Error desconocido", disp ?: mime.orEmpty()) }) }
                }
            }
        }
    }

    private fun leerBlob(url: String) {
        web.evaluateJavascript("""
            (function(){
              fetch('${js(url)}').then(function(r){ return r.blob(); }).then(function(b){
                var f = new FileReader();
                f.onloadend = function(){ MiVivienda.pdf(String(f.result).split(',')[1] || ''); };
                f.readAsDataURL(b);
              }).catch(function(e){ MiVivienda.error(String(e)); });
            })();
        """.trimIndent(), null)
    }

    private fun listo(r: PdfRecibido) {
        if (r.existente != null) {
            Snackbar.make(web, "Esa boleta ya la tenías (${periodoLargo(r.existente.periodo)}, ${pesos(r.existente.importe)})", Snackbar.LENGTH_LONG)
                .setAction("Ver") {
                    startActivity(Intent(this, BoletaActivity::class.java).putExtra(BoletaActivity.EXTRA_BOLETA, r.existente.id))
                }.show()
            return
        }
        // se abre la boleta para confirmar lo leído; el portal sigue abierto atrás para bajar más
        startActivity(Intent(this, BoletaActivity::class.java)
            .putExtra(BoletaActivity.EXTRA_SERVICIO, servicio.id)
            .putExtra(BoletaActivity.EXTRA_ARCHIVO, r.archivo.name)
            .putExtra(BoletaActivity.EXTRA_HASH, r.hash)
            .putExtra(BoletaActivity.EXTRA_ORIGEN, "portal"))
    }

    private fun fallo(msg: String, detalle: String) {
        aviso("No se pudo guardar el PDF", "$msg\n\nProbá «Guardar la página como PDF» desde el menú, o «Abrir en el navegador» y después " +
            "compartí el PDF con Mi Vivienda." + if (detalle.isNotBlank()) "\n\n($detalle)" else "")
    }

    private inner class Puente {
        @JavascriptInterface
        fun blob(url: String) = runOnUiThread { leerBlob(url) }

        @JavascriptInterface
        fun pdf(base64: String) {
            cola.execute {
                val r = runCatching { Archivos.guardarPdf(this@PortalActivity, Base64.decode(base64, Base64.DEFAULT), servicio) }
                runOnUiThread { r.fold({ listo(it) }, { fallo(it.message ?: "Error", "") }) }
            }
        }

        @JavascriptInterface
        fun error(t: String) = runOnUiThread { fallo(t, "") }
    }

    override fun onDestroy() {
        if (::web.isInitialized) web.destroy()
        cola.shutdown()
        super.onDestroy()
    }
}
