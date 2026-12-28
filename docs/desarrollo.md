# Modificar y compilar

## App

Kotlin y Jetpack Compose, desde Android 6 (API 23). Hace falta el SDK de Android con `ANDROID_HOME` definido.

```bash
# Pruebas y versión de desarrollo, sin clave de firma
cd app-android && sh ./gradlew testDebugUnitTest assembleDebug

# Pruebas y versión firmada, para instalar encima de la que está en el celular
herramientas/compilar.sh /ruta/a/firma   # con monitor-luz.jks y clave.txt
```

Antes de cada versión, subí `versionCode` y `versionName` en `app-android/app/build.gradle.kts`. La versión de desarrollo lleva otra firma: no se instala encima de la del celular.

| Qué | Dónde (en `app/src/main/java/com/flossypickle/poweroutagemonitor/`) |
|---|---|
| Detección y confirmación | `monitoring/` |
| Señal de vida | `integrations/healthcheck/` |
| Pantallas | `ui/` |
| Historial y ajustes | `storage/` |

## Tablero

Todo está en `tablero/monitor-de-luz.gs`: el servidor arriba y la página abajo. `appsscript.json` tiene los permisos y la configuración.

Para publicar un cambio, creá una versión nueva dentro de la **misma implementación**. Una implementación nueva cambia la dirección y habría que cargarla otra vez en el celular.

## Firma

El instalador de este repositorio está firmado con una clave que no se publica. Si compilás tu versión, usá una clave propia con el alias `monitor-luz` y guardala: sin ella no vas a poder actualizar la app sin desinstalarla.
