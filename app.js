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

async function switchHomeSub(type) {
    homeType = type;
    document.getElementById('sub-vod').className = type === 'vod' ? 'pb-1.5 border-b-2 border-[#ff5e00] text-white' : 'pb-1.5 border-b-2 border-transparent text-zinc-400';
    document.getElementById('sub-series').className = type === 'series' ? 'pb-1.5 border-b-2 border-[#ff5e00] text-white' : 'pb-1.5 border-b-2 border-transparent text-zinc-400';
    document.getElementById('home-grid-title').innerHTML = `<i class="fa-solid fa-fire text-[#ff5e00] mr-1"></i> ${type === 'vod' ? 'HOY RECOMIENDA' : 'ÚLTIMAS SERIES'}`;
    const cats = await callApi({ action: type === 'vod' ? 'get_vod_categories' : 'get_series_categories' });
    const box = document.getElementById('home-cats'); box.innerHTML = '';
    if (!Array.isArray(cats)) return;
    cats.forEach((c, idx) => {
        const b = document.createElement('button');
        b.textContent = c.category_name;
        b.className = 'px-3.5 py-2 rounded-xl bg-[#181818] border border-zinc-800 hover:border-[#ff5e00] text-xs font-bold whitespace-nowrap transition';
        b.onclick = () => {
            document.querySelectorAll('#home-cats button').forEach(x => x.classList.remove('bg-[#ff5e00]', 'text-white'));
            b.classList.add('bg-[#ff5e00]', 'text-white');
            loadHomeItems(c.category_id);
        };
        box.appendChild(b);
        if (idx === 0) b.click();
    });
}
async function initLive() {
    const cats = await callApi({ action: "get_live_categories" });
    const ul = document.getElementById("live-cats"); ul.innerHTML = "";
    if (!Array.isArray(cats)) return;
    cats.forEach((c, idx) => {
        const li = document.createElement("li");
        li.textContent = c.category_name;
        li.style.cssText = "padding:14px 12px;cursor:pointer;font-weight:700;text-transform:uppercase;color:#a1a1aa;border-left:4px solid transparent;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;";
        li.onclick = () => {
            document.querySelectorAll("#live-cats li").forEach(x => {
                x.style.borderLeft = "4px solid transparent";
                x.style.backgroundColor = "transparent";
                x.style.color = "#a1a1aa";
            });
            li.style.borderLeft = "4px solid #ff5e00";
            li.style.backgroundColor = "#1f140d";
            li.style.color = "#ff5e00";
            document.getElementById("active-cat-label").textContent = c.category_name;
            document.getElementById("live-search").value = "";
            loadLiveChannels(c.category_id, true);
        };
        ul.appendChild(li);
        if (idx === 0) li.click();
    });
}
async function loadLiveChannels(catId, autoPlay = false) {
    const ul = document.getElementById("live-channels");
    ul.innerHTML = "<li class=\"p-4 text-zinc-500 text-xs\">Cargando...</li>";
    const list = await callApi({ action: "get_live_streams", category_id: catId });
    liveChannels = Array.isArray(list) ? list : [];
    renderLiveChannels(liveChannels);
    if (autoPlay && liveChannels[0]) playLive(liveChannels[0]);
}
function renderLiveChannels(list) {
    const ul = document.getElementById("live-channels"); ul.innerHTML = "";
    list.forEach((ch, idx) => {
        const li = document.createElement("li");
        li.className = "flex items-center gap-2.5 px-2.5 py-2.5 cursor-pointer hover:bg-zinc-800/80 transition";
        li.innerHTML = `<span class="text-zinc-500 font-bold text-[11px] w-5 text-right shrink-0">${idx + 1}</span>
            <div class="w-8 h-8 rounded-lg bg-white p-0.5 flex items-center justify-center shrink-0 overflow-hidden">
                <img src="${ch.stream_icon || ""}" onerror="this.style.display='none'" class="w-full h-full object-contain">
            </div>
            <span class="font-bold text-white text-xs truncate">${ch.name}</span>`;
        li.onclick = () => {
            document.querySelectorAll("#live-channels li").forEach(x => x.classList.remove("bg-[#ff5e00]/20"));
            li.classList.add("bg-[#ff5e00]/20");
            playLive(ch);
        };
        ul.appendChild(li);
    });
}

document.getElementById("live-search").oninput = (e) => {
    const q = e.target.value.toLowerCase();
    renderLiveChannels(liveChannels.filter(c => (c.name || "").toLowerCase().includes(q)));
};

