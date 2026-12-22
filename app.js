(() => {
  const SOURCES = {
    free_tv_it: { label: 'Free-TV Italia', url: 'https://raw.githubusercontent.com/Free-TV/IPTV/master/playlists/playlist_italy.m3u8' },
    tundrak_plus: { label: 'Tundrak Plus', url: 'https://raw.githubusercontent.com/Tundrak/IPTV-Italia/main/iptvitaplus.m3u' },
    iptv_org_it: { label: 'iptv-org Italia', url: 'https://iptv-org.github.io/iptv/countries/it.m3u' },
  };
  const EPG_URL = 'https://epgshare01.online/epgshare01/epg_ripper_IT1.xml.gz';
  const TTL = 6 * 3600 * 1000;

  const SKY_TV8 = 'https://hlslive-web-gcdn-skycdn-it.akamaized.net/TACT/11223/tv8web/master.m3u8?hdnts=st=1764666351~exp=1829466206~acl=/*~hmac=b0e9165b6c55027903ad103c8219f363d8765eb300c0d9a339e9767fc3509556';
  const SKY_CIELO = 'https://hlslive-web-gcdn-skycdn-it.akamaized.net/TACT/11219/cieloweb/master.m3u8?hdnts=st=1764666351~exp=1829466206~acl=/*~hmac=b0e9165b6c55027903ad103c8219f363d8765eb300c0d9a339e9767fc3509556';
  const SKY_TG24 = 'https://hlslive-web-gcdn-skycdn-it.akamaized.net/TACT/12221/web/master.m3u8?hdnts=st=1764666351~exp=1829466206~acl=/*~hmac=b0e9165b6c55027903ad103c8219f363d8765eb300c0d9a339e9767fc3509556';
  const AURORA = 'https://streaming.aurora.enhanced.live/live/mpc/enl0eG1mLmVncmVzcy5mZDJ2eHI=/out/v1/IT_SIMULCAST/';

  const FALLBACKS = {
    la7: ['https://d3k8wzt41aflvx.cloudfront.net/LA7HD/Live.m3u8', 'https://d1chghleocc9sm.cloudfront.net/v1/master/3722c60a815c199d9c0ef36c5b73da68a62b09d1/cc-evfku205gqrtf/Live.m3u8'],
    la7d: ['http://102.129.186.182:81/la7d/index.m3u8'],
    la7cinema: ['http://102.129.186.182:81/la7d/index.m3u8'],
    tv8: [SKY_TV8, 'http://102.129.186.182:81/tv8/index.m3u8'],
    cielo: [SKY_CIELO],
    skytg24: [SKY_TG24],
    rai1: ['https://d3k8wzt41aflvx.cloudfront.net/RAI1/Live.m3u8'],
    rai2: ['https://d3k8wzt41aflvx.cloudfront.net/RAI2/Live.m3u8'],
    rai3: ['https://d3k8wzt41aflvx.cloudfront.net/RAI3/Live.m3u8'],
    nove: [AURORA + 'NOVE/CMAF/index.m3u8'],
    realtime: [AURORA + 'REALTIME/CMAF/index.m3u8'],
    dmax: [AURORA + 'DMAX/CMAF/index.m3u8'],
    giallo: [AURORA + 'GIALLO/CMAF/index.m3u8'],
    foodnetwork: [AURORA + 'FOODNETWORK/CMAF/index.m3u8'],
    warnertv: [AURORA + 'WARNERTV/CMAF/index.m3u8'],
    hgtv: [AURORA + 'HGTV/CMAF/index.m3u8'],
    super: ['https://495c5a85d9074f29acffeaea9e0215eb.msvdn.net/super/super_main/super_main_hbbtv/playlist.m3u8'],
    sportitalia: ['https://sportsitalia-samsungitaly.amagi.tv/playlist.m3u8'],
    donnatv: ['https://5f11919dca3bd.streamlock.net/donnatv/donnatv/playlist.m3u8'],
    supertennis: ['https://live-embed.supertennix.hiway.media/restreamer/supertennix_client/gpu-a-c0-16/restreamer/outgest/aa3673f1-e178-44a9-a947-ef41db73211a/manifest.m3u8'],
  };

  const ALIASES = {
    '20mediaset': '20', mediaset20: '20', canale20: '20', retequattro: 'rete4',
    rainews: 'rainews24', raisportpiu: 'raisport', cielotv: 'cielo', giallotv: 'giallo',
    warner: 'warnertv', twentyseven: '27twentyseven', mediasetitalia2: 'italia2',
  };

  const $ = id => document.getElementById(id);
  const video = $('video'), overlay = $('overlay');
  const statusText = $('statusText'), sourceSelect = $('sourceSelect');
  const searchInput = $('searchInput'), groupSelect = $('groupSelect');
  const channelList = $('channelList'), programList = $('programList');
  const tabChannels = $('tabChannels'), tabPrograms = $('tabPrograms');

  let sourceKey = localStorage.getItem('stv_src') || 'free_tv_it';
  let customUrl = localStorage.getItem('stv_custom_url') || '';
  let favs = new Set(JSON.parse(localStorage.getItem('stv_favs') || '[]'));
  let lastUrl = localStorage.getItem('stv_last') || '';
  let allChannels = [], visible = [], epgMap = new Map();
  let curCh = null, attempt = 0, hlsInst = null, hlsJsLoaded = false;

  const isDash = u => /\.mpd(\?|$)|manifest\(format=mpd/i.test(u || '');
  const isNativeHls = () => !!video.canPlayType('application/vnd.apple.mpegurl');
  const norm = s => {
    let k = (s || '').toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '')
      .replace(/@[a-z0-9]+$/i, '').replace(/\b(full\s*hd|fhd|hd|sd|uhd|4k|plus|italy|italia)\b/g, '')
      .replace(/[^a-z0-9]/g, '');
    return ALIASES[k] || k;
  };
  const fmtTime = ms => new Date(ms).toLocaleTimeString('it-IT', { hour: '2-digit', minute: '2-digit' });

  function showOverlay(msg, isErr = false) {
    overlay.textContent = msg;
    overlay.classList.toggle('err', isErr);
    overlay.classList.remove('hidden');
  }
  const hideOverlay = () => overlay.classList.add('hidden');

  function patchUrl(key, raw) {
    let u = raw.trim();
    if (u.startsWith('http://mediapolis.rai.it/')) u = 'https://mediapolis.rai.it/' + u.slice(25);
    if (u.includes('d3749synfikwkv.cloudfront.net')) return FALLBACKS.la7[0];
    if (u.includes('hlslive-web-gcdn-skycdn-it.akamaized.net') && u.includes('exp=1765449000')) {
      if (u.includes('tv8web')) return SKY_TV8;
      if (u.includes('cieloweb')) return SKY_CIELO;
      if (u.includes('/12221/web/')) return SKY_TG24;
    }
    if (u.includes('amg16146-wbdi-') && FALLBACKS[key]) return FALLBACKS[key][0];
    if (u.includes('vimnitaly.akamaized.net') && u.includes('/super/')) return FALLBACKS.super[0];
    if (u.includes('sportitaliaamd.akamaized.net/live/Sportitalia/')) return FALLBACKS.sportitalia[0];
    if (u.includes('sportitaliaamd.akamaized.net/live/Donna_TV/')) return FALLBACKS.donnatv[0];
    if (u.includes('live-embed.supertennix.hiway.media/')) return FALLBACKS.supertennis[0];
    if (key === 'la7d' && u.includes('d15umi5iaezxgx.cloudfront.net/LA7D/CLN/HLS/')) return FALLBACKS.la7d[0];
    return u;
  }

  function parseM3u(text) {
    const out = [], seen = new Set();
    let meta = null;
    for (const rawLine of text.split(/\r?\n/)) {
      const line = rawLine.trim();
      if (!line) continue;
      if (line.startsWith('#EXTINF:')) {
        const comma = line.lastIndexOf(',');
        const head = comma >= 0 ? line.slice(8, comma) : line.slice(8);
        let name = comma >= 0 ? line.slice(comma + 1).trim() : '';
        const attr = k => (head.match(new RegExp(k + '="([^"]*)"', 'i')) || [])[1] || '';
        let lcn = attr('tvg-chno');
        const br = name.match(/^\[(\d{1,4})]\s*(.+)$/);
        if (br) { if (!lcn) lcn = br[1]; name = br[2]; }
        name = name.replace(/\s*\((?:1080p|720p|576p|480p|360p|Geo-blocked|Not 24\/7)\)/gi, '')
          .replace(/[ⒼⓈⓎ]/g, '').trim();
        meta = { name, lcn, lcnInt: parseInt(lcn, 10) || 99999, group: attr('group-title') || 'Altro', tvgId: attr('tvg-id') };
      } else if (!line.startsWith('#') && meta) {
        const key = norm(meta.name);
        const url = patchUrl(key, line);
        if (/^https?:\/\//i.test(url) && meta.name && !seen.has(url)) {
          seen.add(url);
          const fbs = (FALLBACKS[key] || []).filter(f => f !== url);
          out.push({ ...meta, key, url, fbs, isRadio: /radio/i.test(meta.group) });
        }
        meta = null;
      }
    }
    out.sort((a, b) => (a.isRadio - b.isRadio) || (a.lcnInt - b.lcnInt) || a.name.localeCompare(b.name, 'it'));
    return out;
  }

  async function loadPlaylist(force = false) {
    const srcUrl = sourceKey === 'custom' ? customUrl : (SOURCES[sourceKey]?.url || SOURCES.free_tv_it.url);
    const label = sourceKey === 'custom' ? 'URL custom' : (SOURCES[sourceKey]?.label || 'Free-TV Italia');
    const cacheKey = 'stv_m3u_' + sourceKey;
    statusText.textContent = `${label}: caricamento...`;

    let text = '';
    if (!force) {
      const c = JSON.parse(localStorage.getItem(cacheKey) || 'null');
      if (c && c.text && Date.now() - c.ts < TTL) text = c.text;
    }
    if (!text) {
      try {
        const res = await fetch(srcUrl);
        if (!res.ok) throw new Error('HTTP ' + res.status);
        text = await res.text();
        try { localStorage.setItem(cacheKey, JSON.stringify({ ts: Date.now(), text })); } catch {}
      } catch (e) {
        const c = JSON.parse(localStorage.getItem(cacheKey) || 'null');
        if (c?.text) text = c.text;
        else { showOverlay(`Impossibile caricare ${label}\n(${e.message})`, true); return; }
      }
    }

    allChannels = parseM3u(text);
    populateGroups();
    applyFilter();
    statusText.textContent = `${label} • ${allChannels.length} canali`;
    if (!curCh && visible.length) {
      const start = visible.find(c => c.url === lastUrl) || visible[0];
      playChannel(start);
    }
    loadEpgBestEffort();
  }

  function populateGroups() {
    const groups = [...new Set(allChannels.map(c => c.group))].sort((a, b) => a.localeCompare(b, 'it'));
    const cur = groupSelect.value;
    groupSelect.innerHTML = '<option value="">Tutti (TV)</option><option value="__fav__">★ Preferiti</option>'
      + groups.map(g => `<option value="${g.replace(/"/g, '&quot;')}">${g}</option>`).join('');
    if ([...groupSelect.options].some(o => o.value === cur)) groupSelect.value = cur;
  }

  function applyFilter() {
    const q = searchInput.value.trim().toLowerCase();
    const g = groupSelect.value;
    visible = allChannels.filter(c => {
      if (g === '__fav__') { if (!favs.has(c.url)) return false; }
      else if (g) { if (c.group !== g) return false; }
      else if (c.isRadio && !q) return false;
      if (q && !c.name.toLowerCase().includes(q) && String(c.lcn) !== q && !c.group.toLowerCase().includes(q)) return false;
      return true;
    });
    tabChannels.textContent = `Canali (${visible.length})`;
    renderChannels();
  }

  function getProgs(ch) {
    if (!ch || !ch.epgId) return [];
    const now = Date.now();
    return (epgMap.get(ch.epgId) || []).filter(p => p.stop > now);
  }

  function renderChannels() {
    channelList.innerHTML = '';
    const frag = document.createDocumentFragment();
    visible.forEach(ch => {
      const li = document.createElement('li');
      const isCur = curCh && curCh.url === ch.url;
      li.className = 'item' + (isCur ? ' sel live' : '');
      const progs = getProgs(ch);
      const sub = progs[0] ? progs[0].title : `${ch.group} • ${isDash(ch.url) ? 'DASH' : 'HLS'}`;
      const tagCls = isDash(ch.url) ? 'tag dash' : 'tag hls';
      li.innerHTML = `
        <span class="num">${ch.lcnInt < 10000 ? ch.lcnInt : '•'}</span>
        <div class="info"><div class="title">${ch.name}</div><div class="sub">${sub}</div></div>
        ${favs.has(ch.url) ? '<span style="color:#FACC15">★</span>' : ''}
        <span class="${tagCls}">${isDash(ch.url) ? 'MPD' : 'HLS'}</span>
        ${isCur ? '<span class="dot"></span>' : ''}`;
      li.onclick = () => playChannel(ch);
      frag.appendChild(li);
    });
    channelList.appendChild(frag);
  }

  function renderPrograms() {
    const progs = getProgs(curCh);
    tabPrograms.textContent = `Programmi (${progs.length})`;
    programList.innerHTML = '';
    if (!progs.length) {
      programList.innerHTML = '<li class="item"><div class="info"><div class="title">Nessun dato EPG</div><div class="sub">In modalità statica epgshare01 potrebbe essere bloccato dal CORS del browser.</div></div></li>';
      return;
    }
    const now = Date.now();
    const frag = document.createDocumentFragment();
    progs.slice(0, 40).forEach(p => {
      const on = now >= p.start && now < p.stop;
      const li = document.createElement('li');
      li.className = 'item' + (on ? ' sel' : '');
      li.innerHTML = `<span class="p-time">${fmtTime(p.start)}–${fmtTime(p.stop)}</span>
        <div class="info"><div class="title">${p.title}</div>${p.desc ? `<div class="sub">${p.desc}</div>` : ''}</div>
        ${on ? '<span class="p-now">LIVE</span>' : ''}`;
      frag.appendChild(li);
    });
    programList.appendChild(frag);
  }

  function updateNowCard() {
    if (!curCh) return;
    $('nowBadge').textContent = curCh.lcnInt < 10000 ? curCh.lcnInt : '•';
    $('nowName').textContent = curCh.name;
    $('nowSub').textContent = `${curCh.group} • ${isDash(curCh.url) ? 'DASH (MPD)' : 'HLS'}`;
    const fb = $('favBtn');
    fb.textContent = favs.has(curCh.url) ? '★' : '☆';
    fb.classList.toggle('fav-on', favs.has(curCh.url));

    const progs = getProgs(curCh);
    if (!progs.length) { $('epgNow').innerHTML = ''; return; }
    const p = progs[0], now = Date.now();
    const pct = Math.max(0, Math.min(100, Math.round(((now - p.start) / (p.stop - p.start)) * 100)));
    $('epgNow').innerHTML = `<strong>${p.title}</strong> (${fmtTime(p.start)}–${fmtTime(p.stop)})
      <div class="prog-bar"><div style="width:${pct}%"></div></div>${p.desc || ''}`;
  }

  function urlsFor(ch) {
    const list = [ch.url, ...(ch.fbs || [])];
    // On Safari/iPadOS prefer HLS URLs before raw DASH (.mpd)
    if (isNativeHls()) list.sort((a, b) => isDash(a) - isDash(b));
    return [...new Set(list)];
  }

  function ensureHlsJs(cb) {
    if (window.Hls) return cb();
    if (hlsJsLoaded) return;
    hlsJsLoaded = true;
    const s = document.createElement('script');
    s.src = 'https://cdn.jsdelivr.net/npm/hls.js@1/dist/hls.min.js';
    s.onload = cb;
    s.onerror = () => showOverlay('hls.js non disponibile', true);
    document.head.appendChild(s);
  }

  function playUrl(ch, url) {
    if (hlsInst) { hlsInst.destroy(); hlsInst = null; }
    video.onerror = null;
    if (isDash(url) && isNativeHls()) {
      return nextFallback(ch, 'DASH non supportato nativamente da Safari');
    }
    showOverlay(`Connessione a ${ch.name}...`);
    if (isNativeHls() || !/\.m3u8|relinkerservlet/i.test(url)) {
      video.src = url;
      video.play().catch(() => {});
      video.onerror = () => nextFallback(ch, 'Stream offline, CORS o geo-bloccato');
    } else {
      ensureHlsJs(() => {
        if (!window.Hls?.isSupported()) return nextFallback(ch, 'HLS non supportato');
        hlsInst = new window.Hls({ enableWorker: true });
        hlsInst.loadSource(url);
        hlsInst.attachMedia(video);
        hlsInst.on(window.Hls.Events.MANIFEST_PARSED, () => video.play().catch(() => {}));
        hlsInst.on(window.Hls.Events.ERROR, (_, d) => { if (d.fatal) nextFallback(ch, 'Errore stream HLS'); });
      });
    }
  }

  function nextFallback(ch, reason) {
    const list = urlsFor(ch);
    attempt++;
    if (attempt < list.length) {
      playUrl(ch, list[attempt]);
    } else {
      showOverlay(`${ch.name}\n${reason}`, true);
    }
  }

  function playChannel(ch) {
    if (!ch) return;
    curCh = ch; attempt = 0; lastUrl = ch.url;
    localStorage.setItem('stv_last', ch.url);
    playUrl(ch, urlsFor(ch)[0]);
    updateNowCard(); renderChannels(); renderPrograms();
  }

  function stepChannel(delta) {
    if (!visible.length) return;
    const idx = visible.findIndex(c => curCh && c.url === curCh.url);
    const next = (Math.max(0, idx) + delta + visible.length) % visible.length;
    playChannel(visible[next]);
  }

  async function loadEpgBestEffort() {
    if (typeof DecompressionStream === 'undefined') return;
    try {
      const res = await fetch(EPG_URL);
      if (!res.ok) return;
      const xml = await new Response(res.body.pipeThrough(new DecompressionStream('gzip'))).text();
      const doc = new DOMParser().parseFromString(xml, 'text/xml');
      const byKey = new Map();
      allChannels.forEach(c => {
        byKey.set(c.key, [...(byKey.get(c.key) || []), c]);
        if (c.tvgId) {
          const tk = norm(c.tvgId.replace(/\.it$/i, ''));
          if (tk) byKey.set(tk, [...(byKey.get(tk) || []), c]);
        }
      });
      const needed = new Set();
      doc.querySelectorAll('channel').forEach(el => {
        const id = el.getAttribute('id') || '';
        const dn = el.querySelector('display-name')?.textContent || id;
        const k = norm(dn.replace(/\s+\d{2,4}$/, '')) || norm(id.replace(/\.it$/i, ''));
        const targets = byKey.get(k);
        if (targets) { targets.forEach(t => { if (!t.epgId) t.epgId = id; }); needed.add(id); }
      });
      const parseT = s => {
        const m = (s || '').match(/^(\d{4})(\d{2})(\d{2})(\d{2})(\d{2})(\d{2})\s*([+-]\d{4})?/);
        if (!m) return 0;
        const tz = m[7] ? `${m[7].slice(0,3)}:${m[7].slice(3)}` : 'Z';
        return Date.parse(`${m[1]}-${m[2]}-${m[3]}T${m[4]}:${m[5]}:${m[6]}${tz}`);
      };
      const now = Date.now(), minS = now - 3600e3, maxS = now + 48 * 3600e3;
      epgMap = new Map();
      doc.querySelectorAll('programme').forEach(el => {
        const ch = el.getAttribute('channel');
        if (!needed.has(ch)) return;
        const start = parseT(el.getAttribute('start')), stop = parseT(el.getAttribute('stop'));
        if (stop < minS || start > maxS || stop <= start) return;
        const arr = epgMap.get(ch) || [];
        arr.push({ start, stop, title: el.querySelector('title')?.textContent || '', desc: el.querySelector('desc')?.textContent || '' });
        epgMap.set(ch, arr);
      });
      epgMap.forEach(arr => arr.sort((a, b) => a.start - b.start));
      updateNowCard(); renderChannels(); renderPrograms();
    } catch { /* CORS blocked in static mode — fail silently */ }
  }

  video.addEventListener('playing', hideOverlay);
  video.addEventListener('waiting', () => { if (curCh) showOverlay(`Buffering ${curCh.name}...`); });

  sourceSelect.value = sourceKey;
  sourceSelect.onchange = () => {
    if (sourceSelect.value === 'custom') {
      const u = prompt('Inserisci URL playlist M3U:', customUrl || 'https://');
      if (!u || !/^https?:\/\//i.test(u)) { sourceSelect.value = sourceKey; return; }
      customUrl = u.trim(); localStorage.setItem('stv_custom_url', customUrl);
    }
    sourceKey = sourceSelect.value; localStorage.setItem('stv_src', sourceKey);
    groupSelect.value = ''; searchInput.value = ''; loadPlaylist(false);
  };
  $('refreshBtn').onclick = () => loadPlaylist(true);
  $('fullscreenBtn').onclick = () => {
    if (video.webkitEnterFullscreen) video.webkitEnterFullscreen();
    else if (video.requestFullscreen) video.requestFullscreen();
  };
  $('prevBtn').onclick = () => stepChannel(-1);
  $('nextBtn').onclick = () => stepChannel(1);
  $('favBtn').onclick = () => {
    if (!curCh) return;
    favs.has(curCh.url) ? favs.delete(curCh.url) : favs.add(curCh.url);
    localStorage.setItem('stv_favs', JSON.stringify([...favs]));
    updateNowCard(); renderChannels();
  };
  searchInput.oninput = applyFilter;
  groupSelect.onchange = applyFilter;
  tabChannels.onclick = () => { tabChannels.classList.add('active'); tabPrograms.classList.remove('active'); channelList.classList.remove('hidden'); programList.classList.add('hidden'); };
  tabPrograms.onclick = () => { tabPrograms.classList.add('active'); tabChannels.classList.remove('active'); programList.classList.remove('hidden'); channelList.classList.add('hidden'); renderPrograms(); };

  document.addEventListener('keydown', e => {
    if (e.target.tagName === 'INPUT') return;
    if (e.key === 'ArrowDown') stepChannel(1);
    else if (e.key === 'ArrowUp') stepChannel(-1);
    else if (e.key.toLowerCase() === 'f') $('fullscreenBtn').click();
  });

  if ('serviceWorker' in navigator) navigator.serviceWorker.register('sw.js').catch(() => {});
  loadPlaylist(false);
})();
