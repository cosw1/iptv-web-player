package com.cosw1.mastv

import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Environment
import android.widget.Toast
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.AsyncImage
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

@Composable
fun FastVodHomeScreen(
    dns: String,
    user: String,
    pass: String,
    isDramaOnly: Boolean,
    player: ExoPlayer,
    apiCache: SessionApiCache,
    catalogCache: SessionCatalogCache,
    onFullscreenChanged: (Boolean) -> Unit,
) {
    var isSeries by remember { mutableStateOf(isDramaOnly) }
    val cacheKey = "$dns|$user|${if (isDramaOnly) "drama" else if (isSeries) "series" else "movies"}"
    val snapshot = remember(cacheKey) { catalogCache.get(cacheKey) }
    var cats by remember(cacheKey) { mutableStateOf(snapshot?.categories ?: emptyList()) }
    var activeCat by remember(cacheKey) { mutableStateOf(snapshot?.categories?.firstOrNull { it.id == snapshot.activeCategoryId }) }
    var items by remember(cacheKey) { mutableStateOf(snapshot?.items ?: emptyList()) }
    var search by remember { mutableStateOf("") }
    var selectedItem by remember { mutableStateOf<StreamItem?>(null) }
    var heroIdx by remember { mutableIntStateOf(0) }
    var platformFilter by remember { mutableStateOf<List<String>?>(null) }
    var platformError by remember { mutableStateOf<String?>(null) }

    val platforms = listOf(
        PlatformBrand("Netflix", listOf("netflix"), Color(0xFFE50914)),
        PlatformBrand("Prime Video", listOf("prime video", "amazon prime", "primevideo"), Color(0xFF0F79AF)),
        PlatformBrand("Disney+", listOf("disney"), Color(0xFF102F91)),
        PlatformBrand("HBO Max", listOf("hbo", "hbo max", "max"), Color(0xFF4B1E99)),
        PlatformBrand("Paramount+", listOf("paramount"), Color(0xFF1046B9)),
        PlatformBrand("ViX", listOf("vix"), Color(0xFFFF5A13)),
        PlatformBrand("Crunchyroll", listOf("crunchyroll"), Color(0xFFF47521)),
        PlatformBrand("Apple TV+", listOf("apple tv"), Color(0xFFF5F5F7), Color(0xFF111111)),
    )

    LaunchedEffect(isDramaOnly, isSeries, dns, user, pass) {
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
                        (0 until array.length()).map { index ->
                            val category = array.getJSONObject(index)
                            CategoryItem(category.getString("category_id"), category.getString("category_name"))
                        }
                    }
                    val seriesCategories = parseCategories(seriesCategoriesRequest.await())
                    val vodCategories = parseCategories(vodCategoriesRequest.await())
                    val dramaCategories = (seriesCategories + vodCategories).filter { it.name.matchesDramaContent() }
                    val matchingCategoryIds = dramaCategories.mapTo(mutableSetOf()) { it.id }
                    val seriesItems = parseStreams(JSONArray(seriesRequest.await()), isSeries = true)
                    val vodItems = parseStreams(JSONArray(vodRequest.await()), isSeries = false)
                    cats = dramaCategories
                    activeCat = null
                    items = (seriesItems + vodItems).filter {
                        it.categoryId in matchingCategoryIds || it.name.matchesDramaContent()
                    }
                    catalogCache.put(
                        cacheKey,
                        SessionCatalogCache.Snapshot(cats, items, null),
                    )
                    }
                }
            } else {
                val act = if (isSeries) "get_series_categories" else "get_vod_categories"
                val arr = JSONArray(apiCache.fetch("$dns/player_api.php?username=$user&password=$pass&action=$act", 5000))
                cats = (0 until arr.length()).map {
                    CategoryItem(arr.getJSONObject(it).getString("category_id"), arr.getJSONObject(it).getString("category_name"))
                }
                activeCat = cats.firstOrNull()
                catalogCache.put(cacheKey, SessionCatalogCache.Snapshot(cats, items, activeCat?.id))
            }
        } catch (_: Exception) {}
    }

    LaunchedEffect(activeCat, isSeries, isDramaOnly, dns, user, pass) {
        if (isDramaOnly) return@LaunchedEffect
        val c = activeCat ?: return@LaunchedEffect
        try {
            val act = if (isSeries) "get_series" else "get_vod_streams"
            val arr = JSONArray(apiCache.fetch("$dns/player_api.php?username=$user&password=$pass&action=$act&category_id=${c.id}", 5000))
            val maxItems = minOf(arr.length(), 80)
            items = parseStreams(arr, isSeries).take(maxItems)
            heroIdx = 0
            catalogCache.put(cacheKey, SessionCatalogCache.Snapshot(cats, items, c.id))
        } catch (_: Exception) {}
    }

    val platformItems = if (platformFilter == null) {
        items
    } else {
        items.filter { item ->
            val name = item.name.lowercase(Locale.ROOT)
            platformFilter.orEmpty().any { name.contains(it) }
        }
    }
    val slides = platformItems.take(5)
    LaunchedEffect(slides) {
        if (slides.size > 1) {
            while (true) { delay(4500); heroIdx = (heroIdx + 1) % slides.size }
        }
    }

    selectedItem?.let { item ->
        FastMovieDetailScreen(dns, user, pass, item, item.isSeries, player, apiCache, autoPlayOnOpen = isDramaOnly, onFullscreenChanged = onFullscreenChanged) {
            player.stop()
            selectedItem = null
        }
        return
    }

    if (isDramaOnly) {
        Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("DRAMABOX", color = OrangeMain, fontWeight = FontWeight.Black, fontSize = 18.sp)
                Spacer(Modifier.width(10.dp))
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Buscar dramas...", fontSize = 12.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(54.dp),
                )
            }
            val filtered = platformItems.filter { it.name.contains(search, ignoreCase = true) }
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
            ) {
                items(filtered, key = { "${it.isSeries}:${it.id}" }) { item ->
                    Column(
                        Modifier.clip(RoundedCornerShape(10.dp)).background(CardDark)
                            .clickable { selectedItem = item },
                    ) {
                        AsyncImage(
                            model = item.icon,
                            contentDescription = item.name,
                            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(10.dp)).background(Color.DarkGray),
                            contentScale = ContentScale.Crop,
                        )
                        Text(
                            item.name,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(6.dp),
                        )
                    }
                }
            }
        }
        return
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.background(OrangeMain, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 6.dp)) {
                Text(if (isDramaOnly) "DRAMABOX" else "MASTV", color = Color.White, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic, fontSize = 14.sp)
            }
            Spacer(Modifier.width(10.dp))
            OutlinedTextField(value = search, onValueChange = { search = it }, placeholder = { Text("Buscar...", fontSize = 12.sp) }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f).height(54.dp))
        }

        if (!isDramaOnly) {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Column(Modifier.clickable { isSeries = false }) {
                    Text("PELÍCULAS", color = if (!isSeries) Color.White else Color.Gray, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                    Box(Modifier.width(36.dp).height(3.dp).background(if (!isSeries) OrangeMain else Color.Transparent))
                }
                Column(Modifier.clickable { isSeries = true }) {
                    Text("SERIES", color = if (isSeries) Color.White else Color.Gray, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                    Box(Modifier.width(36.dp).height(3.dp).background(if (isSeries) OrangeMain else Color.Transparent))
                }
            }
        }

        if (slides.isNotEmpty() && search.isBlank()) {
            val cur = slides[heroIdx % slides.size]
            Box(Modifier.fillMaxWidth().height(205.dp).clip(RoundedCornerShape(16.dp)).background(CardDark).clickable { selectedItem = cur }) {
                AsyncImage(model = cur.icon, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(0.88f)))))
                Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(cur.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("★★★★☆", color = OrangeMain, fontSize = 12.sp)
                        }
                        Box(Modifier.size(44.dp).background(OrangeMain, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(26.dp))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        slides.forEachIndexed { i, _ ->
                            Box(Modifier.padding(horizontal = 3.dp).height(5.dp).width(if (i == heroIdx) 18.dp else 6.dp).clip(CircleShape).background(if (i == heroIdx) OrangeMain else Color.White.copy(0.4f)))
                        }
                    }
                }
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(platforms) { platform ->
                val matchingCategory = cats.firstOrNull { cat ->
                    val name = cat.name.lowercase(Locale.ROOT)
                    platform.tokens.any { name.contains(it) }
                }
                val selected = matchingCategory?.id == activeCat?.id
                Box(
                    Modifier
                        .size(112.dp, 80.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(platform.background)
                        .border(if (selected) 2.dp else 1.dp, if (selected) Color.White else Color.White.copy(0.12f), RoundedCornerShape(16.dp))
                        .clickable {
                            try {
                                val tokens = platform.tokens.filter(String::isNotBlank)
                                if (tokens.isEmpty()) throw IllegalStateException("Plataforma sin filtro válido")
                                val match = matchingCategory
                                if (match != null) {
                                    platformFilter = null
                                    activeCat = match
                                } else {
                                    platformFilter = tokens
                                }
                                platformError = null
                            } catch (exception: Exception) {
                                platformError = exception.message ?: "No se pudo aplicar el filtro"
                            }
                        }
                        .padding(8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        platform.name,
                        color = platform.foreground,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        }
        platformError?.let { Text(it, color = Color(0xFFFF5252), fontSize = 11.sp) }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(if (isDramaOnly) "🔥 DRAMABOX DESTACADOS" else "🔥 HOY RECOMIENDA", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
            Text("Más >", color = OrangeMain, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }

        val filtered = platformItems.filter { it.name.contains(search, ignoreCase = true) }
        filtered.chunked(3).forEach { rowItems ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowItems.forEach { item ->
                    Column(Modifier.weight(1f).clickable { selectedItem = item }) {
                        AsyncImage(model = item.icon, contentDescription = null, modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(CardDark), contentScale = ContentScale.Crop)
                        Spacer(Modifier.height(4.dp))
                        Text(item.name, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
@OptIn(UnstableApi::class)
fun FastMovieDetailScreen(
    dns: String,
    user: String,
    pass: String,
    item: StreamItem,
    isSeries: Boolean,
    player: ExoPlayer,
    apiCache: SessionApiCache,
    autoPlayOnOpen: Boolean = false,
    onFullscreenChanged: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    var isPlaying by remember { mutableStateOf(false) }
    var isFullscreen by remember { mutableStateOf(false) }
    var isPaused by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var lastInteraction by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var posMs by remember { mutableLongStateOf(0L) }
    var durMs by remember { mutableLongStateOf(1L) }
    var activeUrl by remember { mutableStateOf("$dns/movie/$user/$pass/${item.id}.${item.ext}") }
    var activeEpisodeLabel by remember { mutableStateOf("") }
    var selectedSeason by remember { mutableStateOf("") }
    var rating by remember { mutableStateOf("4.0") }
    var plot by remember { mutableStateOf("") }
    var episodes by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }

    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            posMs = player.currentPosition
            durMs = maxOf(1L, player.duration)
            isPaused = !player.isPlaying
            delay(500)
        }
    }
    LaunchedEffect(controlsVisible, lastInteraction) {
        if (!controlsVisible) return@LaunchedEffect
        delay(3000)
        if (System.currentTimeMillis() - lastInteraction >= 3000) controlsVisible = false
    }

    LaunchedEffect(item) {
        if (autoPlayOnOpen && !isSeries) {
            isPlaying = true
            player.setMediaItem(MediaItem.fromUri(activeUrl))
            player.prepare()
            player.play()
        }
        try {
            if (!isSeries) {
                val res = JSONObject(apiCache.fetch("$dns/player_api.php?username=$user&password=$pass&action=get_vod_info&vod_id=${item.id}"))
                val info = res.optJSONObject("info")
                if (info != null) { rating = info.optString("rating", "4.0").ifBlank { "4.0" }; plot = info.optString("plot", "") }
            } else {
                val res = JSONObject(apiCache.fetch("$dns/player_api.php?username=$user&password=$pass&action=get_series_info&series_id=${item.id}"))
                val epsObj = res.optJSONObject("episodes")
                val list = mutableListOf<Pair<String, String>>()
                epsObj?.keys()?.forEach { season ->
                    val arr = epsObj.getJSONArray(season)
                    for (i in 0 until arr.length()) {
                        val ep = arr.getJSONObject(i)
                        list.add("T$season • Ep.${ep.optString("episode_num")}" to "$dns/series/$user/$pass/${ep.getString("id")}.${ep.optString("container_extension", "mp4")}")
                    }
                }
                episodes = list
                if (list.isNotEmpty()) {
                    activeUrl = list.first().second
                    activeEpisodeLabel = list.first().first
                    selectedSeason = list.first().first.substringBefore(" •")
                    if (autoPlayOnOpen) {
                        isPlaying = true
                        player.setMediaItem(MediaItem.fromUri(list.first().second))
                        player.prepare()
                        player.play()
                    }
                }
            }
        } catch (_: Exception) {}
    }

    fun fmtTime(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
        return if (h > 0) String.format("%d:%02d:%02d", h, m, sec) else String.format("%02d:%02d", m, sec)
    }

    fun showControls() {
        controlsVisible = true
        lastInteraction = System.currentTimeMillis()
    }

    fun toggleFullscreen(full: Boolean) {
        isFullscreen = full
        onFullscreenChanged(full)
        showControls()
        (ctx as? Activity)?.requestedOrientation = if (full) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

    DisposableEffect(isFullscreen) {
        val window = (ctx as? Activity)?.window
        val controller = window?.let { WindowInsetsControllerCompat(it, it.decorView) }
        if (isFullscreen) {
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            if (isFullscreen) onFullscreenChanged(false)
        }
    }

    fun startPlayback(url: String) {
        showControls()
        activeUrl = url; isPlaying = true
        player.setMediaItem(MediaItem.fromUri(url)); player.prepare(); player.play()
    }

    @Composable
    fun CustomOverlayControls(fullscreenMode: Boolean) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(0.28f))) {
            Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { showControls(); if (fullscreenMode) toggleFullscreen(false) else onBack() }) { Icon(Icons.Default.ArrowBack, null, tint = Color.White) }
                    if (isPlaying) Text(item.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Default.FavoriteBorder, null, tint = Color.White, modifier = Modifier.padding(end = 8.dp))
            }
            Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { showControls(); player.seekTo(maxOf(0L, player.currentPosition - 60000L)) }) {
                    Icon(Icons.Default.Replay, null, tint = Color.White, modifier = Modifier.size(28.dp))
                    Text("1m", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                Box(Modifier.size(54.dp).background(Color.White, CircleShape).clickable { showControls(); if (player.isPlaying) player.pause() else player.play() }, contentAlignment = Alignment.Center) {
                    Icon(if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause, null, tint = Color.Black, modifier = Modifier.size(32.dp))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { showControls(); player.seekTo(player.currentPosition + 60000L) }) {
                    Icon(Icons.Default.Forward, null, tint = Color.White, modifier = Modifier.size(28.dp))
                    Text("1m", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                Slider(value = (posMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f), onValueChange = { showControls(); player.seekTo((it * durMs).toLong()) }, colors = SliderDefaults.colors(thumbColor = OrangeMain, activeTrackColor = OrangeMain))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(fmtTime(posMs), color = Color.White, fontSize = 11.sp)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(fmtTime(durMs), color = Color.White, fontSize = 11.sp)
                        if (isSeries) {
                            Text(
                                "Siguiente episodio >|",
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(OrangeMain)
                                    .clickable {
                                        showControls()
                                        val idx = episodes.indexOfFirst { it.second == activeUrl }
                                        val next = episodes.getOrNull(idx + 1)
                                        if (next != null) {
                                            activeUrl = next.second
                                            activeEpisodeLabel = next.first
                                            selectedSeason = next.first.substringBefore(" •")
                                            startPlayback(next.second)
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                        Icon(if (fullscreenMode) Icons.Default.FullscreenExit else Icons.Default.Fullscreen, null, tint = Color.White, modifier = Modifier.size(22.dp).clickable { toggleFullscreen(!fullscreenMode) })
                    }
                }
            }
        }
    }

    if (isFullscreen) {
        Box(
            Modifier.fillMaxSize().background(Color.Black)
                .pointerInput(isFullscreen) {
                    detectTapGestures { showControls() }
                },
        ) {
            AndroidView(factory = { createLivePlayerView(it).apply { this.player = player; useController = false } }, modifier = Modifier.fillMaxSize())
            if (controlsVisible) CustomOverlayControls(true)
        }
        return
    }

    Column(Modifier.fillMaxSize().background(BgDark).verticalScroll(rememberScrollState())) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)
                .pointerInput(isPlaying) {
                    detectTapGestures { showControls() }
                },
        ) {
            if (isPlaying) {
                AndroidView(factory = { createLivePlayerView(it).apply { this.player = player; useController = false } }, modifier = Modifier.fillMaxSize())
                if (controlsVisible) CustomOverlayControls(false)
            } else {
                AsyncImage(model = item.icon, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(0.35f)))
                Box(Modifier.align(Alignment.Center).size(56.dp).background(Color.White, CircleShape).clickable { startPlayback(activeUrl) }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(34.dp))
                }
                IconButton(onClick = { onBack() }, modifier = Modifier.align(Alignment.TopStart).padding(10.dp).background(Color.Black.copy(0.55f), CircleShape)) {
                    Icon(Icons.Default.ArrowBack, null, tint = Color.White)
                }
            }
        }

        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(item.name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Text("★ $rating", color = OrangeMain, fontSize = 13.sp, fontWeight = FontWeight.Bold)

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { startPlayback(activeUrl) }, colors = ButtonDefaults.buttonColors(containerColor = OrangeMain), shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f).height(46.dp)) {
                    Icon(Icons.Default.PlayArrow, null, tint = Color.White); Spacer(Modifier.width(6.dp))
                    Text("Reproducir", color = Color.White, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        try {
                            val req = DownloadManager.Request(Uri.parse(activeUrl)).setTitle(item.name).setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED).setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "${item.name}.${item.ext}")
                            (ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
                            Toast.makeText(ctx, "Descargando...", Toast.LENGTH_SHORT).show()
                        } catch (_: Exception) {}
                    },
                    shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, Color(0xFF3F3F46)), modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Icon(Icons.Default.Download, null, tint = Color.White, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                    Text("Descargar", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AsyncImage(model = item.icon, contentDescription = null, modifier = Modifier.width(105.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(CardDark), contentScale = ContentScale.Crop)

Text(plot, color = Color.LightGray, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.weight(1f))
}
if (isSeries && episodes.isNotEmpty()) {
Text("EPISODIOS", color = OrangeMain, fontWeight = FontWeight.Black, fontSize = 13.sp)
val seasons = episodes.map { it.first.substringBefore(" •") }.distinct()
LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
items(seasons) { season ->
val selected = season == selectedSeason
Text(
season,
color = Color.White,
fontSize = 12.sp,
fontWeight = FontWeight.Black,
modifier = Modifier
.clip(CircleShape)
.background(if (selected) OrangeMain else CardDark)
.clickable { selectedSeason = season }
.padding(horizontal = 16.dp, vertical = 8.dp)
)
}
}
Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
episodes.filter { it.first.substringBefore(" •") == selectedSeason }.forEach { (label, epUrl) ->
val active = epUrl == activeUrl
Row(
Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (active) OrangeMain.copy(alpha = .18f) else CardDark).border(if (active) 1.dp else 0.dp, if (active) OrangeMain else Color.Transparent, RoundedCornerShape(10.dp)).clickable {
activeUrl = epUrl
activeEpisodeLabel = label
startPlayback(epUrl)
}.padding(10.dp),
verticalAlignment = Alignment.CenterVertically
) {
Icon(
if (active) Icons.Default.VolumeUp else Icons.Default.PlayArrow,
null,
tint = if (active) OrangeMain else Color.Gray,
modifier = Modifier.size(20.dp)
)
Spacer(Modifier.width(10.dp))
Text(label.substringAfter(" • "), color = if (active) OrangeMain else Color.White, fontSize = 12.sp, fontWeight = if (active) FontWeight.Black else FontWeight.Bold, modifier = Modifier.weight(1f))
IconButton(onClick = {
try {
val req = DownloadManager.Request(Uri.parse(epUrl)).setTitle(label).setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED).setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "${item.name}-${label}.mp4")
(ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
Toast.makeText(ctx, "Descargando episodio...", Toast.LENGTH_SHORT).show()
} catch (_: Exception) {}
}) {
Icon(Icons.Default.Download, null, tint = Color.White)
}
}
}
}
}
}
}
}
