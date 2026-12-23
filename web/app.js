let session = { server: 'srv1', dns: '', username: '', password: '', info: {} };
let homeType = 'vod', homeItems = [], liveChannels = [], dramaItems = [], hls = null, heroIdx = 0;

window.addEventListener('DOMContentLoaded', () => {
    const s = JSON.parse(localStorage.getItem('iptv_creds') || 'null');
    if (s) {
        document.getElementById('username').value = s.username || '';
        document.getElementById('password').value = s.password || '';
    }
});

document.getElementById('toggle-pass').onclick = () => {
    const p = document.getElementById('password');
    p.type = p.type === 'password' ? 'text' : 'password';
};

async function callApi(params = {}) {
    const fd = new FormData();
    fd.append('server', session.server);
    fd.append('username', session.username);
    fd.append('password', session.password);
    for (const k in params) fd.append(k, params[k]);
    const r = await fetch('api.php', { method: 'POST', body: fd });
    return await r.json();
}

document.getElementById('login-form').onsubmit = async (e) => {
    e.preventDefault();
    const err = document.getElementById('login-error'), btn = document.getElementById('btn-login');
    err.classList.add('hidden'); btn.textContent = 'Entrando...'; btn.disabled = true;
    session.server = document.getElementById('server').value;
    session.username = document.getElementById('username').value.trim();
    session.password = document.getElementById('password').value.trim();
    try {
        const data = await callApi();
        if (data.user_info && data.user_info.auth == 1) {
            session.dns = data.stream_base; session.info = data.user_info;
            if (document.getElementById('remember-me').checked) {
                localStorage.setItem('iptv_creds', JSON.stringify({ username: session.username, password: session.password }));
            }
            fillAccountCard();
            document.getElementById('login-screen').classList.add('hidden');
            document.getElementById('app-screen').classList.remove('hidden');
            switchHomeSub('vod');
        } else throw new Error(data.error || 'Usuario o contraseña incorrectos');
    } catch (ex) {
        err.textContent = ex.message; err.classList.remove('hidden');
    } finally { btn.textContent = 'Entrar'; btn.disabled = false; }
};

function fillAccountCard() {
    const i = session.info;
    document.getElementById('set-server-name').textContent =
        document.getElementById('server').selectedOptions[0].textContent;
    document.getElementById('set-username').textContent = i.username;
    document.getElementById('set-status').textContent = i.status || 'ACTIVO';
    document.getElementById('set-cons').textContent = `${i.active_cons || 0}/${i.max_connections || 1}`;
    if (i.exp_date) {
        const expMs = i.exp_date * 1000;
        document.getElementById('set-exp').textContent = new Date(expMs).toLocaleDateString();
        document.getElementById('set-days').textContent = Math.max(0, Math.ceil((expMs - Date.now()) / 86400000));
    } else {
        document.getElementById('set-exp').textContent = 'Ilimitado';
        document.getElementById('set-days').textContent = '∞';
    }
}

document.getElementById('btn-logout').onclick = () => { if (hls) hls.destroy(); location.reload(); };

function switchTab(tab) {
    ['inicio','vivo','partidos','dramabox','ajustes'].forEach(t => {
        document.getElementById('tab-' + t).classList.toggle('hidden', t !== tab);
        const nav = document.getElementById('nav-' + t);
        nav.classList.toggle('tab-active', t === tab);
        nav.classList.toggle('text-zinc-500', t !== tab);
    });
    if (tab === 'vivo' && document.getElementById('live-cats').children.length === 0) initLive();
    if (tab === 'partidos' && document.getElementById('sports-channels').children.length === 0) initPartidos();
    if (tab === 'dramabox' && dramaItems.length === 0) initDramabox();
}

