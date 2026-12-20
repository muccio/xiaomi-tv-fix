# Segnalazione Bug — Xiaomi TV A Pro (`MiTV-MZTU0`) Guida Canali (EPG)

## Canali ufficiali di invio
- **Email Assistenza Xiaomi Italia:** `service.it@support.mi.com`
- **Numero Verde Xiaomi Italia:** `800 690 921` (lun–ven 9:00–20:00, sab 9:00–18:00)
- **Live Chat / Assistenza Italia:** https://www.mi.com/it
- **Xiaomi Community Global (sezione Mi TV / Bug Report):** https://new.c.mi.com/global/
- **Allegato log pulito (senza ID personali):** `xiaomi_epg_log_excerpt.txt`

> Prima di inviare l'email, sostituisci `[INSERISCI QUI IL NUMERO DI SERIE S/N]` se vuoi fornirlo (si trova su **Impostazioni → Sistema → Informazioni → Stato / Etichetta posteriore**).

---

## Versione in ITALIANO (per `service.it@support.mi.com`)

**Oggetto:** Segnalazione bug software Live TV / EPG su Xiaomi TV A Pro (`MiTV-MZTU0`, Android TV 14, build `V816.0.26.10.30.2.URTMIXM`)

Buongiorno,

segnalo due bug riproducibili nella Guida Canali (EPG) dell'app di sistema **Live TV (`com.mitv.livetv`)** sul mio televisore **Xiaomi TV A Pro** utilizzato in **Italia (DVB-T / DVB-T2)**.

### Dati dispositivo e firmware
- **Modello:** Xiaomi TV A Pro (`MiTV-MZTU0`, board `river`)
- **Numero di serie (S/N):** `[INSERISCI QUI IL NUMERO DI SERIE S/N]`
- **Sistema:** Android TV / Google TV 14 (SDK 34), regione `it` (`ITA`)
- **Build precedente testata:** `UKN1.240806.017.V816.0.26.6.2.6.URTMIXM` (`com.mitv.livetv 3.3.148.1_release`)
- **Build attuale (post-OTA):** `UKN1.240806.017.V816.0.26.10.30.2.URTMIXM`, patch sicurezza `2026-10-05` (`com.mitv.livetv 3.3.149.005_release`, `com.mediatek.dtv.tvinput.dvbtuner 0.c27.0_10091228_rel`)

### Descrizione dei bug
1. **Assenza del riquadro di anteprima video nell'EPG:** aprendo la guida canali (`com.mitv.livetv/.epg.EpgActivity`), il video non viene mostrato nella finestra di anteprima; `TvViewWrapper` riceve coordinate nulle (`rect: l 0 t 0 r 0 b 0`) e reimposta il layer video a schermo intero dietro la griglia (`w -1 h -1`).
2. **Impossibilità di cambiare correttamente canale/programma dall'EPG:**
   - Sui canali che mostrano un solo evento (`programCount: 1`), premendo **Sinistra** (`KEYCODE_DPAD_LEFT`) il cursore esce dai blocchi e si porta a `FocusX = -1, focusIndex = -1` (rilevato 49 volte in una sola sessione), rendendo inefficace il tasto `OK`.
   - Quando parte il comando di sintonia verso un canale (es. `Rai Movie`, `channel_id=2048`), il `EventBarkerDownloaderByServiceList` si arresta ma si riavvia dopo ~0,4 secondi riprendendo l'unico tuner fisico (`TunerIdx[0]`) sulla frequenza Barker (`490000 KHz`).
3. **Informazioni EPG quasi vuote:** nella sessione acquisita il tuner riceve regolarmente titoli/trame sul mux sintonizzato, ma nell'EPG `getPresentEventInfo` restituisce `bundle is null` su **1.814 su 1.909** interrogazioni (95%) e `getFollowingEventInfo` su **29 su 32** (91%). Nei log sono presenti anche `EVENT_LINKAGE_EPG_DISABLE` per `operator[900]` (Italia) ed errori demux sulla tabella EIT (`PID 0x12`, `tableId 0x4e`: `remain section data length = 32 is not enough for a complete section length = 298`).

### Prove già effettuate (il problema persiste)
- Aggiornamento OTA completo da `V816.0.26.6.2.6.URTMIXM` a `V816.0.26.10.30.2.URTMIXM` (con >1,8 GB liberi su `/data`).
- Verifica data/ora/fuso orario (`Europe/Rome`, `auto_time=1`, `auto_time_zone=1`).
- Pulizia dati/cache di `com.mitv.livetv` (`pm clear com.mitv.livetv`).
- Test con disattivazione temporanea di HbbTV (`hbbtv_support=0`; successivamente ripristinato a `1`).

### Passi per riprodurre
1. Avviare Live TV su un canale DVB-T italiano.
2. Aprire la Guida Canali (EPG).
3. Verificare l'assenza del riquadro video di anteprima e la scarsità di programmi oltre l'evento corrente.
4. Spostarsi su un canale con un solo programma visibile (es. Rai 4, Rai 5, Rai Movie), premere `Sinistra` e poi `OK`: il focus risulta perso (`FocusX = -1`) e la sintonia non va a buon fine.

### Estratto log `adb logcat`
Allego il file `xiaomi_epg_log_excerpt.txt` con le righe tecniche rilevanti (privo di identificativi personali).