function playLive(ch) {
    const v = document.getElementById("video-player");
    const url = `${session.dns}/live/${session.username}/${session.password}/${ch.stream_id}.m3u8`;
    document.getElementById("live-badge").textContent = "● " + ch.name;
    if (hls) { hls.destroy(); hls = null; }
    if (Hls.isSupported()) {
        hls = new Hls({ enableWorker: true, lowLatencyMode: true, maxBufferLength: 15, maxMaxBufferLength: 30 });
        hls.loadSource(url);
        hls.attachMedia(v);
        hls.on(Hls.Events.MANIFEST_PARSED, () => v.play().catch(()=>{}));
    } else {
        v.src = url;
        v.muted=true;v.play().then(()=>{v.muted=false;}).catch(()=>{});
    }
}
async function initPartidos() {
    const cats = await callApi({ action: 'get_live_categories' });
    const box = document.getElementById('sports-channels');
    if (!Array.isArray(cats)) return;
    const sportCat = cats.find(c => /deport|sport|futbol|espn|fox/i.test(c.category_name)) || cats[0];
    if (!sportCat) return;
    const chs = await callApi({ action: 'get_live_streams', category_id: sportCat.category_id });
    box.innerHTML = '';
    (chs || []).slice(0, 30).forEach(ch => {
        const row = document.createElement('div');
        row.className = 'bg-[#161616] border border-zinc-800 rounded-xl p-3 flex items-center justify-between cursor-pointer hover:border-[#ff5e00]';
        row.innerHTML = `<div class="flex items-center gap-3"><span class="bg-emerald-600/20 text-emerald-400 text-[10px] font-bold px-2 py-0.5 rounded">EN VIVO</span><span class="text-xs font-bold">${ch.name}</span></div><span class="w-7 h-7 rounded-full bg-[#ff5e00] flex items-center justify-center"><i class="fa-solid fa-play text-xs"></i></span>`;
        row.onclick = () => { switchTab('vivo'); playLive(ch); };
        box.appendChild(row);
    });
}
async function initDramabox() {
    const cats = await callApi({ action: 'get_series_categories' });
    if (!Array.isArray(cats) || !cats[0]) return;
    const target = cats.find(c => /drama|novela|dorama|asia|corto/i.test(c.category_name)) || cats[0];
    const items = await callApi({ action: 'get_series', category_id: target.category_id });
    dramaItems = Array.isArray(items) ? items : [];
    renderPosterGrid(dramaItems.slice(0, 60), 'drama-grid', 'series');
}

document.getElementById('drama-search').oninput = (e) => {
    const q = e.target.value.toLowerCase();
    renderPosterGrid(dramaItems.filter(i => (i.name || '').toLowerCase().includes(q)).slice(0, 60), 'drama-grid', 'series');
};

async function openSeries(s) {
    document.getElementById('modal-title').textContent = s.name;
    const b = document.getElementById('modal-body'); b.innerHTML = 'Cargando episodios...';
    document.getElementById('media-modal').classList.remove('hidden');
    const data = await callApi({ action: 'get_series_info', series_id: s.series_id });
    let html = `<div id="series-player-box"></div>`;
    for (const sea in (data.episodes || {})) {
        html += `<h4 class="font-bold text-[#ff5e00] my-2 text-xs">Temporada ${sea}</h4><div class="grid grid-cols-3 sm:grid-cols-5 gap-2">`;
        data.episodes[sea].forEach(ep => {
            const u = `${session.dns}/series/${session.username}/${session.password}/${ep.id}.${ep.container_extension || 'mp4'}`;
            html += `<button onclick="document.getElementById('series-player-box').innerHTML='<video controls autoplay class=\\'w-full rounded-xl bg-black mb-3\\' src=\\'${u}\\'></video>'" class="bg-zinc-800 hover:bg-[#ff5e00] p-2 rounded-lg text-xs font-bold">Ep. ${ep.episode_num}</button>`;
        });
        html += `</div>`;
    }
    b.innerHTML = html;
}

function closeMediaModal() {
    document.getElementById('modal-body').innerHTML = '';
    document.getElementById('media-modal').classList.add('hidden');
}

