package ar.pariz.mivivienda

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar

/**
 * Inicio: cuánto se gasta este mes, qué boletas hay que pagar, los servicios de la casa
 * y el gráfico de los últimos 12 meses.
 */
class MainActivity : Pantalla() {

    override val seccion = Navegacion.INICIO

    private val abrirFicha = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { importarFicha(it) }
    }
    private val abrirRespaldo = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { restaurarRespaldo(it) }
    }
    private val permisoAvisos = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = getString(R.string.app_name)
        Avisos.programar(this)
        pedirPermisoAvisos()
    }

    override fun onResume() {
        super.onResume()
        dibujar()
        invalidateOptionsMenu()
        revisarActualizacion(manual = false)
    }

    /**
     * Busca una versión nueva en GitHub. En automático (cada 6 h como mucho) la baja y la
     * instala sola; a mano, avisa también si ya está al día.
     */
    private fun revisarActualizacion(manual: Boolean) {
        if (!manual && (!Actualizador.automatica(this) ||
                System.currentTimeMillis() - Actualizador.ultimaRevision(this) < 6 * 3600_000L)) return
        Actualizador.marcarRevision(this)
        val app = applicationContext
        if (manual) {
            trabajar("Buscando una versión nueva…", { Actualizador.buscarEInstalar(app) }) { v ->
                if (v == null) aviso("Estás al día", "Tenés la última versión (${Actualizador.versionActual(this)}).")
                else Snackbar.make(window.decorView.findViewById(android.R.id.content),
                    "Instalando la versión $v…", Snackbar.LENGTH_LONG).show()
            }
        } else Thread { runCatching { Actualizador.buscarEInstalar(app) } }.start()
    }

    private fun pedirPermisoAvisos() {
        val p = getSharedPreferences("mivivienda", 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !p.getBoolean("permiso_avisos_pedido", false)) {
            p.edit().putBoolean("permiso_avisos_pedido", true).apply()
            permisoAvisos.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun dibujar() {
        val casa = Datos.casaActual(this)
        supportActionBar?.subtitle = casa?.let { c -> listOf(c.nombre, c.localidad).filter { it.isNotBlank() }.joinToString(" · ") }
        setContentView(if (casa == null) bienvenida() else inicio(casa))
    }

    // ---------- Sin casas todavía ----------

    private fun bienvenida(): View = ScrollView(this).apply {
        addView(vertical(24).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            addView(iconoCircular(R.drawable.ic_home, PRIM, PRIM_CLARO, 76))
            addView(texto("Bienvenido a Mi Vivienda", 22f, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(16), 0, dp(6)) })
            addView(texto("Tené a mano las boletas de luz, agua, gas, la TCI y los impuestos de tu casa, " +
                "con cuánto gastás cada mes, el historial y avisos antes de cada vencimiento.", 15f, color = GRIS_TEXTO)
                .apply { gravity = Gravity.CENTER })
            addView(boton("Cargar mi casa") { startActivity(Intent(this@MainActivity, CasaActivity::class.java)) }, lp(24))
            addView(boton("Importar la ficha de SIGAV", relleno = false) { abrirFicha.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }, lp(8))
            addView(boton("Restaurar un respaldo", relleno = false) { abrirRespaldo.launch(arrayOf("application/zip", "application/octet-stream")) }, lp(8))
            addView(boton("Ver la guía de uso", relleno = false) { startActivity(Intent(this@MainActivity, GuiaActivity::class.java)) }, lp(8))
            addView(nota("Tus datos quedan solo en este teléfono: la app no usa servidores ni cuentas. " +
                "Las boletas se bajan de los portales oficiales (EPEN, Cooperativa de Agua, Camuzzi, Municipalidad, Rentas)."), lp(24))
        })
    }

    // ---------- Inicio ----------

    private fun inicio(casa: Casa): View {
        val servicios = Datos.servicios(this, casa.id)
        val porId = servicios.associateBy { it.id }
        val porMes = Gastos.porMes(this, casa.id)
        // El mes que se muestra es el último con boletas (las del mes en curso suelen llegar el mes siguiente)
        val actual = (0..2).map { sumarMeses(periodoActual(), -it) }.firstOrNull { Gastos.totalMes(porMes, it) > 0 } ?: periodoActual()
        val anterior = sumarMeses(actual, -1)
        val pendientes = Datos.pendientes(this, casa.id)

        val raiz = vertical().apply { setPadding(0, 0, 0, dp(24)) }

        Avisos.versionGuardada(this)?.let { v ->
            raiz.addView(nota("Hay una versión nueva de Mi Vivienda (${v.nombre}). Tocá acá para instalarla.").apply {
                setOnClickListener { revisarActualizacion(manual = true) }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(dp(16), dp(12), dp(16), 0) })
        }

        raiz.addView(encabezado(casa, porMes, actual, anterior, pendientes))

        // Para pagar
        raiz.addView(titulo("Para pagar", if (pendientes.isEmpty()) null else "${pendientes.size} sin pagar"))
        if (pendientes.isEmpty()) {
            raiz.addView(tarjeta(texto(
                if (servicios.isEmpty()) "Agregá los servicios de tu casa para empezar."
                else "No tenés boletas sin pagar. Cuando bajes o cargues una, aparece acá.", 14f, color = GRIS_TEXTO
            ).apply { setPadding(dp(16), dp(16), dp(16), dp(16)) }))
        } else {
            val lista = vertical()
            pendientes.take(5).forEachIndexed { i, b ->
                if (i > 0) lista.addView(separador())
                lista.addView(filaBoleta(b, porId[b.servicioId], true) { abrirBoleta(b) })
            }
            if (pendientes.size > 5) {
                lista.addView(separador())
                lista.addView(texto("Ver las ${pendientes.size} boletas sin pagar", 14f, true, PRIM).apply {
                    setPadding(dp(16), dp(14), dp(16), dp(14))
                    setOnClickListener { startActivity(Intent(this@MainActivity, HistorialActivity::class.java).putExtra(HistorialActivity.EXTRA_FILTRO, "pendientes")) }
                })
            }
            raiz.addView(tarjeta(lista))
        }

        // Servicios
        raiz.addView(titulo("Mis servicios", "${servicios.size}"))
        val tiles = servicios.map { s -> tileServicio(s) } + acceso(R.drawable.ic_add, "Agregar", "Otro servicio o impuesto", false) {
            startActivity(Intent(this, CasaActivity::class.java).putExtra(CasaActivity.EXTRA_CASA, casa.id).putExtra(CasaActivity.EXTRA_AGREGAR, true))
        }
        raiz.addView(grilla(tiles), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(dp(16), dp(4), dp(16), dp(4)) })

        // Últimos 12 meses
        val periodos = ultimosPeriodos(12)
        val total12 = periodos.sumOf { Gastos.totalMes(porMes, it) }
        raiz.addView(titulo("Últimos 12 meses", if (total12 > 0) pesos(total12) else null))
        raiz.addView(tarjeta(vertical(14).apply {
            val g = BarrasView(context).apply {
                barras = periodos.map { p -> Barra(periodoCorto(p).take(3), servicios.map { s -> s.tipo.color to (porMes[p]?.get(s.id) ?: 0.0) }) }
            }
            addView(g)
            addView(leyenda(servicios.filter { s -> periodos.any { (porMes[it]?.get(s.id) ?: 0.0) > 0 } }))
            val prom = Gastos.promedio(porMes, periodos)
            addView(texto(if (prom > 0) "Promedio por mes: ${pesos(prom)} · Tocá para ver el detalle" else "Todavía no hay boletas cargadas.",
                12.5f, color = GRIS_TEXTO).apply { setPadding(0, dp(8), 0, 0) })
            isClickable = true
            setOnClickListener { Navegacion.ir(this@MainActivity, Navegacion.GASTOS) }
        }))

        // Accesos
        raiz.addView(titulo("Accesos"))
        raiz.addView(grilla(listOf(
            acceso(R.drawable.ic_receipt, "Cargar boleta", "A mano o desde un PDF", true) { cargarBoleta(casa) },
            acceso(R.drawable.ic_globe, "Portales", "Bajar boletas y pagar", false) { elegirPortal(casa) },
            acceso(R.drawable.ic_chart, "Gastos", "Por mes, año y servicio", false) { Navegacion.ir(this, Navegacion.GASTOS) },
            acceso(R.drawable.ic_history, "Mis boletas", "Ordenar, compartir, guardar", false) { Navegacion.ir(this, Navegacion.BOLETAS) },
            acceso(R.drawable.ic_help, "Guía de uso", "Todo lo que podés hacer", false) { startActivity(Intent(this, GuiaActivity::class.java)) },
            acceso(R.drawable.ic_apps, "Más opciones", "Avisos, respaldo, presupuesto", false) { Navegacion.ir(this, Navegacion.MAS) }
        )), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(dp(16), dp(4), dp(16), dp(4)) })

        return ScrollView(this).apply { addView(raiz) }
    }

    private fun encabezado(casa: Casa, porMes: Map<String, Map<String, Double>>, actual: String, anterior: String, pendientes: List<Boleta>): View {
        val mes = Gastos.totalMes(porMes, actual)
        val mesAnt = Gastos.totalMes(porMes, anterior)
        val aPagar = pendientes.sumOf { it.importe }
        val vencidas = pendientes.count { it.vencida }
        return vertical(18).apply {
            background = GradientDrawable().apply { cornerRadius = dp(20).toFloat(); setColor(PRIM) }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(dp(16), dp(14), dp(16), dp(4)) }
            addView(fila().apply {
                addView(icono(R.drawable.ic_home, Color.WHITE, 20))
                addView(texto(casa.nombre + if (Datos.casas(context).size > 1) "  ▾" else "", 15f, true, Color.WHITE).apply {
                    setPadding(dp(8), 0, 0, 0); maxLines = 1
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                if (Datos.casas(context).size > 1) setOnClickListener { cambiarCasa() }
            })
            if (casa.direccion.isNotBlank()) addView(texto(casa.direccion, 12.5f, color = Color.parseColor("#CCFFFFFF")).apply { setPadding(dp(28), 0, 0, 0) })
            addView(texto("Gastos de ${periodoLargo(actual)}", 13f, color = Color.parseColor("#CCFFFFFF")).apply { setPadding(0, dp(14), 0, 0) })
            addView(texto(pesos(mes), 30f, true, Color.WHITE))
            val comp = Gastos.variacion(mes, mesAnt)?.let { v ->
                "${MESES_LARGOS[mesDe(anterior) - 1].replaceFirstChar { it.uppercase() }}: ${pesos(mesAnt)} (${if (v >= 0) "+" else ""}${"%.0f".format(v)} %)"
            } ?: if (mesAnt > 0) "${MESES_LARGOS[mesDe(anterior) - 1].replaceFirstChar { it.uppercase() }}: ${pesos(mesAnt)}" else null
            comp?.let { addView(texto(it, 12.5f, color = Color.parseColor("#CCFFFFFF"))) }
            val tope = Preferencias.presupuesto(context, casa.id)
            if (tope > 0) {
                val uso = (mes / tope).coerceAtLeast(0.0)
                addView(android.widget.ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 1000; progress = (uso * 1000).toInt().coerceAtMost(1000)
                    progressTintList = android.content.res.ColorStateList.valueOf(if (uso > 1) Color.parseColor("#FF8A80") else AMARILLO)
                    progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(8)).apply { topMargin = dp(10) })
                addView(texto(if (uso > 1) "Te pasaste ${pesos(mes - tope)} del presupuesto (${pesos(tope)})"
                    else "Usaste el ${"%.0f".format(uso * 100)} % del presupuesto de ${pesos(tope)}", 12f, color = Color.WHITE).apply { setPadding(0, dp(4), 0, 0) })
            }
            addView(fila().apply {
                setPadding(0, dp(12), 0, 0)
                addView(etiqueta(if (pendientes.isEmpty()) "Todo pagado" else "A pagar: ${pesos(aPagar)}",
                    Color.parseColor("#26FFFFFF"), Color.WHITE))
                if (vencidas > 0) addView(etiqueta("$vencidas vencida${if (vencidas > 1) "s" else ""}", ROJO_CLARO, ROJO).apply {
                    (layoutParams as? LinearLayout.LayoutParams)?.marginStart = dp(8)
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8) })
            })
        }
    }

    private fun tileServicio(s: Servicio): View {
        val ultima = Datos.boletas(this, s.id).firstOrNull()
        return vertical(14).apply {
            background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(Color.WHITE); setStroke(dp(1), BORDE) }
            isClickable = true; isFocusable = true
            foreground = efectoToque()
            setOnClickListener { startActivity(Intent(this@MainActivity, ServicioActivity::class.java).putExtra(ServicioActivity.EXTRA_SERVICIO, s.id)) }
            addView(iconoServicio(s.tipo, 36))
            addView(texto(s.nombre, 14.5f, true).apply { setPadding(0, dp(8), 0, 0); maxLines = 1 })
            addView(texto(s.empresa.ifBlank { s.numero.ifBlank { "—" } }, 12f, color = GRIS_TEXTO).apply { maxLines = 1 })
            addView(texto(ultima?.let { "${pesos(it.importe)} · ${periodoCorto(it.periodo)}" } ?: "Sin boletas", 12.5f, true,
                if (ultima == null) GRIS_TEXTO else TEXTO).apply { setPadding(0, dp(6), 0, 0); maxLines = 1 })
            ultima?.takeIf { !it.pagada }?.let { addView(chipEstado(it), LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) }) }
        }
    }

    private fun abrirBoleta(b: Boleta) =
        startActivity(Intent(this, BoletaActivity::class.java).putExtra(BoletaActivity.EXTRA_BOLETA, b.id))

    private fun cargarBoleta(casa: Casa) = elegirServicio(casa) { s ->
        startActivity(Intent(this, BoletaActivity::class.java).putExtra(BoletaActivity.EXTRA_SERVICIO, s.id))
    }

    private fun elegirPortal(casa: Casa) {
        val con = Datos.servicios(this, casa.id).filter { it.portal.isNotBlank() }
        if (con.isEmpty()) { aviso("Sin portales", "Ninguno de tus servicios tiene un portal cargado."); return }
        MaterialAlertDialogBuilder(this).setTitle("¿Qué portal abrir?")
            .setItems(con.map { "${it.nombre} · ${it.empresa}" }.toTypedArray()) { _, i ->
                startActivity(Intent(this, PortalActivity::class.java).putExtra(PortalActivity.EXTRA_SERVICIO, con[i].id))
            }.setNegativeButton("Cancelar", null).show()
    }

    private fun cambiarCasa() {
        val casas = Datos.casas(this)
        MaterialAlertDialogBuilder(this).setTitle("Elegí la casa")
            .setItems(casas.map { it.nombre + if (it.direccion.isNotBlank()) " · ${it.direccion}" else "" }.toTypedArray()) { _, i ->
                Datos.elegirCasa(this, casas[i].id); dibujar()
            }.setNegativeButton("Cancelar", null).show()
    }

    // ---------- Menú ----------

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, 1, 0, "Guía de uso").setIcon(R.drawable.ic_help).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        if (Datos.casas(this).size > 1) menu.add(0, 2, 1, "Cambiar de casa")
        menu.add(0, 3, 2, "Más opciones")
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            1 -> startActivity(Intent(this, GuiaActivity::class.java))
            2 -> cambiarCasa()
            3 -> Navegacion.ir(this, Navegacion.MAS)
        }
        return true
    }

    private fun importarFicha(uri: Uri) = importarArchivoFicha(uri) { dibujar(); invalidateOptionsMenu() }

    private fun restaurarRespaldo(uri: Uri) = restaurarArchivoRespaldo(uri) { dibujar(); invalidateOptionsMenu() }
}

/** Leyenda de colores de los servicios que aparecen en un gráfico. */
fun android.content.Context.leyenda(servicios: List<Servicio>): View = com.google.android.material.chip.ChipGroup(this).apply {
    chipSpacingVertical = dp(0)
    setPadding(0, dp(6), 0, 0)
    for (s in servicios) addView(texto("●  ${s.nombre}", 12f, color = GRIS_TEXTO).apply {
        setPadding(0, dp(2), dp(10), dp(2))
        val txt = android.text.SpannableString(text)
        txt.setSpan(android.text.style.ForegroundColorSpan(s.tipo.color), 0, 1, 0)
        text = txt
    })
}
