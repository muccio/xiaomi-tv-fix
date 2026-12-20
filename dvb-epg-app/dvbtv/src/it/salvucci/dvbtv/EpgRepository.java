package it.salvucci.dvbtv;

import android.content.Context;
import android.util.Log;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.Normalizer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

public class EpgRepository {
    private static final String TAG = "DvbTvEpg";
    public static final String DEFAULT_EPG_URL = "https://epgshare01.online/epgshare01/epg_ripper_IT1.xml.gz";
    private static final String CACHE_FILE = "epg_it.xml.gz";
    private static final long MAX_AGE_MS = 6L * 60L * 60L * 1000L;

    private static final Pattern STRIP_DIACRITICS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
    private static final Pattern NON_ALNUM = Pattern.compile("[^a-z0-9]");
    private static final Pattern TRAILING_DIGITS_ID = Pattern.compile("\\.\\.?\\d+\\.it$");

    private static final Map<String, String> MANUAL_ALIASES = new HashMap<>();
    static {
        // Common Italian DTT name variants -> canonical normalized key
        MANUAL_ALIASES.put("20mediaset", "20");
        MANUAL_ALIASES.put("mediaset20", "20");
        MANUAL_ALIASES.put("20mediasethd", "20");
        MANUAL_ALIASES.put("canale20", "20");
        MANUAL_ALIASES.put("retequattro", "rete4");
        MANUAL_ALIASES.put("canale5hd", "canale5");
        MANUAL_ALIASES.put("italia1hd", "italia1");
        MANUAL_ALIASES.put("rete4hd", "rete4");
        MANUAL_ALIASES.put("la7dhd", "la7d");
        MANUAL_ALIASES.put("la7cinema", "la7cinema");
        MANUAL_ALIASES.put("rai3tgr", "rai3");
        MANUAL_ALIASES.put("rainews", "rainews24");
        MANUAL_ALIASES.put("rainews24hd", "rainews24");
        MANUAL_ALIASES.put("raimoviehd", "raimovie");
        MANUAL_ALIASES.put("raigulphd", "raigulp");
        MANUAL_ALIASES.put("raiyoyohd", "raiyoyo");
        MANUAL_ALIASES.put("raisporthd", "raisport");
        MANUAL_ALIASES.put("raisportpiuhd", "raisport");
        MANUAL_ALIASES.put("raisportpiu", "raisport");
        MANUAL_ALIASES.put("raipremiumhd", "raipremium");
        MANUAL_ALIASES.put("raistoriahd", "raistoria");
        MANUAL_ALIASES.put("raiscuolahd", "raiscuola");
        MANUAL_ALIASES.put("skyarte", "skyarte");
        MANUAL_ALIASES.put("skytg24", "skytg24");
        MANUAL_ALIASES.put("giallo", "giallo");
        MANUAL_ALIASES.put("giallotv", "giallo");
        MANUAL_ALIASES.put("realtime", "realtime");
        MANUAL_ALIASES.put("dmax", "dmax");
        MANUAL_ALIASES.put("motortrend", "motortrend");
        MANUAL_ALIASES.put("foodnetwork", "foodnetwork");
        MANUAL_ALIASES.put("warner", "warnertv");
        MANUAL_ALIASES.put("warnertv", "warnertv");
        MANUAL_ALIASES.put("twentyseven", "27twentyseven");
        MANUAL_ALIASES.put("27twentyseven", "27twentyseven");
        MANUAL_ALIASES.put("twentyseven27", "27twentyseven");
        MANUAL_ALIASES.put("italia2", "italia2");
        MANUAL_ALIASES.put("mediasetitalia2", "italia2");
        MANUAL_ALIASES.put("mediasetextra", "mediasetextra");
        MANUAL_ALIASES.put("cine34", "cine34");
        MANUAL_ALIASES.put("topcrime", "topcrime");
        MANUAL_ALIASES.put("boing", "boing");
        MANUAL_ALIASES.put("boingplus", "boingplus");
        MANUAL_ALIASES.put("cartoonito", "cartoonito");
        MANUAL_ALIASES.put("k2", "k2");
        MANUAL_ALIASES.put("frisbee", "frisbee");
        MANUAL_ALIASES.put("super", "super");
        MANUAL_ALIASES.put("cielo", "cielo");
        MANUAL_ALIASES.put("tv2000", "tv2000");
        MANUAL_ALIASES.put("tgcom24", "tgcom24");
        MANUAL_ALIASES.put("paramountnetwork", "paramount");
        MANUAL_ALIASES.put("hgtv", "hgtv");
        MANUAL_ALIASES.put("homeandgarden", "hgtv");
        MANUAL_ALIASES.put("nove", "nove");
        MANUAL_ALIASES.put("tv8", "tv8");
        MANUAL_ALIASES.put("focus", "focus");
        MANUAL_ALIASES.put("iris", "iris");
        MANUAL_ALIASES.put("la5", "la5");
        MANUAL_ALIASES.put("la7", "la7");
    }

