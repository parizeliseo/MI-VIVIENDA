# Mi Vivienda 🏠

App Android **gratuita y de código abierto** para quien vive en la casa: boletas, gastos, historial y vencimientos de **luz (EPEN)**, **agua (Cooperativa de Agua)**, **gas (Camuzzi)**, **TCI** (Municipalidad de San Martín de los Andes o de Junín de los Andes), **impuesto inmobiliario (Rentas Neuquén)**, **cuota IPVU** y cualquier otro gasto fijo.

📘 **[Guía de usuario](GUIA_DE_USUARIO.md)** (también dentro de la app) · 📦 **[Descargar el APK](../../releases/latest)**

<img src="docs/capturas/02_inicio.jpg" width="230"> <img src="docs/capturas/07_gastos.jpg" width="230"> <img src="docs/capturas/08_mis_boletas.jpg" width="230">

## Funciones

- **Portales oficiales dentro de la app:**
  - el número de cuenta se pega con un toque;
  - cada PDF que entrega el portal se **guarda solo**, se **lee** (importe, vencimiento, mes y consumo) y se confirma;
  - no se guardan duplicados;
  - los pagos se abren en el navegador.
- **TCI según la localidad:** usa el portal de la Municipalidad de San Martín de los Andes o el de Junín de los Andes.
- **Boletas a mano, desde un PDF o compartidas** desde WhatsApp, el correo o Descargas («Guardar en Mi Vivienda»).
- **Para pagar:** boletas sin pagar ordenadas por vencimiento, con las vencidas en rojo.
- **Avisos con sonido** unos días antes (configurable), el día anterior y el mismo día.
- **Mis boletas:**
  - filtros, búsqueda y 6 formas de ordenar;
  - selección de varias para **compartirlas** (PDF con nombre claro más un resumen) o **guardarlas en una carpeta** del teléfono o de Drive, ordenadas por *Servicio / Año*;
  - marcar varias como pagadas.
- **Gastos:**
  - total anual, promedio, mes más caro y comparación con el año anterior en los mismos meses;
  - gráfico apilado por servicio;
  - totales por servicio y por rubro;
  - consumo en kWh y m³ por servicio.
- **Presupuesto mensual** con indicador en el inicio.
- **Varias casas** en la misma app.
- **Ficha de SIGAV:** importa la vivienda, los servicios y las boletas exportadas por el [sistema de administración de viviendas](https://github.com/parizeliseo/ADMINISTRADOR-DE-VIVIENDA).
- **Respaldo completo** (.zip con datos y PDF) y **planilla CSV** para Excel.
- **Actualización automática** desde las Releases de este repositorio.
- **Guía de uso** completa dentro de la app.

## Privacidad

Sin servidores propios, sin cuentas, sin publicidad ni estadísticas. Los datos quedan solo en el teléfono. La app se conecta con los portales que abre el usuario y con GitHub para buscar actualizaciones.

## Instalar

Bajá `MiVivienda-vX.Y.apk` desde **[Releases](../../releases/latest)** y permití «Instalar apps desconocidas». Requiere Android 8.0 o superior. Después se actualiza sola.

## Compilar

```bash
./gradlew testDebugUnitTest    # pruebas: lector de boletas, datos, ficha SIGAV y todas las pantallas (con capturas)
./gradlew assembleRelease      # APK en app/build/outputs/apk/release/
```

Cada push a `main` compila y prueba con GitHub Actions. Si cambió `versionName` en `app/build.gradle.kts` y están los secretos de firma ([firma/LEEME.md](firma/LEEME.md)), publica la Release con el APK y las apps instaladas se actualizan solas.

Tecnología: Kotlin, Android Gradle Plugin 9.5, SDK 37 (mínimo Android 8.0), Material 3, WorkManager, PDFBox-Android, PackageInstaller y R8.

## Estructura

| Archivo | Qué hace |
|---|---|
| `Modelo.kt` | Casas, servicios (con portal, rótulo del número y unidad de consumo), boletas y períodos |
| `Datos.kt` | Almacenamiento en JSON con escritura segura; cuentas de gastos |
| `Lector.kt` | Lectura de boletas PDF (importe, vencimiento, período, consumo, comprobante) |
| `Archivos.kt` | PDF sin duplicados, copia en Descargas, descargas con la sesión del portal |
| `Compartir.kt` | Orden de boletas, compartir varias, guardar en carpeta Servicio/Año |
| `Respaldo.kt` | Ficha de SIGAV, respaldo .zip y planilla CSV |
| `Avisos.kt` | Avisos de vencimiento y trabajo en segundo plano |
| `Actualizador.kt` | Actualización automática desde GitHub con PackageInstaller |
| `MainActivity.kt` | Inicio |
| `ServicioActivity.kt` | Ficha, resumen y gráfico de cada servicio |
| `PortalActivity.kt` | Portales oficiales con captura de PDF |
| `BoletaActivity.kt` | Alta y edición de boletas, lectura del PDF |
| `HistorialActivity.kt` | Mis boletas: filtros, búsqueda, orden y selección |
| `GastosActivity.kt` | Gastos por mes, año, servicio y rubro |
| `AjustesActivity.kt` | Más opciones |
| `GuiaActivity.kt` | Guía de uso dentro de la app |
| `CasaActivity.kt` | Casa y servicios |
| `ImportarActivity.kt` | Recibe PDF, fichas y respaldos compartidos desde otras apps |

## Licencia

MIT. No es una app oficial del EPEN, la Cooperativa de Agua, Camuzzi, las municipalidades, Rentas ni el IPVU: abre sus portales públicos.
