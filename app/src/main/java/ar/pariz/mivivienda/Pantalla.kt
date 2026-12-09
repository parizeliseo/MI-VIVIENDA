package ar.pariz.mivivienda

import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.appbar.MaterialToolbar

/**
 * Base de todas las pantallas. Desde Android 15 las apps se dibujan de borde a borde
 * (detrás de la barra de estado y la de navegación), y desde Android 16 no se puede
 * desactivar. Esta base pone una barra superior propia y corre el contenido según los
 * bordes del sistema y el teclado, así nada queda tapado en ninguna versión.
 */
open class Pantalla : AppCompatActivity() {

    protected lateinit var barra: MaterialToolbar
    private lateinit var contenedor: FrameLayout

    /**
     * Las cuatro pantallas principales (Inicio, Boletas, Gastos, Más) llevan la barra de
     * navegación inferior; cada una indica cuál es. null = pantalla secundaria, sin barra.
     */
    protected open val seccion: Int? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),          // íconos claros sobre el azul
            // íconos oscuros abajo; en Android 8.0 (sin íconos oscuros) se usa un velo gris para que se vean
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.argb(0x99, 0x1B, 0x24, 0x30))
        )
        super.onCreate(savedInstanceState)

        val tema = ContextThemeWrapper(this, androidx.appcompat.R.style.ThemeOverlay_AppCompat_Dark_ActionBar)
        val alto = TypedValue().let {
            if (theme.resolveAttribute(android.R.attr.actionBarSize, it, true))
                TypedValue.complexToDimensionPixelSize(it.data, resources.displayMetrics) else dp(56)
        }
        barra = MaterialToolbar(tema).apply {
            setTitleTextColor(Color.WHITE)
            setSubtitleTextColor(Color.parseColor("#CCFFFFFF"))
            popupTheme = com.google.android.material.R.style.ThemeOverlay_Material3_Light
        }
        // La barra va dentro de una franja azul que crece con la barra de estado.
        val franja = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(PRIM)
            addView(barra, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, alto))
        }
        contenedor = FrameLayout(this)
        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(FONDO)
            addView(franja, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(contenedor, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        val nav = seccion?.let { s -> Navegacion.barra(this, s).also { raiz.addView(it) } }
        ViewCompat.setOnApplyWindowInsetsListener(raiz) { _, ins ->
            val b = ins.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val teclado = ins.getInsets(WindowInsetsCompat.Type.ime())
            franja.setPadding(b.left, b.top, b.right, 0)
            if (nav != null) {
                val conTeclado = teclado.bottom > b.bottom
                nav.visibility = if (conTeclado) View.GONE else View.VISIBLE
                nav.setPadding(b.left, 0, b.right, b.bottom)
                contenedor.setPadding(b.left, 0, b.right, if (conTeclado) teclado.bottom else 0)
            } else contenedor.setPadding(b.left, 0, b.right, maxOf(b.bottom, teclado.bottom))
            WindowInsetsCompat.CONSUMED
        }
        super.setContentView(raiz)
        setSupportActionBar(barra)
    }

    override fun onResume() { super.onResume(); Actualizador.enPrimerPlano = true }

    /** Los íconos de la barra van en blanco sobre el color de la app. */
    override fun onPrepareOptionsMenu(menu: android.view.Menu): Boolean {
        for (i in 0 until menu.size()) menu.getItem(i).let { it.icon = it.icon?.mutate()?.apply { setTint(Color.WHITE) } }
        barra.overflowIcon?.mutate()?.setTint(Color.WHITE)
        barra.navigationIcon?.mutate()?.setTint(Color.WHITE)
        return super.onPrepareOptionsMenu(menu)
    }
    override fun onPause() {
        Actualizador.enPrimerPlano = false
        Datos.esperarEscritura(1500)    // que nada quede sin guardar si el sistema cierra la app
        super.onPause()
    }

    /** El contenido de cada pantalla va debajo de la barra. */
    override fun setContentView(view: View?) {
        if (view == null) return
        contenedor.removeAllViews()
        contenedor.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }
}