Chiedo gentilmente di inoltrare la segnalazione al team software/firmware TV per una correzione in un prossimo aggiornamento OTA di `com.mitv.livetv` / `dvbtuner`.

Grazie, cordiali saluti.

---

## English Version (for Xiaomi Community Global / Engineering Team)

**Title:** `[Bug Report] MiTV-MZTU0 (river) - Live TV EPG missing preview window & broken channel/program switching (Italy DVB-T, Android TV 14)`

### Device & Software Info
- **Model:** Xiaomi TV A Pro (`MiTV-MZTU0`, board `river`)
- **Region / Broadcast:** Italy (`it` / `ITA`, DVB-T / DVB-T2, `operator[900]`)
- **OS:** Android TV / Google TV 14 (SDK 34)
- **Tested Builds (reproduces on both):**
  - Pre-OTA: `UKN1.240806.017.V816.0.26.6.2.6.URTMIXM` (`com.mitv.livetv 3.3.148.1_release`)
  - Post-OTA: `UKN1.240806.017.V816.0.26.10.30.2.URTMIXM` (security patch `2026-10-05`, `com.mitv.livetv 3.3.149.005_release`, `com.mediatek.dtv.tvinput.dvbtuner 0.c27.0_10091228_rel`)

### Summary of Bugs
1. **No video preview window in EPG:** `LiveTv_EpgActivity` calls `shrink()`, but `TvViewWrapper` receives an empty rect (`inEPG: true, ifFullScreen: true, rect: l 0 t 0 r 0 b 0`) and resets the video view to full screen behind the EPG overlay (`w -1 h -1`).
2. **Cannot reliably switch channel/program inside EPG:**
   - Pressing `KEYCODE_DPAD_LEFT` on a channel with `programCount: 1` (e.g., Rai Movie) sets `FocusX = -1, focusIndex = -1` (49 occurrences in one capture), causing `KEYCODE_DPAD_CENTER` to stop working.
   - When `epg_tune_to_channel` runs (e.g., `id=2048`), `EventBarkerDownloaderByServiceList` stops and immediately restarts ~0.4 s later, reclaiming single physical tuner `TunerIdx[0]` on `Freq=490000 KHz`.
3. **EPG grid mostly empty despite valid live EIT data:** `EventInfoManager.getPresentEventInfo` returns `bundle is null` for **1,814 / 1,909** queries (95%) and `getFollowingEventInfo` for **29 / 32** (91%). Demux also logs truncated EIT sections on `PID 0x12, tableId 0x4e` (`remain section data length = 32 is not enough for a complete section length = 298`) and `UcmDao` returns `EVENT_LINKAGE_EPG_DISABLE` for `operator[900]`.

### Verified Troubleshooting (no effect)
- Installed latest OTA update (`V816.0.26.10.30.2.URTMIXM`) with >1.8 GB free on `/data`.
- Verified system clock & timezone (`Europe/Rome`, `auto_time=1`, `auto_time_zone=1`).
- Cleared `com.mitv.livetv` data/cache (`pm clear com.mitv.livetv`).
- Tested toggling `settings put global hbbtv_support 0` (subsequently restored to `1`).

### Key `logcat` Excerpt (sanitized, no device IDs)
```text
I/TvInputMiddleware( 4733): [TvViewWrapper]setTvViewPosition. inEPG: true, ifFullScreen: true, rect: l 0 t 0 r 0 b 0
I/TvInputMiddleware( 4733): [TvViewWrapper]setTvViewPosition, full screen, set to default lp
I/TvInputMiddleware( 4733): [TvViewWrapper]setTvViewPosition. rect: l 0 t 0 w -1 h -1
I/LiveTv_EpgActivity( 4733): checkCurChannelIsBarkerOrNot ret 1, if it is 1, it is barker channel
I/LiveTv_EpgActivity( 4733): Receive event epg_tune_to_channel with TvChannel(id=2048, ..., displayName=Rai Movie, ...)
I/LiveTv_EpgActivity( 4733): send MSG_EPG_CHECK_BARKER_AND_TUNE 2048
I/LiveTv_TvView( 4733): TvView.tune.inputId:com.mediatek.dtv.tvinput.dvbtuner/.DvbTvInputService/HW0,channelUri:content://android.media.tv/channel/2048
I/LiveTv_EpgModel( 4733): getWholePage. FocusX is -1, FocusY is 4
D/EventBarkerDownloaderByServiceList( 1870): IDLE -> DOWNLOADING ...  (restarts ~0.4s after tune!)
F/        ( 9980): [MDrv_Tuner_DTV_SetTuner] TunerIdx[0] Freq=490000 KHz ucBw=8 Mhz u16Broadcast_type=2
E/SUB_HAL_DMX(  559): [_MI_DMX_ReadSectData, 712]: Error: remain section data length = 32 is not enough for a complete section length = 298!!!
E/TM_SectionFilter( 1870): read Filter rawData fail the size is 0
E/mtktv.stateMachine(  559): [checkTransition:76]: [filter_4104] Invalid action call for current OPENED state
D/UcmDao  ( 1870): return value[EVENT_LINKAGE_EPG_DISABLE]
D/ClientMngr( 1870): [handleAppNfyState] client_type: [hbbtv], status: [error app_status!!!]
E/FvpClmServiceProxy( 1870): FvpClmServiceProxy have not bound to FvpClmService
```
*(Full sanitized excerpt saved in `xiaomi_epg_log_excerpt.txt`.)*