let heroTimer = null;
async function switchHomeSub(type) {
    homeType = type;
    document.getElementById("sub-vod").className = type === "vod" ? "pb-1.5 border-b-2 border-[#ff5e00] text-white" : "pb-1.5 border-b-2 border-transparent text-zinc-400";
    document.getElementById("sub-series").className = type === "series" ? "pb-1.5 border-b-2 border-[#ff5e00] text-white" : "pb-1.5 border-b-2 border-transparent text-zinc-400";
    document.getElementById("home-grid-title").innerHTML = `<span class="text-[#ff5e00] mr-1">🔥</span> ${type === "vod" ? "HOY RECOMIENDA" : "SERIES DESTACADAS"}`;
    const cats = await callApi({ action: type === "vod" ? "get_vod_categories" : "get_series_categories" });
    const box = document.getElementById("home-cats"); box.innerHTML = "";
    if (!Array.isArray(cats)) return;
    cats.forEach((c, idx) => {
        const b = document.createElement("button");
        b.innerHTML = `<span class="block text-[11px] font-black uppercase tracking-tight leading-tight line-clamp-2">${c.category_name}</span>`;
        b.className = "w-24 h-20 p-2 rounded-2xl bg-[#161616] border border-zinc-800 hover:border-[#ff5e00] flex items-center justify-center text-center shrink-0 transition";
        b.onclick = () => {
            document.querySelectorAll("#home-cats button").forEach(x => x.style.borderColor = "#27272a");
            b.style.borderColor = "#ff5e00";
            loadHomeItems(c.category_id);
        };
        box.appendChild(b);
        if (idx === 0) b.click();
    });
}
async function loadHomeItems(catId) {
    const items = await callApi({ action: homeType === "vod" ? "get_vod_streams" : "get_series", category_id: catId });
    homeItems = Array.isArray(items) ? items : [];
    startHeroCarousel(homeItems.slice(0, 5));
    renderPosterGrid(homeItems.slice(0, 60), "home-grid", homeType);
}
function startHeroCarousel(slides) {
    if (heroTimer) clearInterval(heroTimer);
    if (!slides.length) return;
    let idx = 0;
    const renderSlide = (i) => {
        const it = slides[i];
        document.getElementById("hero-title").textContent = it.name;
        document.getElementById("hero-img").src = it.stream_icon || it.cover || "";
        document.getElementById("hero-play-btn").onclick = () => homeType === "vod" ? openMovieDetail(it) : openSeries(it);
        const dots = document.getElementById("hero-dots");
        dots.innerHTML = slides.map((_, d) => `<span class="h-1.5 rounded-full transition-all ${d === i ? "w-4 bg-[#ff5e00]" : "w-1.5 bg-white/40"}"></span>`).join("");
    };
    renderSlide(0);
    heroTimer = setInterval(() => { idx = (idx + 1) % slides.length; renderSlide(idx); }, 4500);
}
function renderPosterGrid(list, gridId, mode) {
    const g = document.getElementById(gridId); g.innerHTML = '';
    list.forEach(it => {
        const d = document.createElement('div');
        d.className = 'bg-[#141414] rounded-xl overflow-hidden cursor-pointer border border-zinc-800 hover:border-[#ff5e00] transition';
        d.innerHTML = `<div class="aspect-[2/3] bg-zinc-900"><img src="${it.stream_icon || it.cover || ''}" onerror="this.style.opacity='0'" class="w-full h-full object-cover"></div><p class="p-1.5 text-[11px] font-semibold truncate">${it.name}</p>`;
        d.onclick = () => mode === 'vod' ? openMovieDetail(it) : openSeries(it);
        g.appendChild(d);
    });
}

