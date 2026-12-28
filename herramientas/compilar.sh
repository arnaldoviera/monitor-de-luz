#!/usr/bin/env bash
# Prueba y compila la app firmada. Uso: herramientas/compilar.sh <carpeta-de-la-firma>
# La carpeta tiene monitor-luz.jks y clave.txt. No va en el repositorio.
set -euo pipefail

firma="$(cd "${1:?Falta la carpeta de la firma}" && pwd)"
raiz="$(cd "$(dirname "$0")/.." && pwd)"
: "${ANDROID_HOME:?Falta ANDROID_HOME con el SDK de Android}"

export FP_GRID_RELEASE_STORE_FILE="$firma/monitor-luz.jks"
export FP_GRID_RELEASE_KEY_ALIAS="monitor-luz"
FP_GRID_RELEASE_STORE_PASSWORD="$(tr -d '\r\n' < "$firma/clave.txt")"
export FP_GRID_RELEASE_STORE_PASSWORD
export FP_GRID_RELEASE_KEY_PASSWORD="$FP_GRID_RELEASE_STORE_PASSWORD"

cd "$raiz/app-android"
sh ./gradlew testDebugUnitTest assembleRelease
echo "Listo: app-android/app/build/outputs/apk/release/"
