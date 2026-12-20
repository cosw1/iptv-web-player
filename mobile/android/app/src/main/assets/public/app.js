let DNS = "http://mtv.bo:80";
let session = { username: "", password: "", info: {} };
let homeType = "vod", homeItems = [], liveChannels = [], hls = null;

window.onload = () => {
    const s = JSON.parse(localStorage.getItem("mastv_mob") || "null");
    if (s) { document.getElementById("username").value = s.u; document.getElementById("password").value = s.p; }
};

async function xtream(params = "") {
    const url = `${DNS}/player_api.php?username=${encodeURIComponent(session.username)}&password=${encodeURIComponent(session.password)}${params}`;
    const r = await fetch(url);
    return await r.json();
}

document.getElementById("login-form").onsubmit = async (e) => {
    e.preventDefault();
    const err = document.getElementById("login-error"), btn = document.getElementById("btn-login");
    err.classList.add("hidden"); btn.textContent = "Conectando...";
    DNS = document.getElementById("server").value;
    session.username = document.getElementById("username").value.trim();
    session.password = document.getElementById("password").value.trim();
    try {
        const data = await xtream();
        if (data.user_info && data.user_info.auth == 1) {
            session.info = data.user_info;
            if (document.getElementById("remember-me").checked) localStorage.setItem("mastv_mob", JSON.stringify({ u: session.username, p: session.password }));
            document.getElementById("set-username").textContent = session.username;
            document.getElementById("set-cons").textContent = `${data.user_info.active_cons}/${data.user_info.max_connections}`;
            if (data.user_info.exp_date) {
                const ms = data.user_info.exp_date * 1000;
                document.getElementById("set-exp").textContent = new Date(ms).toLocaleDateString();
                document.getElementById("set-days").textContent = Math.max(0, Math.ceil((ms - Date.now()) / 86400000));
            }
            document.getElementById("login-screen").classList.add("hidden");
            document.getElementById("app-screen").classList.remove("hidden");
            switchHomeSub("vod");
        } else throw new Error("Usuario o contraseña incorrectos");
    } catch (ex) { err.textContent = ex.message; err.classList.remove("hidden"); }
    finally { btn.textContent = "Entrar"; }
};

document.getElementById("btn-logout").onclick = () => location.reload();

function switchTab(t) {
    ["inicio", "vivo", "ajustes"].forEach(id => {
        document.getElementById("tab-" + id).classList.toggle("hidden", id !== t);
        document.getElementById("nav-" + id).classList.toggle("tab-active", id === t);
    });
    if (t === "vivo" && !document.getElementById("live-cats").children.length) initLive();
}

async function switchHomeSub(type) {
    homeType = type;
    const cats = await xtream(`&action=${type === "vod" ? "get_vod_categories" : "get_series_categories"}`);
    const box = document.getElementById("home-cats"); box.innerHTML = "";
    (cats || []).forEach((c, i) => {
        const b = document.createElement("button");
        b.textContent = c.category_name;
        b.className = "px-3 py-2 rounded-xl bg-[#161616] border border-zinc-800 text-xs font-bold whitespace-nowrap";
        b.onclick = () => loadHomeItems(c.category_id);
        box.appendChild(b);
        if (i === 0) loadHomeItems(c.category_id);
    });
}

async function loadHomeItems(catId) {
    const items = await xtream(`&action=${homeType === "vod" ? "get_vod_streams" : "get_series"}&category_id=${catId}`);
    homeItems = Array.isArray(items) ? items : [];
    if (homeItems[0]) {
        document.getElementById("hero-title").textContent = homeItems[0].name;
        document.getElementById("hero-img").src = homeItems[0].stream_icon || homeItems[0].cover || "";
        document.getElementById("hero-play-btn").onclick = () => homeType === "vod" ? openMovie(homeItems[0]) : openSeries(homeItems[0]);
    }
    const g = document.getElementById("home-grid"); g.innerHTML = "";
    homeItems.slice(0, 60).forEach(it => {
        const d = document.createElement("div");
        d.className = "bg-[#141414] rounded-xl overflow-hidden border border-zinc-800";
        d.innerHTML = `<img src="${it.stream_icon || it.cover || ""}" class="w-full aspect-[2/3] object-cover"><p class="p-1.5 text-[11px] font-bold truncate">${it.name}</p>`;
        d.onclick = () => homeType === "vod" ? openMovie(it) : openSeries(it);
        g.appendChild(d);
    });
}