document.getElementById('home-search').oninput = (e) => {
    const q = e.target.value.toLowerCase();
    renderPosterGrid(homeItems.filter(i => (i.name || '').toLowerCase().includes(q)).slice(0, 60), 'home-grid', homeType);
};
async function openMovieDetail(m) {
    const ext = m.container_extension || "mp4";
    const directUrl = `${session.dns}/movie/${session.username}/${session.password}/${m.stream_id}.${ext}`;
    const proxyUrl  = `stream.php?s=${session.server}&t=movie&u=${encodeURIComponent(session.username)}&p=${encodeURIComponent(session.password)}&id=${m.stream_id}&ext=${ext}`;
    const vlcIntent = `intent://${directUrl.replace(/^https?:\/\//, "")}#Intent;scheme=http;package=org.videolan.vlc;end`;

    document.getElementById("modal-title").textContent = m.name;
    const body = document.getElementById("modal-body");
    body.innerHTML = "<p class=\"text-center py-6 text-zinc-400 text-xs\">Cargando ficha...</p>";
    document.getElementById("media-modal").classList.remove("hidden");

    let info = {};
    try { const res = await callApi({ action: "get_vod_info", vod_id: m.stream_id }); info = res.info || {}; } catch (e) {}
    const bg = (info.backdrop_path && info.backdrop_path[0]) ? info.backdrop_path[0] : (m.stream_icon || "");

    body.innerHTML = `
    <div id="movie-stage" class="relative w-full aspect-video bg-black rounded-xl overflow-hidden mb-3 flex items-center justify-center border border-zinc-800">
        <img src="${bg}" class="absolute inset-0 w-full h-full object-cover opacity-55">
        <button onclick="startMoviePlayer('${directUrl}', '${proxyUrl}', false)" class="relative z-10 w-14 h-14 rounded-full bg-white text-black flex items-center justify-center shadow-xl">
            <svg class="w-6 h-6 ml-0.5" fill="currentColor" viewBox="0 0 24 24"><path d="M8 5v14l11-7z"/></svg>
        </button>
    </div>
    <h2 class="text-lg font-extrabold">${m.name}</h2>
    <p class="text-xs text-zinc-400 mb-3">${info.genre || "Película"} • <span class="text-[#ff5e00]">★ ${info.rating || "7.5"}</span> • <span class="uppercase text-zinc-500">${ext}</span></p>
    <div class="grid grid-cols-2 gap-2 mb-3">
        <button onclick="startMoviePlayer('${directUrl}', '${proxyUrl}', false)" class="bg-[#ff5e00] text-white font-bold py-2.5 rounded-xl text-xs">▶ Reproducir</button>
        <a href="${vlcIntent}" class="bg-zinc-800 border border-zinc-700 text-white font-bold py-2.5 rounded-xl text-xs text-center">Abrir en VLC</a>
    </div>
    <p class="text-xs text-zinc-300 mb-2">${info.plot || ""}</p>
    <p class="text-[11px] text-zinc-400"><b>Director:</b> ${info.director || "N/A"}</p>
    <p class="text-[11px] text-zinc-400"><b>Reparto:</b> ${info.cast || "N/A"}</p>`;
}

function startMoviePlayer(directUrl, proxyUrl, useProxy = false) {
    const stage = document.getElementById("movie-stage");
    const src = useProxy ? proxyUrl : directUrl;
    const vlcIntent = `intent://${directUrl.replace(/^https?:\/\//, "")}#Intent;scheme=http;package=org.videolan.vlc;end`;

    stage.innerHTML = `
      <video id="vod-video" controls autoplay playsinline class="w-full h-full bg-black" src="${src}"></video>
      <div class="absolute top-2.5 inset-x-0 flex justify-center gap-6 pointer-events-none">
        <button onclick="document.getElementById('vod-video').currentTime-=10" class="pointer-events-auto bg-black/60 text-white text-xs font-bold px-2.5 py-1 rounded-full">↺ 10s</button>
        <button onclick="document.getElementById('vod-video').currentTime+=10" class="pointer-events-auto bg-black/60 text-white text-xs font-bold px-2.5 py-1 rounded-full">10s ↻</button>
      </div>`;

    const v = document.getElementById("vod-video");
    v.onerror = () => {
        if (!useProxy && proxyUrl) {
            startMoviePlayer(directUrl, proxyUrl, true);
            return;
        }
        stage.innerHTML = `
          <div class="p-4 text-center flex flex-col items-center justify-center gap-2 bg-[#0d0d0d] w-full h-full">
            <div class="w-9 h-9 rounded-full border-2 border-red-500 text-red-500 flex items-center justify-center font-black">!</div>
            <p class="text-xs text-zinc-200 max-w-xs">Este video usa un códec (.mkv/AC3) no soportado por el navegador o el enlace está caído.</p>
            <div class="flex gap-2 mt-1">
              <button onclick="startMoviePlayer('${directUrl}', '${proxyUrl}', false)" class="bg-[#ff5e00] text-white font-bold px-4 py-2 rounded-full text-xs">Reintentar</button>
              <a href="${vlcIntent}" class="bg-zinc-800 border border-zinc-600 text-white font-bold px-4 py-2 rounded-full text-xs">Abrir en VLC</a>
            </div>
          </div>`;
    };
}
async function initLive() {
    const cats = await callApi({ action: 'get_live_categories' });
    const ul = document.getElementById('live-cats'); ul.innerHTML = '';
    if (!Array.isArray(cats)) return;
    cats.forEach((c, idx) => {
        const li = document.createElement('li'); li.textContent = c.category_name;
        li.className = 'px-3 py-3 cursor-pointer hover:bg-zinc-800 truncate font-semibold text-zinc-300';
        li.onclick = () => { document.getElementById('active-cat-label').textContent = c.category_name; loadLiveChannels(c.category_id); };
        ul.appendChild(li); if (idx === 0) li.click();
    });
}
async function loadLiveChannels(catId) {
    const list = await callApi({ action: 'get_live_streams', category_id: catId });
    liveChannels = Array.isArray(list) ? list : []; renderLiveChannels(liveChannels);
}
function renderLiveChannels(list) {
    const ul = document.getElementById('live-channels'); ul.innerHTML = '';
    list.forEach((ch, idx) => {
        const li = document.createElement('li'); li.className = 'flex items-center gap-2 px-3 py-2.5 cursor-pointer hover:bg-zinc-800';
        li.innerHTML = `<span class="text-zinc-500 font-bold w-5">${idx + 1}</span><img src="${ch.stream_icon || ''}" onerror="this.style.display='none'" class="w-7 h-7 object-contain"><span class="truncate">${ch.name}</span>`;
        li.onclick = () => playLive(ch); ul.appendChild(li);
    });
}
document.getElementById('live-search').oninput = (e) => renderLiveChannels(liveChannels.filter(c => (c.name || '').toLowerCase().includes(e.target.value.toLowerCase())));
function playLive(ch) {
    const v = document.getElementById('video-player'), url = `${session.dns}/live/${session.username}/${session.password}/${ch.stream_id}.ts`;
    document.getElementById('live-badge').textContent = 'EN VIVO: ' + ch.name;
    if (hls) hls.destroy();
    if (Hls.isSupported()) { hls = new Hls(); hls.loadSource(url); hls.attachMedia(v); hls.on(Hls.Events.MANIFEST_PARSED, () => v.play()); }
    else { v.src = url; v.play(); }
}
let sportsMatches = [], sportsSub = "horario", selectedDayOffset = 0;

