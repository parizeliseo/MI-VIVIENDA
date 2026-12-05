package ar.pariz.mivivienda

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch

/** Preferencias del usuario. */
object Preferencias {
    private fun p(ctx: Context) = ctx.getSharedPreferences("mivivienda", 0)

    /** Días de anticipación del primer aviso de vencimiento (además del día anterior y del mismo día). */
    fun anticipacion(ctx: Context): Int = p(ctx).getInt("anticipacion", 3)
    fun setAnticipacion(ctx: Context, d: Int) = p(ctx).edit().putInt("anticipacion", d).apply()

    /** Presupuesto mensual de una casa (0 = sin presupuesto). */
    fun presupuesto(ctx: Context, casaId: String): Double = p(ctx).getFloat("presupuesto_$casaId", 0f).toDouble()
    fun setPresupuesto(ctx: Context, casaId: String, v: Double) = p(ctx).edit().putFloat("presupuesto_$casaId", v.toFloat()).apply()
}

/** «Más»: la casa, avisos, presupuesto, datos (ficha SIGAV, planilla, respaldo), actualizaciones y ayuda. */
class AjustesActivity : Pantalla() {

    override val seccion = Navegacion.MAS

    private val abrirFicha = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let { importarArchivoFicha(it) { dibujar() } }
    }
    private val abrirRespaldo = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let { restaurarArchivoRespaldo(it) { dibujar() } }
    }
    private val crearRespaldo = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        uri?.let { u -> trabajar("Guardando el respaldo…", { Respaldo.exportar(this, u) }) {
            getSharedPreferences("mivivienda", 0).edit().putString("ultimo_respaldo", hoy()).apply()
            aviso("Respaldo guardado", "Guardá una copia de ese archivo fuera del teléfono (Drive, correo, la PC). Para recuperarlo: Más → Restaurar respaldo.")
            dibujar()
        } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "Más opciones"
    }

    override fun onResume() { super.onResume(); dibujar() }

    private fun dibujar() {
        val casa = Datos.casaActual(this)
        supportActionBar?.subtitle = casa?.nombre
        val raiz = vertical().apply { setPadding(0, 0, 0, dp(24)) }

        if (casa != null) {
            raiz.addView(titulo("Mi casa"))
            raiz.addView(grupo(
                opcion(R.drawable.ic_home, "Datos de la casa y servicios", "${casa.nombre} · ${Datos.servicios(this, casa.id).size} servicios") {
                    startActivity(Intent(this, CasaActivity::class.java).putExtra(CasaActivity.EXTRA_CASA, casa.id))
                },
                opcion(R.drawable.ic_add, "Agregar un servicio o impuesto", "Internet, teléfono, seguro, expensas…") {
                    startActivity(Intent(this, CasaActivity::class.java).putExtra(CasaActivity.EXTRA_CASA, casa.id).putExtra(CasaActivity.EXTRA_AGREGAR, true))
                },
                if (Datos.casas(this).size > 1) opcion(R.drawable.ic_swap, "Cambiar de casa", "${Datos.casas(this).size} casas cargadas") { cambiarCasa() } else null,
                opcion(R.drawable.ic_apartment, "Agregar otra casa", "Una cabaña, la casa de un familiar…") {
                    startActivity(Intent(this, CasaActivity::class.java))
                }
            ))

            raiz.addView(titulo("Presupuesto"))
            val pres = Preferencias.presupuesto(this, casa.id)
            raiz.addView(grupo(
                opcion(R.drawable.ic_wallet, "Presupuesto mensual", if (pres > 0) "${pesos(pres)} por mes · el inicio muestra cuánto usaste"
                    else "Sin definir · poné un tope para controlar los gastos") { elegirPresupuesto(casa) }
            ))
        }

        raiz.addView(titulo("Avisos"))
        raiz.addView(grupo(
            interruptor(R.drawable.ic_bell, "Avisos de vencimiento", "Con sonido, para cada boleta sin pagar", Avisos.activos(this)) {
                Avisos.activar(this, it)
            },
            opcion(R.drawable.ic_clock, "Primer aviso", "${Preferencias.anticipacion(this)} días antes · después, el día anterior y el mismo día") { elegirAnticipacion() }
        ))

        raiz.addView(titulo("Datos y respaldo"))
        val ultimo = getSharedPreferences("mivivienda", 0).getString("ultimo_respaldo", null)
        raiz.addView(grupo(
            opcion(R.drawable.ic_download, "Importar ficha de SIGAV", "La casa, sus servicios y boletas desde el sistema de administración") {
                abrirFicha.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
            },
            if (casa != null) opcion(R.drawable.ic_table, "Exportar planilla (Excel)", "Todas las boletas de la casa en un archivo CSV") {
                trabajar("Armando la planilla…", { Respaldo.csv(this, casa) }) { Archivos.compartir(this, it, "text/csv", "Planilla de gastos") }
            } else null,
            opcion(R.drawable.ic_backup, "Guardar respaldo", if (ultimo != null) "Último: $ultimo" else "Casas, servicios, boletas y PDF en un solo archivo") {
                crearRespaldo.launch(Respaldo.nombre())
            },
            opcion(R.drawable.ic_upload, "Restaurar respaldo", "Para pasar todo a otro teléfono o recuperarlo") {
                abrirRespaldo.launch(arrayOf("application/zip", "application/octet-stream"))
            }
        ))

        raiz.addView(titulo("Actualizaciones"))
        raiz.addView(grupo(
            interruptor(R.drawable.ic_swap, "Actualizar sola", "Baja e instala las versiones nuevas publicadas en GitHub", Actualizador.automatica(this)) {
                Actualizador.setAutomatica(this, it)
            },
            opcion(R.drawable.ic_download, "Buscar actualización ahora", "Versión instalada: ${Actualizador.versionActual(this)}") { buscarActualizacion() }
        ))

        raiz.addView(titulo("Ayuda"))
        raiz.addView(grupo(
            opcion(R.drawable.ic_help, "Guía de uso", "Todo lo que podés hacer, paso a paso") {
                startActivity(Intent(this, GuiaActivity::class.java))
            },
            opcion(R.drawable.ic_globe, "Página del proyecto", "github.com/${Avisos.REPO}") {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/${Avisos.REPO}")))
            },
            opcion(R.drawable.ic_info, "Acerca de Mi Vivienda", "Versión ${Actualizador.versionActual(this)} · código abierto · sin publicidad") { acercaDe() }
        ))
        setContentView(ScrollView(this).apply { addView(raiz) })
    }

    // ---------- piezas ----------

    private fun grupo(vararg filas: View?): View {
        val caja = vertical()
        filas.filterNotNull().forEachIndexed { i, f -> if (i > 0) caja.addView(separador()); caja.addView(f) }
        return tarjeta(caja)
    }

    private fun base(ic: Int, t: String, sub: String): LinearLayout = fila().apply {
        setPadding(dp(16), dp(13), dp(16), dp(13))
        addView(iconoCircular(ic, PRIM, PRIM_CLARO, 38))
        addView(vertical().apply {
            setPadding(dp(14), 0, dp(8), 0)
            addView(texto(t, 15f, true))
            addView(texto(sub, 12.5f, color = GRIS_TEXTO))
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    }

    private fun opcion(ic: Int, t: String, sub: String, accion: () -> Unit): View = base(ic, t, sub).apply {
        isClickable = true; isFocusable = true; foreground = efectoToque()
        setOnClickListener { accion() }
        addView(icono(R.drawable.ic_chevron, GRIS_TEXTO, 18))
    }

    private fun interruptor(ic: Int, t: String, sub: String, valor: Boolean, cambio: (Boolean) -> Unit): View = base(ic, t, sub).apply {
        val sw = MaterialSwitch(context).apply { isChecked = valor; setOnCheckedChangeListener { _, si -> cambio(si) } }
        addView(sw)
        setOnClickListener { sw.toggle() }
    }

    // ---------- acciones ----------

    private fun cambiarCasa() {
        val casas = Datos.casas(this)
        MaterialAlertDialogBuilder(this).setTitle("Elegí la casa")
            .setSingleChoiceItems(casas.map { it.nombre + if (it.direccion.isNotBlank()) " · ${it.direccion}" else "" }.toTypedArray(),
                casas.indexOfFirst { it.id == Datos.casaActual(this)?.id }) { d, i -> Datos.elegirCasa(this, casas[i].id); d.dismiss(); dibujar() }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun elegirPresupuesto(casa: Casa) {
        val actual = Preferencias.presupuesto(this, casa.id)
        val c = Campo(this, "Tope por mes ($)", if (actual > 0) numero(actual) else "", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL,
            "Suma de todas las boletas del mes. Vacío = sin presupuesto")
        c.edit.keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789.,")
        val cont = vertical(20).apply { agregarCampo(c, 0) }
        val prom = Gastos.promedio(Gastos.porMes(this, casa.id), ultimosPeriodos(12))
        if (prom > 0) cont.addView(texto("Tu promedio de los últimos 12 meses: ${pesos(prom)}", 13f, color = GRIS_TEXTO).apply { setPadding(dp(4), dp(8), 0, 0) })
        MaterialAlertDialogBuilder(this).setTitle("Presupuesto mensual").setView(cont)
            .setPositiveButton("Guardar") { _, _ -> Preferencias.setPresupuesto(this, casa.id, leerImporte(c.texto) ?: 0.0); dibujar() }
            .setNeutralButton("Quitar") { _, _ -> Preferencias.setPresupuesto(this, casa.id, 0.0); dibujar() }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun elegirAnticipacion() {
        val opciones = intArrayOf(2, 3, 5, 7, 10)
        MaterialAlertDialogBuilder(this).setTitle("¿Cuántos días antes avisar?")
            .setSingleChoiceItems(opciones.map { "$it días antes" }.toTypedArray(), opciones.indexOf(Preferencias.anticipacion(this))) { d, i ->
                Preferencias.setAnticipacion(this, opciones[i]); d.dismiss(); dibujar()
            }.setNegativeButton("Cancelar", null).show()
    }

    private fun buscarActualizacion() {
        Actualizador.marcarRevision(this)
        val app = applicationContext
        trabajar("Buscando una versión nueva…", { Actualizador.buscarEInstalar(app) }) { v ->
            if (v == null) aviso("Estás al día", "Tenés la última versión (${Actualizador.versionActual(this)}).")
            else aviso("Actualizando", "Se bajó la versión $v y se está instalando. Si Android lo pide, tocá «Actualizar».")
        }
    }

    private fun acercaDe() {
        aviso("Mi Vivienda ${Actualizador.versionActual(this)}",
            "App gratuita y de código abierto para quien vive en la casa: boletas, gastos, historial y vencimientos " +
                "de luz (EPEN), agua (Cooperativa), gas (Camuzzi), TCI (Municipalidad de San Martín de los Andes o de Junín de los Andes), " +
                "impuesto inmobiliario (Rentas Neuquén) y cuota IPVU.\n\n" +
                "No es una app oficial de esos organismos: abre sus portales públicos. Los datos quedan solo en tu teléfono, " +
                "sin cuentas, servidores ni publicidad.\n\nCompatible con la ficha de vivienda de SIGAV.\n\ngithub.com/${Avisos.REPO}")
    }
}
