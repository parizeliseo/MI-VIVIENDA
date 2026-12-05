# Firma del APK

Android solo instala una versión nueva encima de la anterior —y la actualización automática
solo funciona— si las dos están firmadas con la **misma clave**. La clave no se guarda en el
repositorio (es público): GitHub Actions la toma del secreto `FIRMA_KEYSTORE_B64`.

- `HUELLA.txt` tiene la huella SHA-256 del certificado esperado. La compilación la verifica y,
  si no coincide o falta el secreto, **no publica la Release** (el APK igual queda como artefacto).
- Secretos a cargar en *Settings → Secrets and variables → Actions → New repository secret*:
  - `FIRMA_KEYSTORE_B64`: el contenido del archivo `FIRMA_KEYSTORE_B64.txt` (la clave en base64).
  - `FIRMA_CLAVE`: la contraseña de la clave.
- Guardá una copia de esos dos datos en un lugar seguro: sin la clave no se pueden publicar
  actualizaciones que se instalen encima de las anteriores.

## Publicar la primera Release

1. Cargar los dos secretos de arriba.
2. *Actions → Compilar APK → Run workflow* (rama `main`).
3. Al terminar queda la Release `vX.Y` con `MiVivienda-vX.Y.apk`. Desde ahí, cada versión nueva
   (subir `versionCode` y `versionName` en `app/build.gradle.kts` y hacer push a `main`) se publica
   sola y las apps instaladas se actualizan solas.
