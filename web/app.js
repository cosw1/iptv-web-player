let session = { server: 'srv1', dns: '', username: '', password: '', info: {} };
let homeType = 'vod', homeItems = [], liveChannels = [], dramaItems = [], hls = null, heroIdx = 0;

const tabCache = {
    vodCategories: null,
    seriesCategories: null,
    vodItemsByCategory: new Map(),
    seriesItemsByCategory: new Map(),
    liveCategories: null,
    liveItemsByCategory: new Map(),
    liveInitialized: false,
    sportsInitialized: false,
    dramaInitialized: false,
};
const apiResponseCache = new Map();

const platformBrands = [
    { name: "Netflix", tokens: ["netflix"], style: "bg-[#e50914] text-white" },
    { name: "Prime Video", tokens: ["prime video", "amazon prime", "primevideo"], style: "bg-[#0f79af] text-white" },
    { name: "Disney+", tokens: ["disney", "disney+"], style: "bg-[#102f91] text-white" },
    { name: "HBO Max", tokens: ["hbo", "hbo max", "max"], style: "bg-gradient-to-r from-[#4b1e99] to-[#7326e7] text-white" },
    { name: "Paramount+", tokens: ["paramount", "paramount+"], style: "bg-[#1046b9] text-white" },
    { name: "ViX", tokens: ["vix", "vix+"], style: "bg-gradient-to-r from-[#ff6b00] to-[#ff0a45] text-white" },
    { name: "Crunchyroll", tokens: ["crunchyroll"], style: "bg-[#f47521] text-white" },
    { name: "Apple TV+", tokens: ["apple tv", "apple tv+"], style: "bg-[#f5f5f7] text-black" },
];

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
    const cacheKey = JSON.stringify([session.server, session.username, session.password, params]);
    if (apiResponseCache.has(cacheKey)) return apiResponseCache.get(cacheKey);
    const r = await fetch('api.php', { method: 'POST', body: fd });
    const data = await r.json();
    apiResponseCache.set(cacheKey, data);
    return data;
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

document.addEventListener("keydown", (event) => {
    if (event.key === "Escape" && !document.getElementById("media-modal").classList.contains("hidden")) {
        closeMediaModal();
    }
});

function switchTab(tab) {
    ['inicio','vivo','partidos','dramabox','ajustes'].forEach(t => {
        document.getElementById('tab-' + t).classList.toggle('hidden', t !== tab);
        const nav = document.getElementById('nav-' + t);
        nav.classList.toggle('tab-active', t === tab);
        nav.classList.toggle('text-zinc-500', t !== tab);
    });
    if (tab === 'vivo' && !tabCache.liveInitialized) initLive();
    if (tab === 'partidos' && !tabCache.sportsInitialized) initPartidos();
    if (tab === 'dramabox' && !tabCache.dramaInitialized) initDramabox();
}

let heroTimer = null;
async function switchHomeSub(type) {
    homeType = type;
    document.getElementById("sub-vod").className = type === "vod" ? "pb-1.5 border-b-2 border-[#ff5e00] text-white" : "pb-1.5 border-b-2 border-transparent text-zinc-400";
    document.getElementById("sub-series").className = type === "series" ? "pb-1.5 border-b-2 border-[#ff5e00] text-white" : "pb-1.5 border-b-2 border-transparent text-zinc-400";
    document.getElementById("home-grid-title").innerHTML = `<span class="text-[#ff5e00] mr-1">🔥</span> ${type === "vod" ? "HOY RECOMIENDA" : "SERIES DESTACADAS"}`;
    const catKey = type === "vod" ? "vodCategories" : "seriesCategories";
    let cats = tabCache[catKey];
    if (!cats) {
        cats = await callApi({ action: type === "vod" ? "get_vod_categories" : "get_series_categories" });
        tabCache[catKey] = Array.isArray(cats) ? cats : [];
    }
    const box = document.getElementById("home-cats"); box.innerHTML = "";
    if (!Array.isArray(cats)) cats = [];

    platformBrands.forEach((platform) => {
        const b = document.createElement("button");
        b.innerHTML = `<span class="block text-[12px] font-black tracking-tight leading-tight">${platform.name}</span>`;
        b.className = `w-28 h-20 px-3 rounded-2xl ${platform.style} border border-white/10 hover:scale-[1.03] active:scale-[0.98] flex items-center justify-center text-center shrink-0 transition shadow-lg`;
        b.setAttribute("type", "button");
        b.setAttribute("aria-label", `Filtrar ${platform.name}`);
        b.onclick = () => {
            document.querySelectorAll("#home-cats button").forEach(x => x.style.borderColor = "#27272a");
            b.style.borderColor = "#ffffff";
            loadPlatformItems(platform);
        };
        box.appendChild(b);
    });

    if (platformBrands.length) box.firstElementChild?.click();
}