    public static class LoadResult {
        public final Map<String, List<EpgProgram>> programmesByEpgId;
        public final int matchedChannels;
        public final int totalEpgChannels;
        public final int totalProgrammes;
        public final long lastUpdatedMs;
        public final String sourceNote;

        public LoadResult(Map<String, List<EpgProgram>> programmesByEpgId, int matchedChannels,
                          int totalEpgChannels, int totalProgrammes, long lastUpdatedMs, String sourceNote) {
            this.programmesByEpgId = programmesByEpgId;
            this.matchedChannels = matchedChannels;
            this.totalEpgChannels = totalEpgChannels;
            this.totalProgrammes = totalProgrammes;
            this.lastUpdatedMs = lastUpdatedMs;
            this.sourceNote = sourceNote;
        }
    }

    public static String normalizeName(String raw) {
        if (raw == null) return "";
        String s = raw.trim().toLowerCase(Locale.ROOT);
        s = Normalizer.normalize(s, Normalizer.Form.NFD);
        s = STRIP_DIACRITICS.matcher(s).replaceAll("");
        // Remove common suffixes/tags
        s = s.replaceAll("\\btgr\\s+[a-z]+\\b", " ");
        s = s.replaceAll("\\b(full\\s*hd|fhd|hd|sd|uhd|4k|provvisorio|provisorio|plus)\\b", " ");
        s = s.replaceAll("\\s+piu\\b", " ");
        s = s.replace("+", "plus");
        // Keep exact "la5", "la7", "rai1" etc. without spaces
        s = NON_ALNUM.matcher(s).replaceAll("");
        if (MANUAL_ALIASES.containsKey(s)) {
            return MANUAL_ALIASES.get(s);
        }
        return s;
    }

    private static String normalizeEpgIdOrName(String id, String displayName) {
        String base = displayName != null && !displayName.trim().isEmpty() ? displayName : id;
        if (base == null) return "";
        String cleaned = base.trim().toLowerCase(Locale.ROOT);
        // Strip trailing channel numbers used by epgshare01 like "Rai 1 HD  101" or "Rai.Movie..5024.it"
        if (cleaned.endsWith(".it")) {
            cleaned = TRAILING_DIGITS_ID.matcher(cleaned).replaceAll("");
            cleaned = cleaned.replaceAll("\\.it$", "");
            cleaned = cleaned.replace('.', ' ');
        }
        cleaned = cleaned.replaceAll("\\s{2,}\\d{2,5}$", "");
        cleaned = cleaned.replaceAll("\\s+(10[1-9]|50\\d{1,2}|1[4-9]\\d|2\\d\\d)$", "");
        return normalizeName(cleaned);
    }

    public File getCacheFile(Context ctx) {
        return new File(ctx.getFilesDir(), CACHE_FILE);
    }