async function initPartidos() {
    const box = document.getElementById("sports-channels");
    box.innerHTML = "<p class=\"text-center text-zinc-500 text-xs py-8\">Cargando cartelera deportiva...</p>";
    const cats = await callApi({ action: "get_live_categories" });
    if (!Array.isArray(cats)) return;
    const sportCats = cats.filter(c => /evento|deport|sport|futbol|espn|fox|liga|nba|nfl/i.test(c.category_name));
    const targetCats = sportCats.length ? sportCats.slice(0, 3) : [cats[0]];
    let all = [];
    for (const c of targetCats) {
        const list = await callApi({ action: "get_live_streams", category_id: c.category_id });
        if (Array.isArray(list)) all = all.concat(list.map(ch => ({ ...ch, _cat: c.category_name })));
    }
    sportsMatches = all.map(ch => parseSportChannel(ch));
    buildDaysBar();
    renderSportsView();
}

function parseSportChannel(ch) {
    const raw = ch.name || "";
    const timeMatch = raw.match(/(\d{1,2}:\d{2})/);
    const time = timeMatch ? timeMatch[1] : "21:00";
    let clean = raw.replace(/^\d+\s*[-:|]?\s*/, "").replace(/\d{1,2}:\d{2}/, "").trim();
    let league = ch._cat.replace(/eventos\s*/i, "").trim() || "Deportes";
    const leagueMatch = clean.match(/\(([^)]+)\)|\[([^\]]+)\]/);
    if (leagueMatch) {
        league = leagueMatch[1] || leagueMatch[2];
        clean = clean.replace(leagueMatch[0], "").trim();
    }
    const vsParts = clean.split(/\s+(?:vs\.?|v\.?|contra|-)\s+/i);
    const isFinished = /finalizado|terminado|end/i.test(raw);
    return {
        ch,
        time,
        league,
        isLive: !isFinished,
        teamA: vsParts[0] || clean,
        teamB: vsParts[1] || ""
    };
}

function switchSportsSub(sub) {
    sportsSub = sub;
    ["horario", "ligas", "dias"].forEach(t => {
        const el = document.getElementById("sp-tab-" + t);
        const active = t === sub;
        el.className = active ? "pb-2.5 border-b-2 border-[#ff5e00] text-[#ff5e00]" : "pb-2.5 border-b-2 border-transparent text-zinc-400";
    });
    document.getElementById("sports-days-bar").classList.toggle("hidden", sub !== "dias");
    renderSportsView();
}