function normalizePlatformText(value) {
    return String(value || "")
        .normalize("NFD").replace(/[\u0300-\u036f]/g, "")
        .replace(/[^a-z0-9+]+/gi, " ")
        .trim().toLowerCase();
}

async function loadPlatformItems(platform) {
    const cats = tabCache[homeType === "vod" ? "vodCategories" : "seriesCategories"] || [];
    const matchingCategories = cats.filter(c => {
        const name = normalizePlatformText(c.category_name);
        return platform.tokens.some(token => name.includes(normalizePlatformText(token)));
    });

    const itemCache = tabCache[homeType === "vod" ? "vodItemsByCategory" : "seriesItemsByCategory"];
    const categoriesToLoad = matchingCategories.length
        ? matchingCategories
        : cats;
    let items = [];

    for (const category of categoriesToLoad) {
        let categoryItems = itemCache.get(category.category_id);
        if (!categoryItems) {
            categoryItems = await callApi({
                action: homeType === "vod" ? "get_vod_streams" : "get_series",
                category_id: category.category_id,
            });
            categoryItems = Array.isArray(categoryItems) ? categoryItems : [];
            itemCache.set(category.category_id, categoryItems);
        }
        items.push(...categoryItems);
    }

    if (matchingCategories.length === 0) {
        const platformTokens = platform.tokens.map(normalizePlatformText);
        items = items.filter(item => {
            const text = normalizePlatformText(`${item.name || ""} ${item.category_name || ""}`);
            return platformTokens.some(token => text.includes(token));
        });
    }

    const unique = new Map();
    items.forEach(item => unique.set(homeType === "vod" ? item.stream_id : item.series_id, item));
    homeItems = [...unique.values()];
    document.getElementById("home-grid-title").innerHTML =
        `<span class="text-[#ff5e00] mr-1">🔥</span> ${platform.name}`;
    startHeroCarousel(homeItems.slice(0, 5));
    renderPosterGrid(homeItems.slice(0, 60), "home-grid", homeType);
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
    if (!tabCache.liveCategories) {
        tabCache.liveCategories = await callApi({ action: 'get_live_categories' });
    }
    const cats = tabCache.liveCategories;
    const ul = document.getElementById('live-cats'); ul.innerHTML = '';
    if (!Array.isArray(cats)) return;
    tabCache.liveInitialized = true;
    cats.forEach((c, idx) => {
        const li = document.createElement('li'); li.textContent = c.category_name;
        li.className = 'px-3 py-3 cursor-pointer hover:bg-zinc-800 truncate font-semibold text-zinc-300';
        li.onclick = () => { document.getElementById('active-cat-label').textContent = c.category_name; loadLiveChannels(c.category_id); };
        ul.appendChild(li); if (idx === 0) li.click();
    });
}
async function loadLiveChannels(catId) {
    let list = tabCache.liveItemsByCategory.get(catId);
    if (!list) {
        list = await callApi({ action: 'get_live_streams', category_id: catId });
        tabCache.liveItemsByCategory.set(catId, Array.isArray(list) ? list : []);
    }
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
const reminderStorageKey = "iptv_sports_reminders";
const reminderTimers = new Map();

function escapeHtml(value) {
    return String(value ?? "").replace(/[&<>"']/g, char => ({
        "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;"
    })[char]);
}

function decodeEpgText(value) {
    if (typeof value !== "string") return "";
    if (!/^(?:[A-Za-z0-9+/]{4})*(?:[A-Za-z0-9+/]{2}==|[A-Za-z0-9+/]{3}=)?$/.test(value) || value.length < 8) return value;
    try {
        const bytes = Uint8Array.from(atob(value), char => char.charCodeAt(0));
        const decoded = new TextDecoder("utf-8", { fatal: true }).decode(bytes).trim();
        return decoded && !/[\u0000-\u0008\u000B\u000C\u000E-\u001F]/.test(decoded) ? decoded : value;
    } catch {
        return value;
    }
}

