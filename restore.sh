#!/usr/bin/env bash
# restore.sh - Ripristino completo delle modifiche effettuate su Xiaomi TV A Pro (MiTV-MZTU0)
# Uso: ./restore.sh <TV_IP:PORT>   (oppure TARGET=<TV_IP:PORT> ./restore.sh)

set -u

TARGET="${1:-${TARGET:-}}"
if [ -z "${TARGET}" ]; then
  echo "Uso: ./restore.sh <TV_IP:PORT>"
  exit 1
fi
ADB="adb -s ${TARGET}"

echo "=== Ripristino Xiaomi TV A Pro su ${TARGET} ==="
${ADB} get-state >/dev/null 2>&1 || {
  echo "ERRORE: dispositivo ${TARGET} non connesso via ADB."
  exit 1
}

GROUP_A_SYSTEM_PKGS=(
  "com.mitv.tvhome.atv"
  "com.mitv.tvhome.oemtab"
  "com.mitv.tvhome.michannel"
  "com.google.android.play.games"
  "com.xiaomi.mitv.tvmanager"
  "com.miui.tv.analytics"
  "com.google.android.syncadapters.calendar"
  "com.xiaomi.tvqs.overseas.y24"
  "com.xiaomi.statistic"
  "com.android.tv.feedbackconsent"
  "com.google.android.feedback"
  "com.xiaomi.mitv.manualhelp"
  "com.xiaomo.tv.milegal"
  "com.mitv.toolhouse"
  "com.xiaomi.mitv.scenemode"
  "com.mediatek.calman"
  "com.android.printspooler"
)

GROUP_B_SYSTEM_PKGS=(
  "com.google.android.apps.tv.dreamx"
  "com.mitv.videoplayer"
  "com.mitv.tvhome.mitvplus"
  "com.google.android.youtube.tvmusic"
  "com.xiaomi.mitv.mediaexplorer"
  "com.xiaomi.mi_connect_service"
  "com.xiaomi.mimusic2"
  "com.mitv.gallery"
  "com.xiaomi.mitv.smartshare"
  "com.xiaomi.wfdsinkhelperservice"
)

echo "--- 1) Ripristino pacchetti di sistema (Gruppo A + Gruppo B) ---"
for pkg in "${GROUP_A_SYSTEM_PKGS[@]}" "${GROUP_B_SYSTEM_PKGS[@]}"; do
  echo -n "Ripristino ${pkg}: "
  ${ADB} shell cmd package install-existing --user 0 "${pkg}" || true
done

echo "--- 2) Promemoria app utente e aggiornamenti ---"
echo "  - com.google.android.videos (Google TV / Play Film): reinstallare dal Play Store se serve."
echo "  - com.google.android.tts (Google Speech/TTS): rimasto installato in versione di fabbrica; aggiornabile dal Play Store."

echo "--- 3) Ripristino impostazioni di sistema (global/secure) ---"
${ADB} shell settings put global window_animation_scale 1.0
${ADB} shell settings put global transition_animation_scale 1.0
${ADB} shell settings put global animator_duration_scale 1.0
${ADB} shell settings put global mitv_fast_cur_anim_scale 1.0
${ADB} shell settings put secure location_mode 3
${ADB} shell settings put secure screensaver_default_component "com.google.android.apps.tv.dreamx/.service.Backdrop"
${ADB} shell settings put secure screensaver_enabled 1
${ADB} shell settings put global hbbtv_support 1

echo "--- 4) Ripristino appops background ---"
APPOPS_PKGS=(
  "com.netflix.ninja"
  "com.disney.disneyplus"
  "com.amazon.amazonvideo.livingroom"
  "com.google.android.youtube.tv"
  "it.rainet.androidtv"
  "org.videolan.vlc"
)
for pkg in "${APPOPS_PKGS[@]}"; do
  ${ADB} shell cmd appops set "${pkg}" RUN_IN_BACKGROUND default || true
  ${ADB} shell cmd appops set "${pkg}" RUN_ANY_IN_BACKGROUND default || true
done

echo "--- 5) Verifica rapida ---"
${ADB} shell "settings get global window_animation_scale; settings get global transition_animation_scale; settings get global animator_duration_scale; settings get secure location_mode; settings get secure screensaver_default_component; settings get global hbbtv_support"
echo "=== Ripristino completato. Riavvio consigliato: adb -s ${TARGET} reboot ==="