async function launchNativePlayer(url, title) {
    const engine = localStorage.getItem("mastv_player") || "exoplayer";
    const cap = window.Capacitor;
    if (engine === "vlc" && cap && cap.registerPlugin) {
        try {
            const vlc = cap.registerPlugin("InternalVlc");
            await vlc.play({ url: url });
            return true;
        } catch (e) {}
    }
    if (cap && cap.Plugins && cap.Plugins.CapacitorVideoPlayer) {
        try {
            await cap.Plugins.CapacitorVideoPlayer.initPlayer({
                mode: "fullscreen",
                url: url,
                playerId: "fullscreen",
                componentTag: "div",
                title: title || "MASTV",
                headers: { "User-Agent": "IPTVSmartersPlayer/1.0" }
            });
            return true;
        } catch (e) {}
    }
    if (cap && cap.registerPlugin) {
        try {
            const vlc = cap.registerPlugin("InternalVlc");
            await vlc.play({ url: url });
            return true;
        } catch (e) {}
    }
    return false;
}
async function openMovie(m) {
    const ext = m.container_extension || "mp4";
    const url = (m.direct_source && m.direct_source.startsWith("http")) ? m.direct_source : `${DNS}/movie/${session.username}/${session.password}/${m.stream_id}.${ext}`;
    if (await launchNativePlayer(url, m.name)) return;
    document.getElementById("modal-title").textContent = m.name;
    document.getElementById("modal-body").innerHTML = `<video controls autoplay playsinline class="w-full aspect-video bg-black rounded-xl mb-3" src="${url}"></video>`;
    document.getElementById("media-modal").classList.remove("hidden");
}
async function openSeries(s) {
    document.getElementById("modal-title").textContent = s.name;
    const b = document.getElementById("modal-body"); b.innerHTML = "Cargando episodios...";
    document.getElementById("media-modal").classList.remove("hidden");
    const data = await xtream(`&action=get_series_info&series_id=${s.series_id}`);
    let html = `<div id="sp-box"></div>`;
    for (const sea in (data.episodes || {})) {
        html += `<h4 class="font-bold text-[#ff5e00] my-2">Temporada ${sea}</h4><div class="grid grid-cols-3 gap-2">`;
        data.episodes[sea].forEach(ep => {
            const ext = ep.container_extension || "mp4";
            const u = `${DNS}/series/${session.username}/${session.password}/${ep.id}.${ext}`;
            const lbl = `${s.name} - Ep.${ep.episode_num}`.replace(/'/g, "");
            html += `<button onclick="playSeriesItem('${u}','${lbl}')" class="bg-zinc-800 p-2.5 rounded-lg text-xs font-bold">Ep. ${ep.episode_num}</button>`;
        });
        html += `</div>`;
    }
    b.innerHTML = html;
}

async function playSeriesItem(u, lbl) {
    if (await launchNativePlayer(u, lbl)) return;
    document.getElementById("sp-box").innerHTML = `<video controls autoplay playsinline class="w-full rounded-xl bg-black mb-3" src="${u}"></video>`;
}

async function initLive() {
    const cats = await xtream("&action=get_live_categories");
    const ul = document.getElementById("live-cats"); ul.innerHTML = "";
    (cats || []).forEach((c, i) => {
        const li = document.createElement("li"); li.textContent = c.category_name;
        li.className = "px-3 py-3.5 font-bold uppercase text-zinc-400 truncate border-l-4 border-transparent";
        li.onclick = async () => {
            document.querySelectorAll("#live-cats li").forEach(x => { x.style.borderLeftColor = "transparent"; x.style.color = "#a1a1aa"; });
            li.style.borderLeftColor = "#ff5e00"; li.style.color = "#ff5e00";
            document.getElementById("active-cat-label").textContent = c.category_name + " >";
            const chs = await xtream(`&action=get_live_streams&category_id=${c.category_id}`);
            liveChannels = Array.isArray(chs) ? chs : [];
            renderLive(liveChannels);
        };
        ul.appendChild(li);
        if (i === 0) li.click();
    });
}

function renderLive(list) {
    const ul = document.getElementById("live-channels"); ul.innerHTML = "";
    list.forEach((ch, idx) => {
        const li = document.createElement("li"); li.className = "flex items-center gap-2 px-2.5 py-2.5";
        li.innerHTML = `<span class="text-zinc-500 font-bold w-5">${idx + 1}</span><img src="${ch.stream_icon || ""}" class="w-8 h-8 object-contain bg-white rounded p-0.5"><span class="font-bold truncate">${ch.name}</span>`;
        li.onclick = () => playLive(ch);
        ul.appendChild(li);
    });
}

async function playLive(ch) {
    const url = (ch.direct_source && ch.direct_source.startsWith("http")) ? ch.direct_source : `${DNS}/live/${session.username}/${session.password}/${ch.stream_id}`;
    document.getElementById("live-badge").textContent = "● " + ch.name;
    if (await launchNativePlayer(url, ch.name)) return;
    const v = document.getElementById("video-player");
    v.src = url; v.play().catch(()=>{});
}

function closeMediaModal() { document.getElementById("modal-body").innerHTML = ""; document.getElementById("media-modal").classList.add("hidden"); }
