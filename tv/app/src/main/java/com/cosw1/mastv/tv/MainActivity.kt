package com.cosw1.mastv.tv

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.media3.ui.TrackSelectionDialogBuilder
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*

val OrangeMain = Color(0xFFFF5E00)
val BgDark = Color(0xFF0B0B0B)
val CardDark = Color(0xFF141414)
private val tvDramaKeywords = listOf("dramabox", "drama", "novela")

private fun String.matchesDramaContent(): Boolean =
    tvDramaKeywords.any { contains(it, ignoreCase = true) }

data class ServerOption(val name: String, val url: String)
data class CategoryItem(val id: String, val name: String)
data class StreamItem(
    val id: String,
    val name: String,
    val icon: String,
    val ext: String = "mp4",
    val categoryId: String = "",
)

class SessionApiCache {
    private val responses = mutableMapOf<String, String>()
    private val locks = mutableMapOf<String, Mutex>()

    suspend fun fetch(url: String, timeoutMs: Int = 12000): String {
        val lock = synchronized(locks) { locks.getOrPut(url) { Mutex() } }
        return lock.withLock {
            synchronized(responses) { responses[url] } ?: fetchText(url, timeoutMs).also { response ->
                synchronized(responses) { responses[url] = response }
            }
        }
    }

    fun cached(url: String): String? = synchronized(responses) { responses[url] }

    fun clear() {
        synchronized(responses) { responses.clear() }
        synchronized(locks) { locks.clear() }
    }
}

@UnstableApi
internal fun createLivePlayerView(context: Context): PlayerView =
    LayoutInflater.from(context).inflate(R.layout.live_player_view, null, false) as PlayerView

class MainActivity : ComponentActivity() {
    var isPipMode by mutableStateOf(false)
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = OrangeMain, background = BgDark, surface = CardDark)) {
                Surface(modifier = Modifier.fillMaxSize(), color = BgDark) { MastvMobileApp() }
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isPipMode = isInPictureInPictureMode
    }
}

suspend fun fetchText(urlStr: String, timeoutMs: Int = 12000): String = withContext(Dispatchers.IO) {
    val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
        setRequestProperty("User-Agent", "IPTVSmartersPlayer/1.0")
        connectTimeout = timeoutMs; readTimeout = timeoutMs
    }
    conn.inputStream.bufferedReader().use { it.readText() }
}

