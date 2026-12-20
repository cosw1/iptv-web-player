package com.cosw1.mastv

import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.*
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

@Composable
fun ProVodHomeScreen(dns: String, user: String, pass: String, isDramaOnly: Boolean, player: ExoPlayer) {
    var isSeries by remember { mutableStateOf(isDramaOnly) }
    var cats by remember { mutableStateOf<List<CategoryItem>>(emptyList()) }
    var activeCat by remember { mutableStateOf<CategoryItem?>(null) }
    var items by remember { mutableStateOf<List<StreamItem>>(emptyList()) }
    var search by remember { mutableStateOf("") }
    var selectedItem by remember { mutableStateOf<StreamItem?>(null) }
    var heroIdx by remember { mutableIntStateOf(0) }

    LaunchedEffect(isSeries) {
        try {
            val act = if (isSeries) "get_series_categories" else "get_vod_categories"
            val arr = JSONArray(fetchText("$dns/player_api.php?username=$user&password=$pass&action=$act"))
            cats = (0 until arr.length()).map { CategoryItem(arr.getJSONObject(it).getString("category_id"), arr.getJSONObject(it).getString("category_name")) }
            activeCat = if (isDramaOnly) cats.firstOrNull { it.name.contains("drama", true) || it.name.contains("novela", true) } ?: cats.firstOrNull() else cats.firstOrNull()
        } catch (_: Exception) {}
    }

    LaunchedEffect(activeCat, isSeries) {
        val c = activeCat ?: return@LaunchedEffect
        try {
            val act = if (isSeries) "get_series" else "get_vod_streams"
            val arr = JSONArray(fetchText("$dns/player_api.php?username=$user&password=$pass&action=$act&category_id=${c.id}"))
            items = (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                StreamItem(o.optString("stream_id", o.optString("series_id")), o.getString("name"), o.optString("stream_icon", o.optString("cover", "")), o.optString("container_extension", "mp4"))
            }
            heroIdx = 0
        } catch (_: Exception) {}
    }

    val slides = items.take(5)
    LaunchedEffect(slides) {
        if (slides.size > 1) {
            while (true) { delay(4500); heroIdx = (heroIdx + 1) % slides.size }
        }
    }

    if (selectedItem != null) {
        MovieDetailProScreen(dns, user, pass, selectedItem!!, isSeries, player) {
            player.stop()
            selectedItem = null
        }
        return
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Barra superior MASTV + Buscador
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.background(OrangeMain, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 5.dp)) {
                Text(if (isDramaOnly) "DRAMABOX" else "MASTV", color = Color.White, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic, fontSize = 14.sp)
            }
            Spacer(Modifier.width(10.dp))
            OutlinedTextField(value = search, onValueChange = { search = it }, placeholder = { Text("Buscar...", fontSize = 12.sp) }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f).height(48.dp))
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

        // Hero Banner con 5 puntos y botón naranja
        if (slides.isNotEmpty() && search.isBlank()) {
            val cur = slides[heroIdx % slides.size]
            Box(Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(16.dp)).background(CardDark).clickable { selectedItem = cur }) {
                AsyncImage(model = cur.icon, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(0.85f)))))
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

        // Tarjetas de Plataformas / Categorías estilo Netflix / Prime / Disney+
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(cats) { cat ->
                val sel = cat.id == activeCat?.id
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(86.dp).clickable { activeCat = cat }) {
                    Box(Modifier.size(82.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF161616)).border(if (sel) 2.dp else 1.dp, if (sel) OrangeMain else Color(0xFF27272A), RoundedCornerShape(16.dp)).padding(8.dp), contentAlignment = Alignment.Center) {
                        Text(cat.name, color = if (sel) OrangeMain else Color.White, fontWeight = FontWeight.Black, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(cat.name, color = if (sel) OrangeMain else Color.Gray, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        // Sección HOY RECOMIENDA
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(if (isDramaOnly) "🔥 DRAMABOX DESTACADOS" else "🔥 HOY RECOMIENDA", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
            Text("Más >", color = OrangeMain, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }

        val filtered = items.filter { it.name.contains(search, ignoreCase = true) }.take(60)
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
fun MovieDetailProScreen(dns: String, user: String, pass: String, item: StreamItem, isSeries: Boolean, player: ExoPlayer, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var isPlaying by remember { mutableStateOf(false) }
    var isFullscreen by remember { mutableStateOf(false) }
    var activeUrl by remember { mutableStateOf("$dns/movie/$user/$pass/${item.id}.${item.ext}") }
    var rating by remember { mutableStateOf("4.0") }
    var plot by remember { mutableStateOf("") }
    var episodes by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }

    LaunchedEffect(item) {
        try {
            if (!isSeries) {
                val res = JSONObject(fetchText("$dns/player_api.php?username=$user&password=$pass&action=get_vod_info&vod_id=${item.id}"))
                val info = res.optJSONObject("info")
                if (info != null) {
                    rating = info.optString("rating", "4.0").ifBlank { "4.0" }
                    plot = info.optString("plot", "")
                }
            } else {
                val res = JSONObject(fetchText("$dns/player_api.php?username=$user&password=$pass&action=get_series_info&series_id=${item.id}"))
                val epsObj = res.optJSONObject("episodes")
                val list = mutableListOf<Pair<String, String>>()
                epsObj?.keys()?.forEach { season ->
                    val arr = epsObj.getJSONArray(season)
                    for (i in 0 until arr.length()) {
                        val ep = arr.getJSONObject(i)
                        val epId = ep.getString("id")
                        val ext = ep.optString("container_extension", "mp4")
                        list.add("T$season • Ep.${ep.optString("episode_num")}" to "$dns/series/$user/$pass/$epId.$ext")
                    }
                }
                episodes = list
                if (list.isNotEmpty()) activeUrl = list.first().second
            }
        } catch (_: Exception) {}
    }

    fun toggleFullscreen(full: Boolean) {
        isFullscreen = full
        val act = ctx as? Activity
        act?.requestedOrientation = if (full) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

    fun startPlayback(url: String) {
        activeUrl = url
        isPlaying = true
        player.setMediaItem(MediaItem.fromUri(url))
        player.prepare()
        player.play()
    }

    if (isFullscreen) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(factory = { PlayerView(it).apply { this.player = player; useController = true } }, modifier = Modifier.fillMaxSize())
            Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { toggleFullscreen(false) }) { Icon(Icons.Default.ArrowBack, null, tint = Color.White) }
                    Text(item.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconButton(onClick = { player.seekTo(maxOf(0L, player.currentPosition - 60000L)) }) { Text("-1m", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                    IconButton(onClick = { player.seekTo(player.currentPosition + 60000L) }) { Text("+1m", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                    IconButton(onClick = { toggleFullscreen(false) }) { Icon(Icons.Default.FullscreenExit, null, tint = Color.White) }
                }
            }
        }
        return
    }

    Column(Modifier.fillMaxSize().background(BgDark).verticalScroll(rememberScrollState())) {
        // Reproductor / Portada Superior 16:9
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)) {
            if (isPlaying) {
                AndroidView(factory = { PlayerView(it).apply { this.player = player; useController = true } }, modifier = Modifier.fillMaxSize())
                Row(Modifier.align(Alignment.TopEnd).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(onClick = { player.seekTo(maxOf(0L, player.currentPosition - 60000L)) }, modifier = Modifier.background(Color.Black.copy(0.6f), CircleShape).size(34.dp)) { Text("-1m", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                    IconButton(onClick = { player.seekTo(player.currentPosition + 60000L) }, modifier = Modifier.background(Color.Black.copy(0.6f), CircleShape).size(34.dp)) { Text("+1m", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                    IconButton(onClick = { toggleFullscreen(true) }, modifier = Modifier.background(Color.Black.copy(0.6f), CircleShape).size(34.dp)) { Icon(Icons.Default.Fullscreen, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
                }
            } else {
                AsyncImage(model = item.icon, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(0.35f)))
                Box(Modifier.align(Alignment.Center).size(56.dp).background(Color.White, CircleShape).clickable { startPlayback(activeUrl) }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(34.dp))
                }
            }
            // Flecha Atrás arriba a la izquierda (como en tu captura)
            IconButton(onClick = { toggleFullscreen(false); onBack() }, modifier = Modifier.align(Alignment.TopStart).padding(10.dp).background(Color.Black.copy(0.55f), CircleShape)) {
                Icon(Icons.Default.ArrowBack, null, tint = Color.White)
            }
        }

        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(item.name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Text("★ $rating", color = OrangeMain, fontSize = 13.sp, fontWeight = FontWeight.Bold)

            // Botones Reproducir (Naranja) y Descargar (Oscuro con borde) lado a lado
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { startPlayback(activeUrl) }, colors = ButtonDefaults.buttonColors(containerColor = OrangeMain), shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f).height(46.dp)) {
                    Icon(Icons.Default.PlayArrow, null, tint = Color.White)
                    Spacer(Modifier.width(6.dp))
                    Text("Reproducir", color = Color.White, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        try {
                            val req = DownloadManager.Request(Uri.parse(activeUrl)).setTitle(item.name).setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED).setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "${item.name}.${item.ext}")
                            (ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
                            Toast.makeText(ctx, "Descargando película...", Toast.LENGTH_SHORT).show()
                        } catch (_: Exception) { Toast.makeText(ctx, "No se pudo iniciar descarga", Toast.LENGTH_SHORT).show() }
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFF3F3F46)),
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Icon(Icons.Default.Download, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Descargar", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }

            // Póster vertical + Sinopsis (como en tu captura 3)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AsyncImage(model = item.icon, contentDescription = null, modifier = Modifier.width(105.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(CardDark), contentScale = ContentScale.Crop)
                Text(plot, color = Color.LightGray, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.weight(1f))
            }

            if (isSeries && episodes.isNotEmpty()) {
                Text("EPISODIOS", color = OrangeMain, fontWeight = FontWeight.Black, fontSize = 13.sp)
                episodes.chunked(3).forEach { rowEps ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowEps.forEach { (label, epUrl) ->
                            Button(onClick = { startPlayback(epUrl) }, colors = ButtonDefaults.buttonColors(containerColor = CardDark), shape = RoundedCornerShape(8.dp), modifier = Modifier.weight(1f)) {
                                Text(label, fontSize = 11.sp, color = Color.White, maxLines = 1)
                            }
                        }
                        repeat(3 - rowEps.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}