function buildDaysBar() {
    const bar = document.getElementById("sports-days-bar");
    const daysNames = ["Dom", "Lun", "Mar", "Mié", "Jue", "Vie", "Sáb"];
    bar.innerHTML = "";
    for (let i = 0; i < 7; i++) {
        const d = new Date(Date.now() + i * 86400000);
        const label = i === 0 ? "Hoy" : (i === 1 ? "Mañana" : daysNames[d.getDay()]);
        const dateStr = String(d.getDate()).padStart(2, "0") + "/" + String(d.getMonth() + 1).padStart(2, "0");
        const btn = document.createElement("button");
        btn.className = `px-3.5 py-2 rounded-xl border text-center shrink-0 transition ${i === selectedDayOffset ? "bg-[#1f140d] border-[#ff5e00] text-[#ff5e00]" : "bg-[#141414] border-zinc-800 text-zinc-400"}`;
        btn.innerHTML = `<span class="block text-xs font-extrabold">${label}</span><span class="block text-[10px] opacity-80">${dateStr}</span>`;
        btn.onclick = () => { selectedDayOffset = i; buildDaysBar(); renderSportsView(); };
        bar.appendChild(btn);
    }
}

function matchRowHtml(m) {
    const badge = m.isLive
        ? `<span class="bg-emerald-950 text-emerald-400 border border-emerald-800/60 text-[9px] font-black px-1.5 py-0.5 rounded uppercase">EN VIVO</span>`
        : `<span class="text-zinc-500 text-[10px] font-bold">Finalizado</span>`;
    const center = m.teamB
        ? `<div class="flex items-center justify-center gap-1.5 text-xs font-bold text-white"><span class="truncate max-w-[105px]">${m.teamA}</span><span class="w-4 h-4 rounded-full bg-zinc-800 text-[9px] flex items-center justify-center shrink-0">⚽</span><span class="text-zinc-500 text-[10px]">vs</span><span class="w-4 h-4 rounded-full bg-zinc-800 text-[9px] flex items-center justify-center shrink-0">⚽</span><span class="truncate max-w-[105px]">${m.teamB}</span></div>`
        : `<div class="text-xs font-extrabold text-white truncate">${m.teamA}</div>`;
    return `
      <div onclick="openSportMatch(${m.ch.stream_id})" class="py-3 px-1 flex items-center justify-between gap-2 cursor-pointer hover:bg-zinc-900/60 transition">
        <div class="w-16 text-center shrink-0">
          ${badge}
          <span class="block text-xs font-bold text-zinc-300 mt-1">${m.time}</span>
        </div>
        <div class="flex-1 text-center min-w-0">
          ${center}
          <span class="block text-[10px] text-zinc-500 mt-0.5 truncate">${m.league}</span>
        </div>
        <button class="w-7 h-7 rounded-full ${m.isLive ? "bg-[#ff5e00]" : "bg-zinc-800"} text-white flex items-center justify-center shrink-0">
          <svg class="w-3.5 h-3.5 ml-0.5" fill="currentColor" viewBox="0 0 24 24"><path d="M8 5v14l11-7z"/></svg>
        </button>
      </div>`;
}

function openSportMatch(streamId) {
    const found = sportsMatches.find(m => m.ch.stream_id == streamId);
    if (found) { switchTab("vivo"); playLive(found.ch); }
}