function epgTimestamp(value, fallback) {
    if (value == null || value === "") return fallback;
    const numeric = Number(value);
    if (Number.isFinite(numeric) && numeric > 0) return numeric < 1e12 ? numeric * 1000 : numeric;
    const parsed = Date.parse(typeof value === "string" ? value.replace(" ", "T") : value);
    return Number.isFinite(parsed) ? parsed : fallback;
}

function sportEventId(streamId, start, title) {
    return `${streamId}:${start}:${title}`;
}

function parseSportEvents(channel, listings) {
    if (!Array.isArray(listings)) return [];
    return listings.map(program => {
        const title = decodeEpgText(program.title || program.name).trim();
        const start = epgTimestamp(program.start_timestamp ?? program.start, NaN);
        if (!title || !Number.isFinite(start)) return null;
        const end = epgTimestamp(program.stop_timestamp ?? program.end, NaN);
        return {
            id: sportEventId(channel.stream_id, start, title),
            ch: channel,
            title,
            league: channel._cat || "Deportes",
            start,
            end,
            logo: channel.stream_icon || ""
        };
    }).filter(Boolean);
}

async function fetchChannelEpg(channel) {
    let response;
    try {
        response = await callApi({ action: "get_simple_data_table", stream_id: channel.stream_id });
    } catch {
        response = null;
    }
    const primaryListings = response?.epg_listings || response?.epg_listings_data;
    if (Array.isArray(primaryListings) && primaryListings.length) return primaryListings;

    const fallback = await callApi({ action: "get_short_epg", stream_id: channel.stream_id, limit: "20" });
    if (fallback?.error) throw new Error(fallback.error);
    return fallback?.epg_listings || [];
}

async function mapWithConcurrency(items, concurrency, callback) {
    const results = new Array(items.length);
    let next = 0;
    await Promise.all(Array.from({ length: Math.min(concurrency, items.length) }, async () => {
        while (next < items.length) {
            const index = next++;
            results[index] = await callback(items[index]);
        }
    }));
    return results;
}

async function initPartidos() {
    const box = document.getElementById("sports-channels");
    box.innerHTML = "<p class=\"text-center text-zinc-500 text-xs py-8\">Cargando horarios deportivos del servidor...</p>";
    try {
        const cats = await callApi({ action: "get_live_categories" });
        if (!Array.isArray(cats)) throw new Error(cats?.error || "No se pudieron cargar las categorías deportivas");
        const sportCats = cats.filter(c => /evento|deport|sport|futbol|football|soccer|espn|fox|liga|nba|nfl|uefa|bein/i.test(c.category_name || ""));
        const channelGroups = await Promise.all(sportCats.map(async category => {
            const list = await callApi({ action: "get_live_streams", category_id: category.category_id });
            if (!Array.isArray(list)) throw new Error(list?.error || `No se pudieron cargar los canales de ${category.category_name}`);
            return list.map(channel => ({ ...channel, _cat: category.category_name }));
        }));
        const channels = channelGroups.flat();
        if (!channels.length) {
            sportsMatches = [];
            tabCache.sportsInitialized = true;
            renderSportsView();
            return;
        }

        let failedLookups = 0;
        const schedules = await mapWithConcurrency(channels, 6, async channel => {
            try {
                const listings = await fetchChannelEpg(channel);
                return parseSportEvents(channel, listings);
            } catch {
                failedLookups++;
                return [];
            }
        });
        sportsMatches = schedules.flat().sort((a, b) => a.start - b.start);
        if (!sportsMatches.length && failedLookups === channels.length) {
            throw new Error("El servidor no pudo proporcionar la guía de programación deportiva");
        }
        scheduleReminderNotifications();
        buildDaysBar();
        tabCache.sportsInitialized = true;
        renderSportsView();
    } catch (error) {
        box.innerHTML = `<div class="text-center text-zinc-400 text-xs py-8"><p>${escapeHtml(error.message || "No se pudo cargar la programación")}</p><button onclick="initPartidos()" class="mt-3 rounded-lg bg-[#ff5e00] px-4 py-2 font-bold text-white">Reintentar</button></div>`;
    }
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
        const d = new Date();
        d.setHours(0, 0, 0, 0);
        d.setDate(d.getDate() + i);
        const label = i === 0 ? "Hoy" : (i === 1 ? "Mañana" : daysNames[d.getDay()]);
        const dateStr = String(d.getDate()).padStart(2, "0") + "/" + String(d.getMonth() + 1).padStart(2, "0");
        const btn = document.createElement("button");
        btn.className = `px-3.5 py-2 rounded-xl border text-center shrink-0 transition ${i === selectedDayOffset ? "bg-[#ff5e00] border-[#ff5e00] text-white shadow-lg shadow-orange-950/40" : "bg-[#141414] border-zinc-800 text-zinc-400"}`;
        btn.innerHTML = `<span class="block text-xs font-extrabold">${label}</span><span class="block text-[10px] opacity-80">${dateStr}</span>`;
        btn.onclick = () => { selectedDayOffset = i; buildDaysBar(); renderSportsView(); };
        bar.appendChild(btn);
    }
}

