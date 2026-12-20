# Xiaomi TV A Pro (`MiTV-MZTU0`) — Fix Spazio, Debloat & App Custom `DVB TV`

Ottimizzazione reversibile, diagnosi bug EPG nativo e app Android TV nativa leggera (**`DVB TV`**, ~173 KB APK) con **anteprima live DVB-T/T2** e **guida EPG italiana completa** per **Xiaomi TV A Pro (`MiTV-MZTU0`, board `river`, Android TV / Google TV 14)**.

---

## Cosa contiene la repository

- **`dvb-epg-app/dvbtv/`** — App nativa **`DVB TV` v1.1** (`it.salvucci.dvbtv`), zero dipendenze Gradle:
  - Usa il tuner hardware **`com.mediatek.dtv.tvinput.dvbtuner/.DvbTvInputService/HW0`** tramite `android.media.tv.TvView` (video live sia a **schermo intero** che nel **riquadro di anteprima** dentro la guida).
  - Carica automaticamente **tutti i canali DVB-T/T2** ordinati per LCN (`READ_TV_LISTINGS`).
  - Scarica e memorizza in cache (aggiornamento ogni 6 ore) la guida XMLTV italiana da [`epgshare01.online`](https://epgshare01.online/epgshare01/epg_ripper_IT1.xml.gz) con parsing in streaming (`XmlPullParser` + `GZIPInputStream`) e abbinamento intelligente dei nomi canale (Rai, Mediaset, La7, Discovery, Sky free, ecc.).
  - Navigazione D-Pad fluida (mai `FocusX = -1`), tasti `0–9`, `CH+/CH-`, filtro *Solo canali con EPG* e banner info *Ora / A seguire*.
  - **`EpgKeyService`** (`AccessibilityService` con filtro tasti mirato): mappa il tasto **EPG / Guida** (`KEYCODE_GUIDE` / scanCode `362–365`) direttamente a `DVB TV` senza alterare nessun altro tasto.
  - Icona (`ic_launcher.png`) e banner Google TV (`tv_banner.png`) personalizzati.
  - **`build.sh`**: script di compilazione e installazione in 1 comando (`aapt2` + `javac` + `d8` + `zipalign` + `apksigner`).
- **`dvb-epg-app/probe/`** — Micro-APK diagnostico usato per verificare l'accesso al tuner TIF (`TvInputManager`, `TvContract`, `TvView`).
- **`optimize_tv.sh`** — Script di debloat reversibile e ottimizzazioni (libera ~690 MiB reali su `/data` per consentire l'OTA su partizioni da 4 GB, senza toccare Kodi, Launcher, Live TV, Play Services/Store o OTA).
- **`restore.sh`** — Ripristino completo di tutti i pacchetti rimossi (`cmd package install-existing --user 0`), impostazioni `global`/`secure` e `appops`.
- **`xiaomi_epg_bug_report.md` & `xiaomi_epg_log_excerpt.txt`** — Segnalazione tecnica pronta (IT + EN) e log `logcat` anonimizzato sui bug EPG di `com.mitv.livetv` (`3.3.148.1_release` e `3.3.149.005_release`).

---

## Risultati verificati su `MiTV-MZTU0`

| Metrica | Prima | Dopo |
|---|---|---|
| **Spazio `/data` libero** | `1.2G` (70% usato) | **`1.9G`** pre-OTA / **`1.8G`** post-OTA / **`1.6G`** con Kodi attivo |
| **Firmware** | `V816.0.26.6.2.6.URTMIXM` | **`V816.0.26.10.30.2.URTMIXM`** (patch `2026-10-05`) |
| **`com.mitv.livetv`** | `3.3.148.1_release` | `3.3.149.005_release` *(bug EPG ancora presenti)* |
| **Animazioni & location** | `1.0` / `location_mode=3` | **`0.5`** / **`location_mode=0`** |
| **Canali / EPG in `DVB TV`** | 3 eventi placeholder in `TvProvider` | **234 canali DVB-T • 82 abbinati • 4.273 eventi** |
| **Peso & RAM `DVB TV`** | — | **173 KB APK • ~35 MB PSS RAM** |

---

## Build e installazione `DVB TV`

Requisiti: **JDK 17**, **Android SDK** (`platforms/android-34` + `build-tools/34.0.0`), **`adb`**.

```bash
chmod +x dvb-epg-app/dvbtv/build.sh
./dvb-epg-app/dvbtv/build.sh --install <TV_IP:PORT>
```

### Comandi telecomando in `DVB TV`
- **Guida EPG (con anteprima live):**
  - `▲ / ▼`: scorre canali (o programmi nella colonna destra)
  - `▶ / ◀`: passa tra Canali e Programmi
  - `OK`: sintonizza in anteprima; secondo `OK` sul canale attivo (o su un programma) → **schermo intero**
  - `0–9`: sintonia diretta LCN
  - `MENU` / `INFO`: *Schermo intero*, *Solo canali con EPG / Tutti*, *Aggiorna EPG ora*, *Esci*
- **Schermo intero:**
  - `▲ / ▼` o `CH+ / CH-`: zapping con banner *Ora / A seguire*
  - `OK` o `Indietro`: ritorna alla guida EPG senza interrompere il video

---

## Debloat & Ripristino

```bash
# Applica pulizia reversibile e ottimizzazioni
chmod +x optimize_tv.sh restore.sh
./optimize_tv.sh <TV_IP:PORT>

# Ripristina tutto (pacchetti, animazioni, screensaver, location_mode, hbbtv_support, appops)
./restore.sh <TV_IP:PORT>
```

> **Note di sicurezza:**
> - Non vengono toccati `org.xbmc.kodi`, `com.google.android.apps.tv.launcherx`, `com.google.android.tungsten.setupwraith`, Live TV / DVB / Tuner, Google Play Services, Google Play Store o i servizi OTA.
> - Se usi Kodi con `plugin.video.wltvhelper` (`World Live TV`), ricorda che l'addon non ha un servizio in background: per aggiornare `wltv.xz` basta aprirlo periodicamente.

---

## Bug EPG nativo Xiaomi (`com.mitv.livetv`)

Documentato in [`xiaomi_epg_bug_report.md`](xiaomi_epg_bug_report.md):
1. `TvViewWrapper` riceve `rect: l 0 t 0 r 0 b 0` e forza fullscreen dietro la griglia (nessuna anteprima).
2. `FocusX = -1` premendo `Sinistra` sui canali a 1 evento (`OK` smette di selezionare).
3. `EventBarkerDownloaderByServiceList` si riavvia ~0,4 s dopo il cambio canale riprendendo `TunerIdx[0]` su `490000 KHz`.
4. `TvProvider` nativo contiene solo `FakeEventToAvoidGoogleCleanEpg` e il demux segnala sezioni troncate su PID `0x12` (EIT) + `EVENT_LINKAGE_EPG_DISABLE` sul profilo Italia.

---

## Tornare all'uso normale (chiusura sicurezza ADB)

Una volta verificato che tutto funzioni:
1. Sulla TV: **Impostazioni → Sistema → Opzioni sviluppatore → Debug USB / Debug wireless → Disattiva** (se non usi più ADB da Mac).
2. Opzionale: *Revoca autorizzazioni debug USB*.
3. Lascia **attiva** la voce di accessibilità **DVB TV - Tasto EPG** solo se vuoi che il tasto EPG del telecomando apra `DVB TV`.
4. Per disinstallare `DVB TV` in futuro: `adb -s <TV_IP:PORT> uninstall it.salvucci.dvbtv`.