function renderSportsView() {
    const box = document.getElementById("sports-channels");
    if (!sportsMatches.length) { box.innerHTML = "<p class=\"text-center text-zinc-500 text-xs py-8\">Sin eventos disponibles</p>"; return; }
    if (sportsSub === "ligas") {
        const groups = {};
        sportsMatches.forEach(m => { (groups[m.league] = groups[m.league] || []).push(m); });
        box.innerHTML = Object.entries(groups).map(([lg, items], idx) => {
            const liveCount = items.filter(x => x.isLive).length;
            return `
            <div class="py-2 border-none">
              <div onclick="document.getElementById('lg-body-${idx}').classList.toggle('hidden')" class="bg-[#18110c] border border-[#ff5e00]/60 rounded-2xl px-3.5 py-3 flex items-center justify-between cursor-pointer">
                <div class="flex items-center gap-2.5 min-w-0">
                  <span class="w-7 h-7 rounded-full bg-white text-black flex items-center justify-center text-xs shrink-0">⚽</span>
                  <span class="font-extrabold text-xs text-white truncate">${lg}</span>
                </div>
                <div class="flex items-center gap-2 shrink-0">
                  ${liveCount ? `<span class="bg-emerald-950 text-emerald-400 text-[9px] font-black px-2 py-0.5 rounded">${liveCount} EN VIVO</span>` : ""}
                  <span class="w-5 h-5 rounded-full bg-[#ff5e00]/20 text-[#ff5e00] text-[10px] font-bold flex items-center justify-center">${items.length}</span>
                  <span class="text-[#ff5e00] text-xs">▲</span>
                </div>
              </div>
              <div id="lg-body-${idx}" class="divide-y divide-zinc-900 mt-1">${items.map(matchRowHtml).join("")}</div>
            </div>`;
        }).join("");
    } else {
        const liveList = sportsMatches.filter(m => m.isLive);
        const finList = sportsMatches.filter(m => !m.isLive);
        let html = liveList.map(matchRowHtml).join("");
        if (finList.length) {
            html += `<div class="py-2.5 text-center text-[10px] font-extrabold text-zinc-500 uppercase tracking-wider bg-zinc-950/60">🏴 PARTIDOS FINALIZADOS</div>`;
            html += finList.map(matchRowHtml).join("");
        }
        box.innerHTML = html;
    }
}
async function initDramabox() {
    const cats = await callApi({ action: 'get_series_categories' });
    if (!Array.isArray(cats) || !cats[0]) return;
    const items = await callApi({ action: 'get_series', category_id: cats[0].category_id });
    dramaItems = Array.isArray(items) ? items : []; renderPosterGrid(dramaItems.slice(0, 60), 'drama-grid', 'series');
}
document.getElementById('drama-search').oninput = (e) => renderPosterGrid(dramaItems.filter(i => (i.name || '').toLowerCase().includes(e.target.value.toLowerCase())).slice(0, 60), 'drama-grid', 'series');
async function openSeries(s) {
    document.getElementById("modal-title").textContent = s.name;
    const b = document.getElementById("modal-body"); b.innerHTML = "Cargando episodios...";
    document.getElementById("media-modal").classList.remove("hidden");
    const data = await callApi({ action: "get_series_info", series_id: s.series_id });
    let html = `<div id="series-player-box"></div>`;
    for (const sea in (data.episodes || {})) {
        html += `<h4 class="font-bold text-[#ff5e00] my-2 text-xs">Temporada ${sea}</h4><div class="grid grid-cols-3 sm:grid-cols-5 gap-2">`;
        data.episodes[sea].forEach(ep => {
            const ext = ep.container_extension || "mp4";
            const u = `${session.dns}/series/${session.username}/${session.password}/${ep.id}.${ext}`;
            const p = `stream.php?s=${session.server}&t=series&u=${encodeURIComponent(session.username)}&p=${encodeURIComponent(session.password)}&id=${ep.id}&ext=${ext}`;
            const vlc = `intent://${u.replace(/^https?:\/\//, "")}#Intent;scheme=http;package=org.videolan.vlc;end`;
            html += `<button onclick="playSeriesEp('${u}','${p}','${vlc}','Ep. ${ep.episode_num}')" class="bg-zinc-800 hover:bg-[#ff5e00] p-2 rounded-lg text-xs font-bold">Ep. ${ep.episode_num}</button>`;
        });
        html += `</div>`;
    }
    b.innerHTML = html;
}
function playSeriesEp(u, p, vlc, label) {
    const box = document.getElementById("series-player-box");
    box.innerHTML = `<div class="flex justify-between items-center mb-1.5 text-xs"><span class="text-[#ff5e00] font-bold">${label}</span><a href="${vlc}" class="text-zinc-300 underline">Abrir en VLC</a></div><video controls autoplay playsinline class="w-full rounded-xl bg-black mb-3" src="${u}" onerror="this.onerror=null;this.src='${p}'"></video>`;
}
function closeMediaModal() { document.getElementById('modal-body').innerHTML = ''; document.getElementById('media-modal').classList.add('hidden'); }
function refreshCache() { switchHomeSub('vod'); alert('Catálogo actualizado'); }
