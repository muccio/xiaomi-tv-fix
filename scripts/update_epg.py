#!/usr/bin/env python3
"""Generate compact epg.json from epgshare01 Italian XMLTV feed (stdlib only)."""
import datetime
import gzip
import json
import os
import re
import sys
import unicodedata
import urllib.request
import xml.etree.ElementTree as ET

EPG_URL = "https://epgshare01.online/epgshare01/epg_ripper_IT1.xml.gz"
OUT_PATH = sys.argv[1] if len(sys.argv) > 1 else "epg.json"
MAX_DESC = 180

ALIASES = {
    "20mediaset": "20", "mediaset20": "20", "20mediasethd": "20", "canale20": "20",
    "retequattro": "rete4", "canale5hd": "canale5", "italia1hd": "italia1", "rete4hd": "rete4",
    "la7dhd": "la7d", "rai3tgr": "rai3", "rainews": "rainews24", "rainews24hd": "rainews24",
    "raimoviehd": "raimovie", "raigulphd": "raigulp", "raiyoyohd": "raiyoyo",
    "raisporthd": "raisport", "raisportpiuhd": "raisport", "raisportpiu": "raisport",
    "raipremiumhd": "raipremium", "raistoriahd": "raistoria", "raiscuolahd": "raiscuola",
    "giallotv": "giallo", "warner": "warnertv", "twentyseven": "27twentyseven",
    "twentyseven27": "27twentyseven", "mediasetitalia2": "italia2", "cielotv": "cielo",
    "homeandgarden": "hgtv", "paramountnetwork": "paramount",
}


def norm(raw: str) -> str:
    if not raw:
        return ""
    s = raw.strip().lower()
    s = "".join(c for c in unicodedata.normalize("NFD", s) if unicodedata.category(c) != "Mn")
    s = re.sub(r"@[a-z0-9]+$", "", s)
    s = re.sub(r"\btgr\s+[a-z]+\b", " ", s)
    s = re.sub(r"\b(full\s*hd|fhd|hd|sd|uhd|4k|provvisorio|provisorio|plus|italy|italia)\b", " ", s)
    s = re.sub(r"\s+piu\b", " ", s)
    s = s.replace("+", "plus")
    s = re.sub(r"[^a-z0-9]", "", s)
    return ALIASES.get(s, s)


def norm_epg_id(cid: str, disp: str) -> str:
    base = (disp or cid or "").strip().lower()
    if base.endswith(".it"):
        base = re.sub(r"\.\.?\d+\.it$", "", base)
        base = re.sub(r"\.it$", "", base).replace(".", " ")
    base = re.sub(r"\s{2,}\d{2,5}$", "", base)
    base = re.sub(r"\s+(10[1-9]|50\d{1,2}|1[4-9]\d|2\d\d)$", "", base)
    return norm(base)


def parse_xmltv_time(s: str) -> int:
    if not s or len(s) < 14:
        return 0
    s = s.strip()
    m = re.match(r"^(\d{4})(\d{2})(\d{2})(\d{2})(\d{2})(\d{2})(?:\s*([+-]\d{4}))?", s)
    if not m:
        return 0
    y, mo, d, h, mi, sec, tz = m.groups()
    if tz:
        sign = 1 if tz[0] == "+" else -1
        off = datetime.timedelta(hours=int(tz[1:3]), minutes=int(tz[3:5])) * sign
        tzinfo = datetime.timezone(off)
    else:
        tzinfo = datetime.timezone.utc
    dt = datetime.datetime(int(y), int(mo), int(d), int(h), int(mi), int(sec), tzinfo=tzinfo)
    return int(dt.timestamp() * 1000)


def main():
    req = urllib.request.Request(EPG_URL, headers={"User-Agent": "StreamTvEpgBot/1.0"})
    with urllib.request.urlopen(req, timeout=30) as resp:
        gz_bytes = resp.read()
    xml_bytes = gzip.decompress(gz_bytes)
    root = ET.fromstring(xml_bytes)

    now_ms = int(datetime.datetime.now(datetime.timezone.utc).timestamp() * 1000)
    min_stop = now_ms - 3600 * 1000
    max_start = now_ms + 36 * 3600 * 1000

    id_to_key = {}
    for ch in root.findall("channel"):
        cid = ch.get("id") or ""
        dn_el = ch.find("display-name")
        dn = dn_el.text if dn_el is not None and dn_el.text else ""
        key = norm_epg_id(cid, dn) or norm_epg_id(cid, "")
        if cid and key:
            id_to_key[cid] = key

    channels = {}
    total_progs = 0
    for prog in root.findall("programme"):
        cid = prog.get("channel") or ""
        key = id_to_key.get(cid)
        if not key:
            continue
        start = parse_xmltv_time(prog.get("start") or "")
        stop = parse_xmltv_time(prog.get("stop") or "")
        if stop < min_stop or start > max_start or stop <= start:
            continue
        t_el = prog.find("title")
        title = (t_el.text or "").strip() if t_el is not None else ""
        if not title:
            continue
        d_el = prog.find("desc")
        desc = (d_el.text or "").strip().replace("\n", " ") if d_el is not None else ""
        if len(desc) > MAX_DESC:
            desc = desc[:MAX_DESC - 1].rstrip() + "…"
        channels.setdefault(key, []).append([start, stop, title, desc])
        total_progs += 1

    # Deduplicate & sort
    for key, plist in channels.items():
        plist.sort(key=lambda x: x[0])
        dedup = []
        last_key = None
        for p in plist:
            k = (p[0], p[2])
            if k != last_key:
                dedup.append(p)
                last_key = k
        channels[key] = dedup

    out_dir = os.path.dirname(os.path.abspath(OUT_PATH))
    if out_dir:
        os.makedirs(out_dir, exist_ok=True)
    payload = {"updated": now_ms, "channels": channels}
    with open(OUT_PATH, "w", encoding="utf-8") as f:
        json.dump(payload, f, ensure_ascii=False, separators=(",", ":"))

    size_kb = os.path.getsize(OUT_PATH) / 1024
    print(f"Generated {OUT_PATH}: {len(channels)} channels, {total_progs} programmes, {size_kb:.1f} KB")


if __name__ == "__main__":
    main()