function readSportReminders() {
    return JSON.parse(localStorage.getItem(reminderStorageKey) || "[]");
}

function scheduleReminderNotifications() {
    if (!("Notification" in window) || Notification.permission !== "granted") return;
    const reminders = new Set(readSportReminders());
    sportsMatches.forEach(event => {
        if (!reminders.has(event.id) || event.start <= Date.now() || reminderTimers.has(event.id)) return;
        const delay = event.start - Date.now();
        if (delay > 2147483647) return;
        const timer = setTimeout(() => {
            if (Notification.permission === "granted") {
                new Notification(event.title, { body: `El evento comienza ahora en ${event.ch.name}` });
            }
            reminderTimers.delete(event.id);
        }, delay);
        reminderTimers.set(event.id, timer);
    });
}

async function toggleSportReminder(index, button) {
    const event = sportsMatches[index];
    if (!event) return;
    const eventId = event.id;
    const reminders = new Set(readSportReminders());
    if (reminders.has(eventId)) {
        reminders.delete(eventId);
        const timer = reminderTimers.get(eventId);
        if (timer) clearTimeout(timer);
        reminderTimers.delete(eventId);
    } else {
        reminders.add(eventId);
        if ("Notification" in window && Notification.permission === "default") {
            await Notification.requestPermission();
        }
    }
    localStorage.setItem(reminderStorageKey, JSON.stringify([...reminders]));
    button.classList.toggle("text-[#ff5e00]", reminders.has(eventId));
    button.classList.toggle("text-zinc-500", !reminders.has(eventId));
    button.setAttribute("aria-pressed", String(reminders.has(eventId)));
    button.title = reminders.has(eventId) ? "Desactivar recordatorio" : "Activar recordatorio";
    scheduleReminderNotifications();
}

function eventDateKey(timestamp) {
    const date = new Date(timestamp);
    return `${date.getFullYear()}-${date.getMonth()}-${date.getDate()}`;
}

function selectedSportsDateKey() {
    const date = new Date();
    date.setHours(0, 0, 0, 0);
    date.setDate(date.getDate() + selectedDayOffset);
    return eventDateKey(date.getTime());
}