    public boolean needsDownload(Context ctx) {
        File f = getCacheFile(ctx);
        if (!f.exists() || f.length() < 10_000L) return true;
        return (System.currentTimeMillis() - f.lastModified()) > MAX_AGE_MS;
    }

    public boolean download(Context ctx, String urlStr) {
        File target = getCacheFile(ctx);
        File tmp = new File(ctx.getFilesDir(), CACHE_FILE + ".tmp");
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(12_000);
            conn.setReadTimeout(25_000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "DvbTvApp/1.0 AndroidTV");
            int code = conn.getResponseCode();
            if (code != 200) {
                Log.w(TAG, "EPG HTTP " + code);
                return false;
            }
            try (InputStream in = new BufferedInputStream(conn.getInputStream());
                 FileOutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[16 * 1024];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
            }
            if (tmp.length() < 10_000L) {
                tmp.delete();
                return false;
            }
            if (target.exists()) target.delete();
            return tmp.renameTo(target);
        } catch (Throwable t) {
            Log.e(TAG, "Download EPG failed", t);
            if (tmp.exists()) tmp.delete();
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public LoadResult loadFromCache(Context ctx, List<TvChannelItem> dvbChannels, String sourceNote) {
        File f = getCacheFile(ctx);
        if (!f.exists() || f.length() < 10_000L) {
            return new LoadResult(Collections.emptyMap(), 0, 0, 0, 0L, "Nessuna cache EPG");
        }

        // Index DVB channels by normalized key
        Map<String, List<TvChannelItem>> dvbByKey = new HashMap<>();
        for (TvChannelItem ch : dvbChannels) {
            ch.epgChannelId = null;
            if (!ch.normKey.isEmpty()) {
                dvbByKey.computeIfAbsent(ch.normKey, k -> new ArrayList<>()).add(ch);
            }
        }

        long now = System.currentTimeMillis();
        long minStop = now - 60L * 60L * 1000L;
        long maxStart = now + 72L * 60L * 60L * 1000L;

        Set<String> neededEpgIds = new HashSet<>();
        Map<String, List<EpgProgram>> map = new HashMap<>();
        int epgChannelCount = 0;
        int progCount = 0;

        // Date parsing helper (cached formatters)
        SimpleDateFormat sdfWithTz = new SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US);
        SimpleDateFormat sdfNoTz = new SimpleDateFormat("yyyyMMddHHmmss", Locale.US);
        sdfNoTz.setTimeZone(TimeZone.getTimeZone("Europe/Rome"));

        try (FileInputStream fis = new FileInputStream(f);
             GZIPInputStream gis = new GZIPInputStream(new BufferedInputStream(fis), 32 * 1024)) {
            XmlPullParser parser = Xml.newPullParser();
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
            parser.setInput(gis, "UTF-8");

            String currentChannelId = null;
            String currentDisplayName = null;
            String progChannel = null;
            long progStart = 0;
            long progStop = 0;
            String progTitle = "";
            String progDesc = "";
            String progCat = "";
            String currentTag = null;

            int event = parser.getEventType();
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    String tag = parser.getName();
                    currentTag = tag;
                    if ("channel".equals(tag)) {
                        currentChannelId = parser.getAttributeValue(null, "id");
                        currentDisplayName = null;
                    } else if ("programme".equals(tag)) {
                        progChannel = parser.getAttributeValue(null, "channel");
                        if (progChannel != null && neededEpgIds.contains(progChannel)) {
                            progStart = parseXmltvTime(parser.getAttributeValue(null, "start"), sdfWithTz, sdfNoTz);
                            progStop = parseXmltvTime(parser.getAttributeValue(null, "stop"), sdfWithTz, sdfNoTz);
                            if (progStop >= minStop && progStart <= maxStart && progStop > progStart) {
                                progTitle = "";
                                progDesc = "";
                                progCat = "";
                            } else {
                                progChannel = null;
                            }
                        } else {
                            progChannel = null;
                        }
                    }
                } else if (event == XmlPullParser.TEXT) {
                    String txt = parser.getText();
                    if (txt != null) {
                        if ("display-name".equals(currentTag) && currentChannelId != null && currentDisplayName == null) {
                            currentDisplayName = txt.trim();
                        } else if (progChannel != null) {
                            if ("title".equals(currentTag) && progTitle.isEmpty()) {
                                progTitle = txt.trim();
                            } else if ("desc".equals(currentTag) && progDesc.isEmpty()) {
                                progDesc = txt.trim();
                            } else if ("category".equals(currentTag) && progCat.isEmpty()) {
                                progCat = txt.trim();
                            }
                        }
                    }
                } else if (event == XmlPullParser.END_TAG) {
                    String tag = parser.getName();
                    if ("channel".equals(tag) && currentChannelId != null) {
                        epgChannelCount++;
                        String key1 = normalizeEpgIdOrName(currentChannelId, currentDisplayName);
                        String key2 = normalizeEpgIdOrName(currentChannelId, null);
                        // Also try display name without spaces/tv
                        String matchedKey = null;
                        if (dvbByKey.containsKey(key1)) matchedKey = key1;
                        else if (dvbByKey.containsKey(key2)) matchedKey = key2;
                        else if (key1.endsWith("tv") && dvbByKey.containsKey(key1.substring(0, key1.length() - 2))) {
                            matchedKey = key1.substring(0, key1.length() - 2);
                        }
                        if (matchedKey != null) {
                            List<TvChannelItem> targets = dvbByKey.get(matchedKey);
                            boolean assignedAny = false;
                            for (TvChannelItem ch : targets) {
                                if (ch.epgChannelId == null) {
                                    ch.epgChannelId = currentChannelId;
                                    assignedAny = true;
                                }
                            }
                            if (assignedAny) {
                                neededEpgIds.add(currentChannelId);
                            }
                        }
                        currentChannelId = null;
                        currentDisplayName = null;
                    } else if ("programme".equals(tag) && progChannel != null) {
                        if (!progTitle.isEmpty()) {
                            map.computeIfAbsent(progChannel, k -> new ArrayList<>())
                                    .add(new EpgProgram(progStart, progStop, progTitle, progDesc, progCat));
                            progCount++;
                        }
                        progChannel = null;
                    }
                    currentTag = null;
                }
                event = parser.next();
            }
        } catch (Throwable t) {
            Log.e(TAG, "Parse EPG failed", t);
            return new LoadResult(Collections.emptyMap(), 0, epgChannelCount, 0, f.lastModified(), "Errore lettura EPG");
        }

        // Deduplicate & sort each channel's programmes by startMs
        for (List<EpgProgram> list : map.values()) {
            list.sort(Comparator.comparingLong(p -> p.startMs));
        }

        int matched = 0;
        for (TvChannelItem ch : dvbChannels) {
            if (ch.epgChannelId != null && map.containsKey(ch.epgChannelId) && !map.get(ch.epgChannelId).isEmpty()) {
                matched++;
            }
        }

        Log.i(TAG, "EPG loaded: epgCh=" + epgChannelCount + " matched=" + matched + " progs=" + progCount);
        return new LoadResult(map, matched, epgChannelCount, progCount, f.lastModified(), sourceNote);
    }

    private static long parseXmltvTime(String s, SimpleDateFormat withTz, SimpleDateFormat noTz) {
        if (s == null || s.length() < 14) return 0L;
        try {
            if (s.length() >= 19 && (s.contains("+") || s.contains("-"))) {
                Date d = withTz.parse(s.trim());
                return d != null ? d.getTime() : 0L;
            }
            Date d = noTz.parse(s.substring(0, 14));
            return d != null ? d.getTime() : 0L;
        } catch (Throwable ignored) {
            return 0L;
        }
    }
}
