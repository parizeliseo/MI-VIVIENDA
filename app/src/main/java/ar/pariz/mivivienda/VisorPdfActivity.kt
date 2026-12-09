package ar.pariz.mivivienda

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File

/**
 * Visor de boletas dentro de la app: muestra las páginas del PDF (sin depender de otra app)
 * y desde acá se comparte, se guarda una copia o se abre con otra app.
 */
class VisorPdfActivity : Pantalla() {

    companion object {
        const val EXTRA_ARCHIVO = "archivo"   // ruta absoluta dentro de la carpeta de boletas
        const val EXTRA_BOLETA = "boleta"     // opcional: para compartir con nombre claro y resumen
        private const val MAX_PAGINAS = 20
    }

    private lateinit var archivo: File
    private var boleta: Boleta? = null
    private lateinit var paginas: LinearLayout
    @Volatile private var cerrado = false

    private val guardarComo = registerForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri: Uri? ->
        uri?.let { u -> trabajar("Guardando la copia…", { Archivos.copiarA(this, archivo, u) }) { aviso("Copia guardada", "La boleta quedó guardada donde elegiste.") } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        val ruta = intent.getStringExtra(EXTRA_ARCHIVO)
        // solo PDF de la carpeta de boletas de la app
        val f = ruta?.let { File(it) }?.takeIf { it.exists() && it.canonicalPath.startsWith(Archivos.carpeta(this).canonicalPath) }
        if (f == null) { finish(); return }
        archivo = f
        boleta = Datos.boleta(this, intent.getStringExtra(EXTRA_BOLETA))
        val s = boleta?.let { Datos.servicio(this, it.servicioId) }
        title = s?.nombre ?: "Boleta"
        supportActionBar?.subtitle = boleta?.let { "${periodoLargo(it.periodo)} · ${pesos(it.importe)}" } ?: f.name

        paginas = vertical().apply { setPadding(dp(8), dp(8), dp(8), dp(8)); gravity = Gravity.CENTER_HORIZONTAL }
        paginas.addView(ProgressBar(this), paginas.lp(40))
        val acciones = fila().apply {
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(Color.WHITE)
            addView(boton("Compartir") { compartir() }.apply { setIconResource(R.drawable.ic_share) },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
            addView(boton("Guardar copia", relleno = false) { guardarComo.launch(nombreSugerido()) }.apply { setIconResource(R.drawable.ic_save) },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        setContentView(vertical().apply {
            addView(ScrollView(context).apply { setBackgroundColor(Color.parseColor("#E4E9EC")); addView(paginas) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(separador())
            addView(acciones)
        })
        dibujarPaginas()
    }

    private fun nombreSugerido(): String =
        boleta?.let { Compartir.nombreArchivo(it, Datos.servicio(this, it.servicioId)) } ?: archivo.name

    private fun compartir() {
        val b = boleta
        if (b != null) Compartir.compartir(this, listOf(b)) else Archivos.compartir(this, archivo)
    }

    /** Dibuja las páginas en segundo plano, al ancho de la pantalla, sin trabar la vista. */
    private fun dibujarPaginas() {
        val ancho = (resources.displayMetrics.widthPixels - dp(16)).coerceIn(480, 1600)
        Thread {
            val r = runCatching {
                ParcelFileDescriptor.open(archivo, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { pdf ->
                        val total = pdf.pageCount
                        for (i in 0 until minOf(total, MAX_PAGINAS)) {
                            if (cerrado) break
                            val bmp = pdf.openPage(i).use { p ->
                                val alto = (ancho.toFloat() * p.height / p.width).toInt().coerceAtMost(ancho * 3)
                                Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888).also {
                                    it.eraseColor(Color.WHITE)
                                    p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                }
                            }
                            runOnUiThread { agregarPagina(bmp, i == 0) }
                        }
                        total
                    }
                }
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                r.onSuccess { total ->
                    if (total > MAX_PAGINAS) paginas.addView(texto("Se muestran las primeras $MAX_PAGINAS páginas de $total. Para ver todas: menú → Abrir con otra app.",
                        13f, color = GRIS_TEXTO).apply { setPadding(dp(8), dp(8), dp(8), dp(8)) })
                }.onFailure {
                    paginas.removeAllViews()
                    paginas.addView(vacio(R.drawable.ic_doc, "No se pudo mostrar el PDF",
                        "Puede estar dañado o protegido con clave. Probá «Abrir con otra app»; igual lo podés compartir o guardar.",
                        "Abrir con otra app") { Archivos.abrirAfuera(this, archivo) })
                }
            }
        }.start()
    }

    private fun agregarPagina(bmp: Bitmap, primera: Boolean) {
        if (isFinishing || isDestroyed) return
        if (primera) paginas.removeAllViews()
        paginas.addView(ImageView(this).apply {
            setImageBitmap(bmp)
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            elevation = dp(2).toFloat()
            setBackgroundColor(Color.WHITE)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = dp(8) })
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, 1, 0, "Compartir").setIcon(R.drawable.ic_share).setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        menu.add(0, 2, 1, "Guardar copia…")
        menu.add(0, 3, 2, "Abrir con otra app")
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> finish()
            1 -> compartir()
            2 -> guardarComo.launch(nombreSugerido())
            3 -> Archivos.abrirAfuera(this, archivo)
        }
        return true
    }

    override fun onDestroy() { cerrado = true; super.onDestroy() }
}
