#!/usr/bin/env bash
# build.sh - Compila, allinea e firma l'APK DVB TV (zero dipendenze Gradle!)
# Requisiti: Android SDK (android-34 + build-tools 34.0.0) e JDK 17.
# Uso: ./build.sh [--install <TV_IP:PORT>]

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
BT="${SDK}/build-tools/34.0.0"
PLATFORM="${SDK}/platforms/android-34/android.jar"

if command -v /usr/libexec/java_home >/dev/null 2>&1; then
  JAVA_HOME="$(/usr/libexec/java_home -v 17)"
fi
JAVAC="${JAVA_HOME}/bin/javac"
KEYTOOL="${JAVA_HOME}/bin/keytool"

BUILD="${SCRIPT_DIR}/build"
KS="${SCRIPT_DIR}/debug.keystore"

rm -rf "${BUILD}"
mkdir -p "${BUILD}/res" "${BUILD}/gen" "${BUILD}/classes" "${BUILD}/dex" "${BUILD}/out"

echo "[1/6] Compilazione risorse (aapt2 compile)..."
"${BT}/aapt2" compile --dir "${SCRIPT_DIR}/res" -o "${BUILD}/res/compiled.zip"

echo "[2/6] Link manifest e risorse (aapt2 link)..."
"${BT}/aapt2" link -I "${PLATFORM}" \
  --manifest "${SCRIPT_DIR}/AndroidManifest.xml" \
  --java "${BUILD}/gen" \
  -o "${BUILD}/out/unsigned.apk" \
  "${BUILD}/res/compiled.zip"

echo "[3/6] Compilazione Java..."
"${JAVAC}" -encoding UTF-8 -cp "${PLATFORM}" -d "${BUILD}/classes" \
  "${BUILD}/gen/it/salvucci/dvbtv/R.java" \
  "${SCRIPT_DIR}/src/it/salvucci/dvbtv/"*.java

echo "[4/6] Conversione DEX (d8)..."
find "${BUILD}/classes" -name '*.class' > "${BUILD}/classes_list.txt"
"${BT}/d8" --lib "${PLATFORM}" --output "${BUILD}/dex" $(cat "${BUILD}/classes_list.txt")

echo "[5/6] Packaging & zipalign..."
cp "${BUILD}/dex/classes.dex" "${BUILD}/out/classes.dex"
(cd "${BUILD}/out" && zip -q unsigned.apk classes.dex)
"${BT}/zipalign" -f 4 "${BUILD}/out/unsigned.apk" "${BUILD}/out/aligned.apk"

echo "[6/6] Firma APK..."
if [ ! -f "${KS}" ]; then
  "${KEYTOOL}" -genkey -v -keystore "${KS}" -storepass android -alias androiddebugkey \
    -keypass android -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=DVB TV Debug,O=Local,C=IT" >/dev/null 2>&1
fi
"${BT}/apksigner" sign --ks "${KS}" --ks-pass pass:android --key-pass pass:android \
  --out "${BUILD}/out/dvbtv.apk" "${BUILD}/out/aligned.apk"

ls -lh "${BUILD}/out/dvbtv.apk"

if [ "${1:-}" = "--install" ] && [ -n "${2:-}" ]; then
  TARGET="$2"
  echo "Installazione su ${TARGET}..."
  adb -s "${TARGET}" install -r "${BUILD}/out/dvbtv.apk"
  adb -s "${TARGET}" shell pm grant it.salvucci.dvbtv android.permission.READ_TV_LISTINGS
  adb -s "${TARGET}" shell cmd appops set it.salvucci.dvbtv ACCESS_RESTRICTED_SETTINGS allow || true
  adb -s "${TARGET}" shell settings put secure enabled_accessibility_services it.salvucci.dvbtv/it.salvucci.dvbtv.EpgKeyService
  adb -s "${TARGET}" shell settings put secure accessibility_enabled 1
  adb -s "${TARGET}" shell am start -n it.salvucci.dvbtv/.MainActivity
  echo "Installazione e configurazione completate."
fi