@OptIn(UnstableApi::class)
@Composable
fun MastvMobileApp() {
    val ctx = LocalContext.current
    val isPipMode = (ctx as? MainActivity)?.isPipMode == true
    val prefs = remember { ctx.getSharedPreferences("mastv_prefs", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    val servers = remember {
        listOf(
            ServerOption("Mas tv", "http://mtv.bo:80"),
            ServerOption("GX MAX", "http://gxmax.biz:80"),
            ServerOption("ZONA TV", "https://flowpremium.digital:2087"),
        )
    }

    var loggedIn by remember { mutableStateOf(false) }
    var selectedServer by remember {
        mutableStateOf(servers.firstOrNull { it.url == prefs.getString("server_url", null) } ?: servers[0])
    }
    var username by remember { mutableStateOf(prefs.getString("user", "") ?: "") }
    var password by remember { mutableStateOf(prefs.getString("pass", "") ?: "") }
    var restoringSession by remember { mutableStateOf(username.isNotBlank() && password.isNotBlank()) }
    var expText by remember { mutableStateOf("--/--/----") }
    var daysLeft by remember { mutableStateOf("--") }
    var consText by remember { mutableStateOf("0/1") }
    var currentTab by remember { mutableIntStateOf(0) }
    var m3uMap by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var fullscreenVideo by remember { mutableStateOf<Pair<String, String>?>(null) }
    var selectedLiveChannel by remember { mutableStateOf<StreamItem?>(null) }
    var fullscreenLive by remember { mutableStateOf(false) }
    val apiCache = remember { SessionApiCache() }

    val exoPlayer = remember {
        val ds = DefaultHttpDataSource.Factory().setUserAgent("IPTVSmartersPlayer/1.0").setAllowCrossProtocolRedirects(true)
        ExoPlayer.Builder(ctx).setMediaSourceFactory(DefaultMediaSourceFactory(ds)).build().apply { playWhenReady = true }
    }
    DisposableEffect(Unit) { onDispose { exoPlayer.release() } }
    fun playUrl(url: String) { exoPlayer.setMediaItem(MediaItem.fromUri(url)); exoPlayer.prepare(); exoPlayer.play() }

    LaunchedEffect(Unit) {
        if (username.isNotBlank() && password.isNotBlank()) {
            try {
                val response = fetchText(
                    "${selectedServer.url}/player_api.php?username=${username.trim()}&password=${password.trim()}",
                    5000,
                )
                val info = JSONObject(response).optJSONObject("user_info")
                if (info?.optInt("auth") == 1) {
                    consText = "${info.optString("active_cons", "0")}/${info.optString("max_connections", "1")}"
                    val exp = info.optLong("exp_date", 0L)
                    if (exp > 0) {
                        expText = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(exp * 1000))
                        daysLeft = maxOf(0, ((exp * 1000 - System.currentTimeMillis()) / 86400000L)).toString()
                    }
                    loggedIn = true
                }
            } catch (_: Exception) {
                // Retain credentials and show login if the server is temporarily unavailable.
            } finally {
                restoringSession = false
            }
        }
    }

    if (isPipMode) {
        AndroidView(
            factory = { createLivePlayerView(it).apply { player = exoPlayer } },
            modifier = Modifier.fillMaxSize().background(Color.Black),
        )
        return
    }

    val fullVideo = fullscreenVideo
    if (fullVideo != null) {
        TvFullscreenPlayer(
            player = exoPlayer,
            title = fullVideo.second,
            onExit = {
                exoPlayer.stop()
                fullscreenVideo = null
            },
        )
        return
    }

    if (restoringSession) {
        Box(Modifier.fillMaxSize().background(BgDark), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = OrangeMain)
        }
        return
    }

    if (!loggedIn) {
        var loading by remember { mutableStateOf(false) }
        var errorMsg by remember { mutableStateOf<String?>(null) }
        var showPass by remember { mutableStateOf(false) }
        var expandedSrv by remember { mutableStateOf(false) }

        Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(Modifier.background(OrangeMain, RoundedCornerShape(18.dp)).padding(horizontal = 24.dp, vertical = 10.dp)) {
                Text("MASTV", fontSize = 28.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic, color = Color.White)
            }
            Spacer(Modifier.height(24.dp))
            Box(Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { expandedSrv = true }, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, OrangeMain)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Servidor: ${selectedServer.name}", color = Color.White, fontWeight = FontWeight.Bold)
                        Icon(Icons.Default.ArrowDropDown, null, tint = OrangeMain)
                    }
                }
                DropdownMenu(expanded = expandedSrv, onDismissRequest = { expandedSrv = false }, modifier = Modifier.background(CardDark)) {
                    servers.forEach { srv -> DropdownMenuItem(text = { Text(srv.name, color = Color.White) }, onClick = { selectedServer = srv; expandedSrv = false }) }
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Cuenta") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp))
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Contraseña") }, singleLine = true, visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(), trailingIcon = { IconButton(onClick = { showPass = !showPass }) { Icon(if (showPass) Icons.Default.VisibilityOff else Icons.Default.Visibility, null) } }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp))
            errorMsg?.let { Spacer(Modifier.height(8.dp)); Text(it, color = Color(0xFFFF5252), fontSize = 12.sp) }
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = {
                    scope.launch {
                        loading = true; errorMsg = null
                        try {
                            val res = fetchText("${selectedServer.url}/player_api.php?username=${username.trim()}&password=${password.trim()}")
                            val info = JSONObject(res).getJSONObject("user_info")
                            if (info.optInt("auth") == 1) {
                                prefs.edit()
                                    .putString("user", username.trim())
                                    .putString("pass", password.trim())
                                    .putString("server_url", selectedServer.url)
                                    .apply()
                                consText = "${info.optString("active_cons", "0")}/${info.optString("max_connections", "1")}"
                                val exp = info.optLong("exp_date", 0L)
                                if (exp > 0) { expText = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(exp * 1000)); daysLeft = maxOf(0, ((exp * 1000 - System.currentTimeMillis()) / 86400000L)).toString() }
                                loggedIn = true
                                launch {
                                    try {
                                        val m3u = fetchText("${selectedServer.url}/playlist/${username.trim()}/${password.trim()}/m3u")
                                        val map = mutableMapOf<String, String>(); var last = ""
                                        m3u.lineSequence().forEach { l -> val t = l.trim(); if (t.startsWith("#EXTINF")) last = t.substringAfterLast(",").trim().lowercase() else if (t.startsWith("http") && last.isNotEmpty()) { map[last] = t; last = "" } }
                                        m3uMap = map
                                    } catch (_: Exception) {}
                                }
                            } else errorMsg = "Usuario o contraseña incorrectos"
                        } catch (e: Exception) { errorMsg = "Error: ${e.message}" }
                        loading = false
                    }
                },
                enabled = !loading && username.isNotBlank() && password.isNotBlank(), colors = ButtonDefaults.buttonColors(containerColor = OrangeMain), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().height(52.dp)
            ) { Text(if (loading) "Conectando..." else "Iniciar Sesión", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.White) }
        }
        return
    }

    Scaffold(
        bottomBar = {
            if (!(currentTab == 1 && fullscreenLive)) NavigationBar(containerColor = Color(0xFF111111)) {
                val navs = listOf("INICIO" to Icons.Default.Home, "VIVO" to Icons.Default.Tv, "PARTIDOS" to Icons.Default.EmojiEvents, "DRAMABOX" to Icons.Default.Movie, "AJUSTES" to Icons.Default.Settings)
                navs.forEachIndexed { idx, p ->
                    NavigationBarItem(
                        selected = currentTab == idx,
                        onClick = {
                            if (idx != 1) {
                                exoPlayer.pause()
                                selectedLiveChannel = null
                                fullscreenLive = false
                            }
                            currentTab = idx
                        },
                        icon = { Icon(p.second, null) },
                        label = {
                            Text(
                                p.first,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = OrangeMain,
                            selectedTextColor = OrangeMain,
                            indicatorColor = Color.Transparent,
                            unselectedIconColor = Color.Gray,
                            unselectedTextColor = Color.Gray,
                        ),
                    )
                }
            }
        }
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad).background(BgDark)) {
            when (currentTab) {
                0 -> VodHomeScreen(selectedServer.url, username, password, false, apiCache) { u, t -> fullscreenVideo = u to t; playUrl(u) }
                1 -> LiveTvScreen(
                    selectedServer.url,
                    username,
                    password,
                    m3uMap,
                    exoPlayer,
                    apiCache,
                    initialChannel = selectedLiveChannel,
                    onPlay = { playUrl(it) },
                    onFullscreenChanged = { fullscreenLive = it },
                    onEnterPip = {
                        try {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && exoPlayer.currentMediaItem != null) {
                                (ctx as? Activity)?.enterPictureInPictureMode(
                                    PictureInPictureParams.Builder()
                                        .setAspectRatio(Rational(16, 9))
                                        .build(),
                                )
                            }
                        } catch (_: IllegalArgumentException) {
                            fullscreenLive = false
                        } catch (_: IllegalStateException) {
                            fullscreenLive = false
                        }
                    },
                )
                2 -> SportsScreen(selectedServer.url, username, password, apiCache, prefs) { channel ->
                    selectedLiveChannel = channel
                    currentTab = 1
                    playUrl(m3uMap[channel.name.trim().lowercase(Locale.ROOT)] ?: "${selectedServer.url}/live/$username/$password/${channel.id}")
                }
                3 -> VodHomeScreen(selectedServer.url, username, password, true, apiCache) { u, t -> fullscreenVideo = u to t; playUrl(u) }
                4 -> SettingsScreen(username, expText, daysLeft, consText, selectedServer.name) {
                    exoPlayer.stop()
                    apiCache.clear()
                    prefs.edit().remove("user").remove("pass").remove("server_url").apply()
                    loggedIn = false
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun TvFullscreenPlayer(
    player: ExoPlayer,
    title: String,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val playFocus = remember { FocusRequester() }
    val consumedKeys = remember { mutableSetOf<Int>() }
    var controlsVisible by remember { mutableStateOf(true) }
    var resizeMode by remember {
        mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT)
    }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isPlaying by remember { mutableStateOf(player.isPlaying) }
    var lastInteraction by remember { mutableLongStateOf(System.currentTimeMillis()) }

    DisposableEffect(Unit) {
        val activity = context as? Activity
        val controller = activity?.window?.let { WindowInsetsControllerCompat(it, it.decorView) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    LaunchedEffect(player) {
        while (true) {
            positionMs = player.currentPosition.coerceAtLeast(0L)
            durationMs = player.duration.takeIf { it > 0L } ?: 0L
            delay(500)
        }
    }
    LaunchedEffect(controlsVisible, isPlaying, lastInteraction) {
        if (!controlsVisible) return@LaunchedEffect
        delay(3_000)
        if (controlsVisible) controlsVisible = false
    }
    LaunchedEffect(controlsVisible) {
        if (controlsVisible) {
            withFrameNanos { }
            playFocus.requestFocus()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusable()
            .onPreviewKeyEvent { event ->
                val code = event.nativeKeyEvent.keyCode
                if (event.type == KeyEventType.KeyUp) {
                    return@onPreviewKeyEvent consumedKeys.remove(code)
                }
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (controlsVisible) {
                    lastInteraction = System.currentTimeMillis()
                    return@onPreviewKeyEvent false
                }

                when (code) {
                    KeyEvent.KEYCODE_DPAD_LEFT,
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        val delta = if (code == KeyEvent.KEYCODE_DPAD_LEFT) -10_000L else 10_000L
                        if (durationMs > 0L) {
                            val target = (positionMs + delta).coerceIn(0L, durationMs)
                            player.seekTo(target)
                            positionMs = target
                        }
                        lastInteraction = System.currentTimeMillis()
                        consumedKeys += code
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                        if (event.nativeKeyEvent.repeatCount == 0) {
                            if (player.isPlaying) player.pause() else player.play()
                            controlsVisible = true
                            lastInteraction = System.currentTimeMillis()
                        }
                        consumedKeys += code
                        true
                    }
                    else -> false
                }
            },
    ) {
        AndroidView(
            factory = { viewContext ->
                createLivePlayerView(viewContext).apply {
                    this.player = player
                    useController = false
                    isFocusable = false
                    isFocusableInTouchMode = false
                    this.resizeMode = resizeMode
                }
            },
            update = { view ->
                view.player = player
                view.resizeMode = resizeMode
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (controlsVisible) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.84f))
                    .padding(horizontal = 28.dp, vertical = 16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TvPlaybackButton(
                        label = "Volver",
                        icon = Icons.Default.ArrowBack,
                        onClick = onExit,
                    )
                    Spacer(Modifier.width(14.dp))
                    Text(
                        title,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TvPlaybackButton(
                        label = if (isPlaying) "Pausar" else "Reproducir",
                        icon = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        focusRequester = playFocus,
                        onClick = {
                            if (player.isPlaying) player.pause() else player.play()
                            lastInteraction = System.currentTimeMillis()
                        },
                    )
                    TvPlaybackButton(
                        label = "−10 s",
                        icon = Icons.Default.Replay10,
                        onClick = {
                            if (durationMs > 0L) {
                                player.seekTo(
                                    (player.currentPosition - 10_000L).coerceAtLeast(0L),
                                )
                            }
                            lastInteraction = System.currentTimeMillis()
                        },
                    )
                    TvPlaybackButton(
                        label = "+10 s",
                        icon = Icons.Default.Forward10,
                        onClick = {
                            if (durationMs > 0L) {
                                player.seekTo(
                                    (player.currentPosition + 10_000L).coerceAtMost(durationMs),
                                )
                            }
                            lastInteraction = System.currentTimeMillis()
                        },
                    )
                    TvPlaybackButton(
                        label = "Audio",
                        icon = Icons.Default.Audiotrack,
                        onClick = {
                            TrackSelectionDialogBuilder(
                                context,
                                "Audio",
                                player,
                                C.TRACK_TYPE_AUDIO,
                            ).setShowDisableOption(false).build().show()
                            lastInteraction = System.currentTimeMillis()
                        },
                    )
                    TvPlaybackButton(
                        label = "Subtítulos",
                        icon = Icons.Default.Subtitles,
                        onClick = {
                            TrackSelectionDialogBuilder(
                                context,
                                "Subtítulos",
                                player,
                                C.TRACK_TYPE_TEXT,
                            ).setShowDisableOption(true).build().show()
                            lastInteraction = System.currentTimeMillis()
                        },
                    )
                    TvPlaybackButton(
                        label = when (resizeMode) {
                            AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Rellenar"
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom"
                            else -> "Ajustar"
                        },
                        icon = Icons.Default.AspectRatio,
                        onClick = {
                            resizeMode = when (resizeMode) {
                                AspectRatioFrameLayout.RESIZE_MODE_FIT ->
                                    AspectRatioFrameLayout.RESIZE_MODE_FILL
                                AspectRatioFrameLayout.RESIZE_MODE_FILL ->
                                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                            }
                            lastInteraction = System.currentTimeMillis()
                        },
                    )
                }

                if (durationMs > 0L) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .onPreviewKeyEvent { event ->
                                val code = event.nativeKeyEvent.keyCode
                                if (event.type == KeyEventType.KeyUp) {
                                    return@onPreviewKeyEvent consumedKeys.remove(code)
                                }
                                if (event.type != KeyEventType.KeyDown) {
                                    return@onPreviewKeyEvent false
                                }
                                when (code) {
                                    KeyEvent.KEYCODE_DPAD_LEFT,
                                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                        val delta =
                                            if (code == KeyEvent.KEYCODE_DPAD_LEFT) -10_000L
                                            else 10_000L
                                        val target =
                                            (positionMs + delta).coerceIn(0L, durationMs)
                                        player.seekTo(target)
                                        positionMs = target
                                        lastInteraction = System.currentTimeMillis()
                                        consumedKeys += code
                                        true
                                    }
                                    KeyEvent.KEYCODE_DPAD_CENTER,
                                    KeyEvent.KEYCODE_ENTER,
                                    KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                                        if (event.nativeKeyEvent.repeatCount == 0) {
                                            if (player.isPlaying) player.pause() else player.play()
                                            lastInteraction = System.currentTimeMillis()
                                        }
                                        consumedKeys += code
                                        true
                                    }
                                    else -> false
                                }
                            },
                    ) {
                        Text(
                            text = formatPlayerTime(positionMs),
                            color = Color.White,
                            fontSize = 12.sp,
                        )
                        Slider(
                            value = positionMs.toFloat().coerceIn(0f, durationMs.toFloat()),
                            onValueChange = {
                                positionMs = it.toLong()
                                player.seekTo(positionMs)
                                lastInteraction = System.currentTimeMillis()
                            },
                            valueRange = 0f..durationMs.toFloat(),
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = formatPlayerTime(durationMs),
                            color = Color.White,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvPlaybackButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null,
) {
    var focused by remember { mutableStateOf(false) }
    TextButton(
        onClick = onClick,
        modifier = Modifier
            .onFocusChanged { focused = it.isFocused }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .border(
                width = if (focused) 2.dp else 0.dp,
                color = if (focused) OrangeMain else Color.Transparent,
                shape = RoundedCornerShape(10.dp),
            ),
    ) {
        Icon(icon, contentDescription = null, tint = Color.White)
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            color = Color.White,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun formatPlayerTime(timeMs: Long): String {
    val totalSeconds = (timeMs.coerceAtLeast(0L) / 1_000L)
    val hours = totalSeconds / 3_600
    val minutes = (totalSeconds % 3_600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

@Composable
@OptIn(UnstableApi::class)
fun LiveTvScreen(
    dns: String,
    user: String,
    pass: String,
    m3uMap: Map<String, String>,
    player: ExoPlayer,
    apiCache: SessionApiCache,
    initialChannel: StreamItem?,
    onPlay: (String) -> Unit,
    onFullscreenChanged: (Boolean) -> Unit,
    onEnterPip: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    var cats by remember { mutableStateOf<List<CategoryItem>>(emptyList()) }
    var activeCat by remember { mutableStateOf<CategoryItem?>(null) }
    var channels by remember { mutableStateOf<List<StreamItem>>(emptyList()) }
    var activeCh by remember { mutableStateOf<StreamItem?>(null) }
    var search by remember { mutableStateOf("") }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var fullscreen by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(player.isPlaying) }
    var controlsVisible by remember { mutableStateOf(true) }
    var lastControlInteraction by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var aspectLabel by remember { mutableStateOf<String?>(null) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(controlsVisible, lastControlInteraction, fullscreen) {
        if (!controlsVisible) return@LaunchedEffect
        delay(3000)
        if (System.currentTimeMillis() - lastControlInteraction >= 3000) controlsVisible = false
    }

    LaunchedEffect(aspectLabel) {
        if (aspectLabel != null) {
            delay(2_000)
            aspectLabel = null
        }
    }

    fun showLiveControls() {
        controlsVisible = true
        lastControlInteraction = System.currentTimeMillis()
    }

    DisposableEffect(fullscreen) {
        val window = activity?.window
        val controller = window?.let { WindowInsetsControllerCompat(it, it.decorView) }
        if (fullscreen) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            controller?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    fun changeAspectRatio() {
        resizeMode = when (resizeMode) {
            AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            AspectRatioFrameLayout.RESIZE_MODE_FILL -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        aspectLabel = when (resizeMode) {
            AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Rellenar"
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom"
            else -> "Ajustar"
        }
    }

    fun setFullscreen(enabled: Boolean) {
        fullscreen = enabled
        showLiveControls()
        onFullscreenChanged(enabled)
    }

    DisposableEffect(Unit) {
        onDispose { onFullscreenChanged(false) }
    }

    fun playChannelAt(index: Int) {
        if (channels.isEmpty()) return
        val channel = channels[index.coerceIn(channels.indices)]
        activeCh = channel
        onPlay(m3uMap[channel.name.trim().lowercase(Locale.ROOT)] ?: "$dns/live/$user/$pass/${channel.id}")
    }

    fun stepChannel(delta: Int) {
        val index = channels.indexOf(activeCh)
        val nextIndex = if (index >= 0) {
            index + delta
        } else if (delta > 0) {
            0
        } else {
            channels.lastIndex
        }
        if (channels.isNotEmpty()) playChannelAt(nextIndex)
    }

    LaunchedEffect(Unit) {
        try {
            val arr = JSONArray(apiCache.fetch("$dns/player_api.php?username=$user&password=$pass&action=get_live_categories", 5000))
            cats = (0 until arr.length()).map { CategoryItem(arr.getJSONObject(it).getString("category_id"), arr.getJSONObject(it).getString("category_name")) }
            activeCat = cats.firstOrNull { it.id == initialChannel?.categoryId } ?: cats.firstOrNull()
            activeCh = initialChannel
        } catch (_: Exception) {}
    }

    LaunchedEffect(activeCat) {
        val c = activeCat ?: return@LaunchedEffect
        try {
            val arr = JSONArray(apiCache.fetch("$dns/player_api.php?username=$user&password=$pass&action=get_live_streams&category_id=${c.id}", 5000))
            channels = (0 until arr.length()).map {
                val item = arr.getJSONObject(it)
                StreamItem(item.getString("stream_id"), item.getString("name"), item.optString("stream_icon", ""), categoryId = c.id)
            }
            if (activeCh == null && channels.isNotEmpty()) {
                val f = channels.first(); activeCh = f
                onPlay(m3uMap[f.name.trim().lowercase()] ?: "$dns/live/$user/$pass/${f.id}")
            }
        } catch (_: Exception) {}
    }

    if (fullscreen) {
        Box(
            Modifier.fillMaxSize().background(Color.Black).pointerInput(fullscreen) {
                detectTapGestures {
                    showLiveControls()
                }
            },
        ) {
            LivePlayerSurface(player, resizeMode, Modifier.fillMaxSize())
            if (controlsVisible) {
            Text(
                activeCh?.name ?: "MASTV EN VIVO",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopStart).padding(12.dp)
                    .background(Color.Black.copy(0.6f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
            Row(
                Modifier.align(Alignment.TopEnd).padding(8.dp)
                    .background(Color.Black.copy(0.68f), RoundedCornerShape(10.dp)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { showLiveControls(); onEnterPip() }) {
                    Icon(Icons.Default.PictureInPictureAlt, "Imagen en imagen", tint = Color.White)
                }
                IconButton(onClick = { showLiveControls(); changeAspectRatio() }) {
                    Icon(Icons.Default.AspectRatio, "Cambiar relación de aspecto", tint = Color.White)
                }
                LiveFullscreenToggle(fullscreen) { setFullscreen(!fullscreen) }
            }
            TvLiveChannelControls(
                isPlaying = isPlaying,
                onPrevious = { showLiveControls(); stepChannel(-1) },
                onTogglePlay = { showLiveControls(); if (player.isPlaying) player.pause() else player.play() },
                onNext = { showLiveControls(); stepChannel(1) },
                modifier = Modifier.align(Alignment.Center),
            )
            Row(
                Modifier.align(Alignment.BottomCenter).padding(16.dp)
                    .background(Color.Black.copy(0.68f), RoundedCornerShape(10.dp)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("● EN VIVO", color = OrangeMain, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 12.dp))
                IconButton(onClick = { showLiveControls(); changeAspectRatio() }) {
                    Icon(Icons.Default.AspectRatio, "Cambiar relación de aspecto", tint = Color.White)
                }
                LiveFullscreenToggle(fullscreen) { setFullscreen(!fullscreen) }
            }
            AspectModeLabel(aspectLabel)
            }
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)
                .pointerInput(fullscreen) { detectTapGestures { showLiveControls() } },
        ) {
            LivePlayerSurface(player, resizeMode, Modifier.fillMaxSize())
            if (controlsVisible) {
            Text(activeCh?.name ?: "MASTV EN VIVO", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(10.dp).background(Color.Black.copy(0.6f), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 4.dp))
            Row(
                Modifier.align(Alignment.TopEnd).padding(6.dp)
                    .background(Color.Black.copy(0.68f), RoundedCornerShape(10.dp)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { showLiveControls(); onEnterPip() }, modifier = Modifier.size(42.dp)) {
                    Icon(Icons.Default.PictureInPictureAlt, "Imagen en imagen", tint = Color.White)
                }
                IconButton(onClick = { showLiveControls(); changeAspectRatio() }, modifier = Modifier.size(42.dp)) {
                    Icon(Icons.Default.AspectRatio, "Cambiar relación de aspecto", tint = Color.White)
                }
                LiveFullscreenToggle(fullscreen) { setFullscreen(!fullscreen) }
            }
            TvLiveChannelControls(
                isPlaying = isPlaying,
                onPrevious = { showLiveControls(); stepChannel(-1) },
                onTogglePlay = { showLiveControls(); if (player.isPlaying) player.pause() else player.play() },
                onNext = { showLiveControls(); stepChannel(1) },
                modifier = Modifier.align(Alignment.Center),
            )
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)
                    .background(Color.Black.copy(0.68f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("● EN VIVO", color = OrangeMain, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            AspectModeLabel(aspectLabel)
            }
        }
        Row(Modifier.fillMaxWidth().background(Color(0xFF121212)).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${activeCat?.name ?: "CANALES"} >", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Buscar canal...", fontSize = 11.sp) },
                leadingIcon = { Icon(Icons.Default.Search, "Buscar", tint = Color.Gray) },
                singleLine = true,
                modifier = Modifier.width(175.dp).height(56.dp),
            )
        }
        Row(Modifier.fillMaxWidth().weight(1f)) {
            LazyColumn(Modifier.weight(0.38f).fillMaxSize().background(Color(0xFF0D0D0D))) {
                items(cats) { cat ->
                    val sel = cat.id == activeCat?.id
                    Row(Modifier.fillMaxWidth().background(if (sel) Color(0xFF1F140D) else Color.Transparent).clickable { activeCat = cat }.padding(vertical = 14.dp, horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(4.dp).height(20.dp).background(if (sel) OrangeMain else Color.Transparent)); Spacer(Modifier.width(6.dp))
                        Text(cat.name, color = if (sel) OrangeMain else Color.LightGray, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            val filtered = channels.filter { it.name.contains(search, ignoreCase = true) }
            LazyColumn(Modifier.weight(0.62f).fillMaxSize().background(Color(0xFF111111))) {
                itemsIndexed(filtered) { idx, ch ->
                    val sel = ch.id == activeCh?.id
                    Row(Modifier.fillMaxWidth().background(if (sel) OrangeMain.copy(0.18f) else Color.Transparent).clickable { playChannelAt(channels.indexOf(ch)) }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${idx + 1}", color = Color.Gray, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
                        AsyncImage(model = ch.icon, contentDescription = null, modifier = Modifier.size(34.dp).clip(RoundedCornerShape(6.dp)).background(Color.White).padding(2.dp), contentScale = ContentScale.Fit)
                        Spacer(Modifier.width(10.dp)); Text(ch.name, color = if (sel) OrangeMain else Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun TvLiveChannelControls(
    isPlaying: Boolean,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.background(Color.Black.copy(alpha = 0.68f), RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TvPlaybackButton("|<", Icons.Default.SkipPrevious, onPrevious)
        TvPlaybackButton(
            if (isPlaying) "Pausar" else "Reproducir",
            if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
            onTogglePlay,
        )
        TvPlaybackButton(">|", Icons.Default.SkipNext, onNext)
    }
}

@Composable
@OptIn(UnstableApi::class)
private fun LivePlayerSurface(
    player: ExoPlayer,
    resizeMode: Int,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        factory = { createLivePlayerView(it).apply { this.player = player } },
        update = { view ->
            view.player = player
            view.resizeMode = resizeMode
        },
        modifier = modifier,
    )
}

@Composable
private fun LiveFullscreenToggle(fullscreen: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(42.dp)) {
        Icon(
            if (fullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
            contentDescription = if (fullscreen) "Salir de pantalla completa" else "Pantalla completa",
            tint = Color.White,
        )
    }
}

@Composable
private fun BoxScope.AspectModeLabel(label: String?) {
    if (label != null) {
        Text(
            label,
            color = Color.White,
            modifier = Modifier
                .align(Alignment.Center)
                .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(8.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

@Composable
fun VodHomeScreen(dns: String, user: String, pass: String, isDramaOnly: Boolean, apiCache: SessionApiCache, onPlayVod: (String, String) -> Unit) {
    var isSeries by remember { mutableStateOf(isDramaOnly) }
    var cats by remember { mutableStateOf<List<CategoryItem>>(emptyList()) }
    var activeCat by remember { mutableStateOf<CategoryItem?>(null) }
    var items by remember { mutableStateOf<List<StreamItem>>(emptyList()) }
    var search by remember { mutableStateOf("") }

    LaunchedEffect(isSeries, isDramaOnly) {
        try {
            if (isDramaOnly) {
                withTimeoutOrNull(5000) {
                    coroutineScope {
                        val seriesCategoriesRequest = async {
                            apiCache.fetch("$dns/player_api.php?username=$user&password=$pass&action=get_series_categories", 5000)
                        }
                        val vodCategoriesRequest = async {
                            apiCache.fetch("$dns/player_api.php?username=$user&password=$pass&action=get_vod_categories", 5000)
                        }
                        val seriesRequest = async {
                            apiCache.fetch("$dns/player_api.php?username=$user&password=$pass&action=get_series", 5000)
                        }
                        val vodRequest = async {
                            apiCache.fetch("$dns/player_api.php?username=$user&password=$pass&action=get_vod_streams", 5000)
                        }
                        fun parseCategories(json: String) = JSONArray(json).let { array ->
                            (0 until array.length()).mapNotNull { index ->
                                val category = array.optJSONObject(index) ?: return@mapNotNull null
                                CategoryItem(category.optString("category_id"), category.optString("category_name"))
                            }
                        }
                        fun parseItems(json: String) = JSONArray(json).let { array ->
                            (0 until array.length()).mapNotNull { index ->
                                val item = array.optJSONObject(index) ?: return@mapNotNull null
                                StreamItem(
                                    item.optString("stream_id", item.optString("series_id")),
                                    item.optString("name"),
                                    item.optString("stream_icon", item.optString("cover", "")),
                                    item.optString("container_extension", "mp4"),
                                    item.optString("category_id"),
                                )
                            }
                        }
                        val dramaCategories = (
                            parseCategories(seriesCategoriesRequest.await()) +
                                parseCategories(vodCategoriesRequest.await())
                            ).filter { it.name.matchesDramaContent() }
                        val categoryIds = dramaCategories.mapTo(mutableSetOf()) { it.id }
                        cats = dramaCategories
                        activeCat = null
                        items = (
                            parseItems(seriesRequest.await()) +
                                parseItems(vodRequest.await())
                            ).filter { it.categoryId in categoryIds || it.name.matchesDramaContent() }
                    }
                }
                return@LaunchedEffect
            }
            val act = if (isSeries) "get_series_categories" else "get_vod_categories"
            val arr = JSONArray(apiCache.fetch("$dns/player_api.php?username=$user&password=$pass&action=$act", 5000))
            cats = (0 until arr.length()).map { CategoryItem(arr.getJSONObject(it).getString("category_id"), arr.getJSONObject(it).getString("category_name")) }
            activeCat = cats.firstOrNull()
        } catch (_: Exception) {}
    }
    LaunchedEffect(activeCat, isSeries) {
        if (isDramaOnly) return@LaunchedEffect
        val c = activeCat ?: return@LaunchedEffect
        try {
            val act = if (isSeries) "get_series" else "get_vod_streams"
            val arr = JSONArray(apiCache.fetch("$dns/player_api.php?username=$user&password=$pass&action=$act&category_id=${c.id}", 5000))
            items = (0 until arr.length()).map { val o = arr.getJSONObject(it); StreamItem(o.optString("stream_id", o.optString("series_id")), o.getString("name"), o.optString("stream_icon", o.optString("cover", "")), o.optString("container_extension", "mp4")) }
        } catch (_: Exception) {}
    }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (isDramaOnly) "DRAMABOX" else "MASTV", color = OrangeMain, fontWeight = FontWeight.Black, fontSize = 18.sp)
            Spacer(Modifier.width(10.dp)); OutlinedTextField(value = search, onValueChange = { search = it }, placeholder = { Text("Buscar...", fontSize = 12.sp) }, singleLine = true, modifier = Modifier.weight(1f).height(48.dp))
        }
        if (!isDramaOnly) {
            Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("PELÍCULAS", color = if (!isSeries) OrangeMain else Color.Gray, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { isSeries = false })
                Text("SERIES", color = if (isSeries) OrangeMain else Color.Gray, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { isSeries = true })
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
            items(cats) { cat -> FilterChip(selected = cat.id == activeCat?.id, onClick = { activeCat = cat }, label = { Text(cat.name, fontSize = 11.sp) }) }
        }
        LazyVerticalGrid(columns = GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items.filter { it.name.contains(search, ignoreCase = true) }.take(60)) { item ->
                Column(Modifier.clip(RoundedCornerShape(10.dp)).background(CardDark).clickable { if (!isSeries) onPlayVod("$dns/movie/$user/$pass/${item.id}.${item.ext}", item.name) }) {
                    AsyncImage(model = item.icon, contentDescription = null, modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f).background(Color.DarkGray), contentScale = ContentScale.Crop)
                    Text(item.name, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(6.dp))
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(user: String, exp: String, days: String, cons: String, serverName: String, onLogout: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(OrangeMain, Color(0xFFFF8800))), RoundedCornerShape(18.dp)).padding(20.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column { Text(user, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black); Text("Vence: $exp", color = Color.White.copy(0.9f), fontSize = 12.sp); Text("Dispositivos: $cons en uso", color = Color.White.copy(0.9f), fontSize = 12.sp) }
            Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(days, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black); Text("días", color = Color.White, fontSize = 12.sp) }
        }
        Card(colors = CardDefaults.cardColors(containerColor = CardDark), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) { Text("Servidor: $serverName", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp); Text("Motor nativo: Media3 / ExoPlayer HLS + TS", color = Color.Gray, fontSize = 12.sp) }
        }
        Button(onClick = onLogout, colors = ButtonDefaults.buttonColors(containerColor = OrangeMain), modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(12.dp)) { Text("Cerrar Sesión", color = Color.White, fontWeight = FontWeight.Bold) }
    }
}
