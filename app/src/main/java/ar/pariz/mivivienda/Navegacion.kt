package ar.pariz.mivivienda

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.navigation.NavigationBarView

/** Barra de navegación inferior de las pantallas principales. */
object Navegacion {
    const val INICIO = 1
    const val BOLETAS = 2
    const val GASTOS = 3
    const val MAS = 4

    private fun destino(id: Int): Class<out Activity> = when (id) {
        BOLETAS -> HistorialActivity::class.java
        GASTOS -> GastosActivity::class.java
        MAS -> AjustesActivity::class.java
        else -> MainActivity::class.java
    }

    fun barra(a: Activity, actual: Int): BottomNavigationView = BottomNavigationView(a).apply {
        setBackgroundColor(Color.WHITE)
        elevation = a.dp(8).toFloat()
        labelVisibilityMode = NavigationBarView.LABEL_VISIBILITY_LABELED
        menu.add(0, INICIO, 0, "Inicio").setIcon(R.drawable.ic_home)
        menu.add(0, BOLETAS, 1, "Boletas").setIcon(R.drawable.ic_receipt)
        menu.add(0, GASTOS, 2, "Gastos").setIcon(R.drawable.ic_chart)
        menu.add(0, MAS, 3, "Más").setIcon(R.drawable.ic_apps)
        val estados = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        itemIconTintList = ColorStateList(estados, intArrayOf(PRIM, GRIS_TEXTO))
        itemTextColor = ColorStateList(estados, intArrayOf(PRIM, GRIS_TEXTO))
        itemActiveIndicatorColor = ColorStateList.valueOf(PRIM_CLARO)
        selectedItemId = actual
        setOnItemSelectedListener { item ->
            if (item.itemId != actual) ir(a, item.itemId)
            true
        }
    }

    /** Cambia de sección sin apilar pantallas: el Inicio queda siempre al fondo. */
    fun ir(a: Activity, id: Int) {
        if (id == INICIO) {
            a.startActivity(Intent(a, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        } else {
            a.startActivity(Intent(a, destino(id)))
        }
        if (a !is MainActivity) a.finish()
        @Suppress("DEPRECATION") a.overridePendingTransition(0, 0)
    }
}