function refreshCache() {
    switchHomeSub('vod');
    alert('Catálogo actualizado correctamente');
}
async function loadHomeItems(catId) {
    const items = await callApi({ action: homeType === 'vod' ? 'get_vod_streams' : 'get_series', category_id: catId });
    homeItems = Array.isArray(items) ? items : [];
    if (homeItems[0]) {
        document.getElementById('hero-title').textContent = homeItems[0].name;
        document.getElementById('hero-img').src = homeItems[0].stream_icon || homeItems[0].cover || '';
        document.getElementById('hero-play-btn').onclick = () => homeType === 'vod' ? openMovieDetail(homeItems[0]) : openSeries(homeItems[0]);
    }
    renderPosterGrid(homeItems.slice(0, 60), 'home-grid', homeType);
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
    const url = `${session.dns}/movie/${session.username}/${session.password}/${m.stream_id}.${m.container_extension || 'mp4'}`;
    document.getElementById('modal-title').textContent = m.name;
    const body = document.getElementById('modal-body');
    body.innerHTML = '<p class="text-center py-6 text-zinc-400 text-xs">Cargando ficha...</p>';
    document.getElementById('media-modal').classList.remove('hidden');
    let info = {};
    try { const res = await callApi({ action: 'get_vod_info', vod_id: m.stream_id }); info = res.info || {}; } catch (e) {}
    const bg = (info.backdrop_path && info.backdrop_path[0]) ? info.backdrop_path[0] : (m.stream_icon || '');
    body.innerHTML = `<div id="movie-stage" class="relative w-full aspect-video bg-black rounded-xl overflow-hidden mb-3 flex items-center justify-center"><img src="${bg}" class="absolute inset-0 w-full h-full object-cover opacity-55"><button onclick="startMoviePlayer('${url}')" class="relative z-10 w-14 h-14 rounded-full bg-white text-black flex items-center justify-center shadow-xl"><i class="fa-solid fa-play text-xl"></i></button></div><h2 class="text-lg font-extrabold">${m.name}</h2><p class="text-xs text-zinc-400 mb-3">${info.genre || 'Película'} • <span class="text-[#ff5e00]">★ ${info.rating || '7.5'}</span></p><div class="grid grid-cols-2 gap-2 mb-3"><button onclick="startMoviePlayer('${url}')" class="bg-[#ff5e00] text-white font-bold py-2.5 rounded-xl text-xs">Reproducir</button><a href="vlc://${url}" class="bg-zinc-800 border border-zinc-700 text-white font-bold py-2.5 rounded-xl text-xs text-center">Abrir en VLC</a></div><p class="text-xs text-zinc-300 mb-2">${info.plot || ''}</p><p class="text-[11px] text-zinc-400"><b>Director:</b> ${info.director || 'N/A'}</p><p class="text-[11px] text-zinc-400"><b>Reparto:</b> ${info.cast || 'N/A'}</p>`;
}
function startMoviePlayer(url) { document.getElementById('movie-stage').innerHTML = `<video controls autoplay playsinline class="w-full h-full bg-black" src="${url}"></video>`; }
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
    const v = document.getElementById('video-player'), url = `${session.dns}/live/${session.username}/${session.password}/${ch.stream_id}.m3u8`;
    document.getElementById('live-badge').textContent = 'EN VIVO: ' + ch.name;
    if (hls) hls.destroy();
    if (Hls.isSupported()) { hls = new Hls(); hls.loadSource(url); hls.attachMedia(v); hls.on(Hls.Events.MANIFEST_PARSED, () => v.play()); }
    else { v.src = url; v.play(); }
}
async function initPartidos() {
    const cats = await callApi({ action: 'get_live_categories' }), box = document.getElementById('sports-channels');
    if (!Array.isArray(cats)) return;
    const sc = cats.find(c => /deport|sport|futbol|espn/i.test(c.category_name)) || cats[0];
    const chs = await callApi({ action: 'get_live_streams', category_id: sc.category_id }); box.innerHTML = '';
    (chs || []).slice(0, 30).forEach(ch => {
        const row = document.createElement('div'); row.className = 'bg-[#161616] border border-zinc-800 rounded-xl p-3 flex justify-between items-center cursor-pointer';
        row.innerHTML = `<span class="text-xs font-bold">${ch.name}</span><span class="bg-[#ff5e00] px-2.5 py-1 rounded-lg text-[10px] font-bold">VER</span>`;
        row.onclick = () => { switchTab('vivo'); playLive(ch); }; box.appendChild(row);
    });
}
async function initDramabox() {
    const cats = await callApi({ action: 'get_series_categories' });
    if (!Array.isArray(cats) || !cats[0]) return;
    const items = await callApi({ action: 'get_series', category_id: cats[0].category_id });
    dramaItems = Array.isArray(items) ? items : []; renderPosterGrid(dramaItems.slice(0, 60), 'drama-grid', 'series');
}
document.getElementById('drama-search').oninput = (e) => renderPosterGrid(dramaItems.filter(i => (i.name || '').toLowerCase().includes(e.target.value.toLowerCase())).slice(0, 60), 'drama-grid', 'series');
async function openSeries(s) {
    document.getElementById('modal-title').textContent = s.name;
    const b = document.getElementById('modal-body'); b.innerHTML = 'Cargando episodios...';
    document.getElementById('media-modal').classList.remove('hidden');
    const data = await callApi({ action: 'get_series_info', series_id: s.series_id });
    let html = `<div id="series-player-box"></div>`;
    for (const sea in (data.episodes || {})) {
        html += `<h4 class="font-bold text-[#ff5e00] my-2 text-xs">Temporada ${sea}</h4><div class="grid grid-cols-3 gap-2">`;
        data.episodes[sea].forEach(ep => {
            const u = `${session.dns}/series/${session.username}/${session.password}/${ep.id}.${ep.container_extension || 'mp4'}`;
            html += `<button onclick="document.getElementById('series-player-box').innerHTML='<video controls autoplay class=\\'w-full rounded-xl bg-black mb-3\\' src=\\'${u}\\'></video>'" class="bg-zinc-800 hover:bg-[#ff5e00] p-2 rounded-lg text-xs font-bold">Ep. ${ep.episode_num}</button>`;
        });
        html += `</div>`;
    }
    b.innerHTML = html;
}
function closeMediaModal() { document.getElementById('modal-body').innerHTML = ''; document.getElementById('media-modal').classList.add('hidden'); }
function refreshCache() { switchHomeSub('vod'); alert('Catálogo actualizado'); }
