#!/usr/bin/env bash
# optimize_tv.sh - Debloat reversibile e ottimizzazione per Xiaomi TV A Pro (MiTV-MZTU0, Android TV 14)
# Uso: ./optimize_tv.sh <TV_IP:PORT>
# NON tocca: Kodi, Launcher Google TV, Setupwraith, Live TV/DVB/Tuner, Play Services, Play Store, OTA.

set -euo pipefail

TARGET="${1:-}"
if [ -z "${TARGET}" ]; then
  echo "Uso: ./optimize_tv.sh <TV_IP:PORT>"
  exit 1
fi
ADB="adb -s ${TARGET}"

echo "=== Verifica connessione ADB su ${TARGET} ==="
${ADB} get-state >/dev/null
${ADB} shell df -h /data

echo "=== 1) Screensaver fallback prima di rimuovere Ambient Mode (dreamx) ==="
${ADB} shell settings put secure screensaver_default_component com.android.dreams.basic/.Colors
${ADB} shell settings put secure screensaver_enabled 0

echo "=== 2) Rimozione video demo Calman ==="
${ADB} shell "rm -f /sdcard/Calman/calman_promotion_video.mp4 && rmdir /sdcard/Calman 2>/dev/null || true"

echo "=== 3) Google TTS: rimozione pacchetti voce e aggiornamento (resta versione di fabbrica) ==="
${ADB} shell pm clear com.google.android.tts || true
${ADB} shell pm uninstall com.google.android.tts || true

SYS_UPD_PKGS=(
  com.mitv.tvhome.atv
  com.mitv.tvhome.oemtab
  com.mitv.tvhome.michannel
  com.google.android.play.games
  com.xiaomi.mitv.tvmanager
  com.google.android.apps.tv.dreamx
  com.mitv.tvhome.mitvplus
  com.google.android.youtube.tvmusic
)

SYS_ONLY_PKGS=(
  com.miui.tv.analytics
  com.google.android.syncadapters.calendar
  com.xiaomi.tvqs.overseas.y24
  com.xiaomi.statistic
  com.android.tv.feedbackconsent
  com.google.android.feedback
  com.xiaomi.mitv.manualhelp
  com.xiaomo.tv.milegal
  com.mitv.toolhouse
  com.xiaomi.mitv.scenemode
  com.mediatek.calman
  com.android.printspooler
  com.mitv.videoplayer
  com.xiaomi.mitv.mediaexplorer
  com.xiaomi.mi_connect_service
  com.xiaomi.mimusic2
  com.mitv.gallery
  com.xiaomi.mitv.smartshare
  com.xiaomi.wfdsinkhelperservice
)

echo "=== 4) Rimozione aggiornamenti e disinstallazione per user 0 ==="
for pkg in "${SYS_UPD_PKGS[@]}"; do
  ${ADB} shell pm uninstall "${pkg}" || true
  ${ADB} shell pm uninstall --user 0 "${pkg}" || true
done
for pkg in "${SYS_ONLY_PKGS[@]}"; do
  ${ADB} shell pm uninstall --user 0 "${pkg}" || true
done

echo "=== 5) Ottimizzazioni reattività e background ==="
${ADB} shell settings put global window_animation_scale 0.5
${ADB} shell settings put global transition_animation_scale 0.5
${ADB} shell settings put global animator_duration_scale 0.5
${ADB} shell settings put global mitv_fast_cur_anim_scale 0.5
${ADB} shell settings put secure location_mode 0

APPOPS_PKGS=(
  com.netflix.ninja
  com.disney.disneyplus
  com.amazon.amazonvideo.livingroom
  com.google.android.youtube.tv
  it.rainet.androidtv
  org.videolan.vlc
)
for pkg in "${APPOPS_PKGS[@]}"; do
  ${ADB} shell cmd appops set "${pkg}" RUN_IN_BACKGROUND ignore || true
  ${ADB} shell cmd appops set "${pkg}" RUN_ANY_IN_BACKGROUND ignore || true
done

echo "=== 6) Pulizia cache ==="
${ADB} shell pm trim-caches 4G
${ADB} shell df -h /data
echo "=== Completato! Usa ./restore.sh ${TARGET} per ripristinare tutto. ==="