function matchRowHtml(event, reminders) {
    const reminded = reminders.has(event.id);
    const now = Date.now();
    const isLive = Number.isFinite(event.end) && event.start <= now && event.end > now;
    const isFinished = Number.isFinite(event.end) && event.end <= now;
    const badge = isLive
        ? `<span class="bg-emerald-950 text-emerald-400 border border-emerald-800/60 text-[9px] font-black px-1.5 py-0.5 rounded uppercase">EN VIVO</span>`
        : isFinished
            ? `<span class="text-zinc-500 text-[10px] font-bold">Finalizado</span>`
            : `<span class="text-[#ff5e00] text-[10px] font-bold">Programado</span>`;
    const time = new Intl.DateTimeFormat("es-ES", { hour: "2-digit", minute: "2-digit" }).format(event.start);
    const matchup = event.title.split(/\s+(?:vs\.?|v\.?|contra|[-–—])\s+/i);
    const logo = event.logo
        ? `<img src="${escapeHtml(event.logo)}" alt="" onerror="this.style.display='none'" class="w-7 h-7 object-contain rounded shrink-0">`
        : "";
    const eventIndex = sportsMatches.indexOf(event);
    const center = matchup.length > 1
        ? `<div class="flex items-center justify-center gap-1.5 text-xs font-bold text-white min-w-0">${logo}<span class="truncate">${escapeHtml(matchup[0])}</span><span class="text-zinc-500 text-[10px] shrink-0">vs</span><span class="truncate">${escapeHtml(matchup.slice(1).join(" vs "))}</span></div>`
        : `<div class="flex items-center justify-center gap-2 text-xs font-extrabold text-white min-w-0">${logo}<span class="truncate">${escapeHtml(event.title)}</span></div>`;
    return `
      <div class="py-3 px-1 flex items-center justify-between gap-2 hover:bg-zinc-900/60 transition">
        <div class="w-16 text-center shrink-0">
          ${badge}
          <span class="block text-xs font-bold text-zinc-300 mt-1">${time}</span>
        </div>
        <div class="flex-1 text-center min-w-0">
          ${center}
          <span class="block text-[10px] text-zinc-500 mt-0.5 truncate">${escapeHtml(event.league)} · ${escapeHtml(event.ch.name)}</span>
        </div>
        <button type="button" onclick="toggleSportReminder(${eventIndex},this)" aria-label="Recordatorio de ${escapeHtml(event.title)}" aria-pressed="${reminded}" title="${reminded ? "Desactivar" : "Activar"} recordatorio" class="w-8 h-8 text-center ${reminded ? "text-[#ff5e00]" : "text-zinc-500"} hover:text-[#ff5e00] shrink-0"><i class="fa-regular fa-bell"></i></button>
        <button type="button" onclick="openSportMatch(${Number(event.ch.stream_id)})" aria-label="Reproducir ${escapeHtml(event.title)}" class="w-8 h-8 rounded-full bg-[#ff5e00] text-white flex items-center justify-center shrink-0 shadow shadow-orange-950/50">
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
    if (!sportsMatches.length) { box.innerHTML = "<p class=\"text-center text-zinc-500 text-xs py-8\">El servidor no publica horarios deportivos para los canales disponibles.</p>"; return; }
    const reminders = new Set(readSportReminders());
    if (sportsSub === "ligas") {
        const groups = {};
        sportsMatches.forEach(m => { (groups[m.league] = groups[m.league] || []).push(m); });
        box.innerHTML = Object.entries(groups).map(([lg, items], idx) => {
            return `
            <div class="py-2 border-none">
              <div role="button" tabindex="0" onclick="document.getElementById('lg-body-${idx}').classList.toggle('hidden')" onkeydown="if(event.key==='Enter'||event.key===' '){event.preventDefault();this.click()}" class="bg-[#18110c] border border-[#ff5e00]/60 rounded-2xl px-3.5 py-3 flex items-center justify-between cursor-pointer">
                <div class="flex items-center gap-2.5 min-w-0">
                  <span class="w-7 h-7 rounded-full bg-white text-black flex items-center justify-center text-xs shrink-0">⚽</span>
                  <span class="font-extrabold text-xs text-white truncate">${escapeHtml(lg)}</span>
                </div>
                <div class="flex items-center gap-2 shrink-0">
                  <span class="text-zinc-400 text-[9px] font-bold">${items.length} EVENTOS</span>
                  <span class="text-[#ff5e00] text-xs">▼</span>
                </div>
              </div>
              <div id="lg-body-${idx}" class="divide-y divide-zinc-900 mt-1">${items.sort((a, b) => a.start - b.start).map(event => matchRowHtml(event, reminders)).join("")}</div>
            </div>`;
        }).join("");
    } else if (sportsSub === "dias") {
        const dayKey = selectedSportsDateKey();
        const events = sportsMatches.filter(event => eventDateKey(event.start) === dayKey);
        box.innerHTML = events.length
            ? events.sort((a, b) => a.start - b.start).map(event => matchRowHtml(event, reminders)).join("")
            : "<p class=\"text-center text-zinc-500 text-xs py-8\">No hay eventos programados para este día.</p>";
    } else {
        box.innerHTML = [...sportsMatches].sort((a, b) => a.start - b.start).map(event => matchRowHtml(event, reminders)).join("");
    }
}
async function initDramabox() {
    const cats = await callApi({ action: 'get_series_categories' });
    if (!Array.isArray(cats)) return;
    const dramaCats = cats.filter(c => normalizePlatformText(c.category_name).match(/drama|novela|short/));
    const sourceCats = dramaCats.length ? dramaCats : cats.slice(0, 1);
    const combined = new Map();
    for (const cat of sourceCats) {
        const items = await callApi({ action: 'get_series', category_id: cat.category_id });
        if (Array.isArray(items)) items.forEach(item => combined.set(item.series_id, item));
    }
    dramaItems = [...combined.values()];
    tabCache.dramaInitialized = true;
    renderPosterGrid(dramaItems.slice(0, 60), 'drama-grid', 'series');
}
document.getElementById('drama-search').oninput = (e) => renderPosterGrid(dramaItems.filter(i => (i.name || '').toLowerCase().includes(e.target.value.toLowerCase())).slice(0, 60), 'drama-grid', 'series');
async function openSeries(s) {
    document.getElementById("modal-title").textContent = s.name;
    const b = document.getElementById("modal-body"); b.innerHTML = "Cargando episodios...";
    document.getElementById("media-modal").classList.remove("hidden");
    const data = await callApi({ action: "get_series_info", series_id: s.series_id });
    const seasons = [];
    const bySeason = {};
    for (const sea in (data.episodes || {})) {
        seasons.push(sea);
        bySeason[sea] = data.episodes[sea].map(ep => {
            const ext = ep.container_extension || "mp4";
            const u = `${session.dns}/series/${session.username}/${session.password}/${ep.id}.${ext}`;
            const p = `stream.php?s=${session.server}&t=series&u=${encodeURIComponent(session.username)}&p=${encodeURIComponent(session.password)}&id=${ep.id}&ext=${ext}`;
            const vlc = `intent://${u.replace(/^https?:\/\//, "")}#Intent;scheme=http;package=org.videolan.vlc;end`;
            return { num: String(ep.episode_num || ""), title: ep.title || `Episodio ${ep.episode_num}`, u, p, vlc };
        });
    }
    window.seriesEpisodeState = { seasons, bySeason, season: seasons[0] || "", active: null };
    let html = `<div id="series-player-box" class="mb-3"></div><div id="series-season-pills" class="flex gap-2 overflow-x-auto no-scrollbar mb-3"></div><div id="series-episode-list" class="space-y-2"></div>`;
    b.innerHTML = html;
    renderSeriesSeason(window.seriesEpisodeState.season);
}
function renderSeriesSeason(season) {
    const state = window.seriesEpisodeState;
    state.season = season;
    const pills = document.getElementById("series-season-pills");
    pills.innerHTML = state.seasons.map(sea => `<button onclick="renderSeriesSeason('${sea}')" class="shrink-0 px-4 py-1.5 rounded-full text-xs font-black ${sea === season ? 'bg-[#ff5e00] text-white' : 'bg-zinc-800 text-zinc-300'}">T${sea}</button>`).join("");
    const list = document.getElementById("series-episode-list");
    list.innerHTML = (state.bySeason[season] || []).map((ep, idx) => {
        const active = state.active === ep.u;
        return `<div class="flex items-center gap-2 rounded-xl border ${active ? 'border-[#ff5e00] bg-[#ff5e00]/15' : 'border-zinc-800 bg-[#121212]'} p-2">
            <button onclick="playSeriesEp('${ep.u}','${ep.p}','${ep.vlc}','Ep. ${ep.num}','${season}',${idx})" class="min-w-0 flex-1 flex items-center gap-2 text-left">
                ${active ? '<i class="fa-solid fa-volume-high text-[#ff5e00] shrink-0"></i>' : '<i class="fa-solid fa-circle-play text-zinc-500 shrink-0"></i>'}
                <span class="min-w-0"><b class="block text-xs ${active ? 'text-[#ff5e00]' : 'text-white'}">Ep. ${ep.num}</b><span class="block truncate text-[11px] text-zinc-400">${ep.title}</span></span>
            </button>
            <a href="${ep.u}" download class="w-9 h-9 shrink-0 rounded-full border border-zinc-700 text-zinc-300 flex items-center justify-center hover:text-[#ff5e00]" aria-label="Descargar episodio"><i class="fa-solid fa-download text-xs"></i></a>
        </div>`;
    }).join("");
}
function playSeriesEp(u, p, vlc, label, season, index) {
    const state = window.seriesEpisodeState;
    state.active = u;
    renderSeriesSeason(season);
    const box = document.getElementById("series-player-box");
    box.innerHTML = `<div class="relative w-full aspect-video rounded-xl overflow-hidden bg-black">
        <video id="series-video" controls autoplay playsinline class="w-full h-full object-contain" src="${u}" onerror="this.onerror=null;this.src='${p}'"></video>
        <div class="absolute bottom-0 inset-x-0 bg-gradient-to-t from-black/90 to-transparent px-3 pb-2 pt-8 pointer-events-none">
          <input id="series-progress" type="range" min="0" max="100" value="0" class="w-full accent-[#ff5e00] pointer-events-auto">
          <div class="flex items-center justify-between mt-1 text-[11px] font-bold pointer-events-auto">
            <span id="series-time" class="text-white">00:00 / 00:00</span>
            <div class="flex items-center gap-2">
              <button id="series-next" class="text-white bg-[#ff5e00] rounded-full px-3 py-1">Siguiente episodio &gt;|</button>
              <button onclick="toggleSeriesFullscreen()" class="w-8 h-8 rounded-full bg-black/70 text-white flex items-center justify-center"><i class="fa-solid fa-expand"></i></button>
            </div>
          </div>
        </div>
      </div>`;
    const video = document.getElementById("series-video");
    const progress = document.getElementById("series-progress");
    const time = document.getElementById("series-time");
    const formatTime = s => `${Math.floor(s / 60).toString().padStart(2,"0")}:${Math.floor(s % 60).toString().padStart(2,"0")}`;
    video.addEventListener("timeupdate", () => {
        const d = Number.isFinite(video.duration) ? video.duration : 0;
        progress.value = d ? (video.currentTime / d * 100) : 0;
        time.textContent = `${formatTime(video.currentTime)} / ${formatTime(d)}`;
    });
    progress.oninput = () => { if (Number.isFinite(video.duration)) video.currentTime = video.duration * progress.value / 100; };
    document.getElementById("series-next").onclick = () => playNextSeriesEpisode(season, index);
}
function playNextSeriesEpisode(season, index) {
    const eps = window.seriesEpisodeState.bySeason[season] || [];
    const next = eps[index + 1];
    if (next) playSeriesEp(next.u, next.p, next.vlc, `Ep. ${next.num}`, season, index + 1);
    else {
        const seasonIndex = window.seriesEpisodeState.seasons.indexOf(season);
        const nextSeason = window.seriesEpisodeState.seasons[seasonIndex + 1];
        const first = nextSeason ? window.seriesEpisodeState.bySeason[nextSeason]?.[0] : null;
        if (first) playSeriesEp(first.u, first.p, first.vlc, `Ep. ${first.num}`, nextSeason, 0);
    }
}
function toggleSeriesFullscreen() {
    const box = document.getElementById("series-player-box").firstElementChild;
    if (!document.fullscreenElement) {
        (box.requestFullscreen || box.webkitRequestFullscreen)?.call(box);
        document.getElementById("app-screen").classList.add("hidden");
        document.querySelector("nav.fixed.bottom-0")?.classList.add("hidden");
    } else {
        document.exitFullscreen();
        document.getElementById("app-screen").classList.remove("hidden");
        document.querySelector("nav.fixed.bottom-0")?.classList.remove("hidden");
    }
}
function closeMediaModal() {
    if (document.fullscreenElement) document.exitFullscreen();
    document.getElementById('modal-body').innerHTML = '';
    document.getElementById('media-modal').classList.add('hidden');
    document.getElementById("app-screen").classList.remove("hidden");
    document.querySelector("nav.fixed.bottom-0")?.classList.remove("hidden");
}
document.addEventListener("fullscreenchange", () => {
    if (!document.fullscreenElement) {
        document.getElementById("app-screen").classList.remove("hidden");
        document.querySelector("nav.fixed.bottom-0")?.classList.remove("hidden");
    }
});
function refreshCache() { switchHomeSub('vod'); alert('Catálogo actualizado'); }
