package com.iptv.feature.catalog.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import com.iptv.core.designsystem.components.IptvAsyncImage
import com.iptv.core.designsystem.tv.LocalIsTv
import com.iptv.core.designsystem.tv.tvFocusAffordance
import com.iptv.core.storage.entity.ChannelEntity
import com.iptv.core.storage.entity.DownloadEntity
import com.iptv.core.storage.entity.DownloadStatus
import com.iptv.feature.catalog.R

@Composable
internal fun PosterCard(
    item: ChannelEntity,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    download: DownloadEntity? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val haptics = LocalHapticFeedback.current
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Graphite),
        // Sin sombra: 5dp de elevación por tarjeta es coste de GPU por frame
        // durante el fling y sobre fondo grafito apenas se aprecia.
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier.aspectRatio(2f / 3f)
            .tvFocusAffordance(shape = RoundedCornerShape(12.dp), focusedScale = 1.04f)
            .combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick?.let { longClick ->
                {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    longClick()
                }
            },
        ),
    ) {
        Box(Modifier.fillMaxSize().background(GraphiteLight)) {
            IptvAsyncImage(
                model = item.logoUrl,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                fadeIn = false,
            )
            // Scrim sólo bajo el texto: el gradiente a altura completa era
            // overdraw doble por tarjeta en cada frame de scroll.
            Box(
                Modifier.fillMaxWidth().fillMaxHeight(0.42f)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f)),
                        ),
                    ),
            )
            IconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggleFavorite()
                },
                modifier = Modifier.align(Alignment.TopEnd).size(48.dp)
                    .tvFocusAffordance(shape = CircleShape, focusedScale = 1.15f),
            ) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = stringResource(R.string.catalog_cd_favorite),
                    tint = if (item.isFavorite) Carmine else Color.White.copy(alpha = 0.82f),
                )
            }
            Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
                Text(
                    text = item.name,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (download != null) {
                DownloadBadge(
                    download = download,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                )
            }
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = Carmine,
                    trackColor = GraphiteLight.copy(alpha = 0.7f),
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(4.dp),
                )
            }
        }
    }
}

/** Insignia de estado de descarga sobre el póster (esquina superior izquierda). */
@Composable
internal fun DownloadBadge(download: DownloadEntity, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(28.dp).clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.7f)),
        contentAlignment = Alignment.Center,
    ) {
        when (download.status) {
            DownloadStatus.DONE -> Icon(
                imageVector = Icons.Filled.DownloadDone,
                contentDescription = null,
                tint = Carmine,
                modifier = Modifier.size(16.dp),
            )
            DownloadStatus.FAILED -> Icon(
                imageVector = Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp),
            )
            else -> {
                val pct = if (download.totalBytes > 0) {
                    download.downloadedBytes.toFloat() / download.totalBytes
                } else {
                    -1f
                }
                if (pct >= 0f) {
                    CircularProgressIndicator(
                        progress = { pct },
                        modifier = Modifier.size(20.dp),
                        color = Carmine,
                        strokeWidth = 2.dp,
                    )
                } else {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = Carmine,
                        strokeWidth = 2.dp,
                    )
                }
            }
        }
    }
}

/**
 * Póster con menú contextual en pulsación larga: reproducir, descargar /
 * gestionar la descarga existente y favorito. [onDownload] null = item no
 * descargable (p. ej. una serie: se descargan sus episodios).
 */
@Composable
internal fun PosterCardWithMenu(
    item: ChannelEntity,
    download: DownloadEntity?,
    progress: Float?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDownload: (() -> Unit)? = null,
    onCancelDownload: () -> Unit = {},
    onDeleteDownload: () -> Unit = {},
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        PosterCard(
            item = item,
            onClick = onClick,
            onToggleFavorite = onToggleFavorite,
            modifier = modifier,
            progress = progress,
            download = download,
            onLongClick = { menuOpen = true },
        )
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            fun dismissAnd(action: () -> Unit): () -> Unit = { menuOpen = false; action() }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.catalog_menu_play)) },
                leadingIcon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) },
                onClick = dismissAnd(onPlay),
            )
            when (download?.status) {
                DownloadStatus.DONE -> DropdownMenuItem(
                    text = { Text(stringResource(R.string.catalog_menu_download_delete)) },
                    leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                    onClick = dismissAnd(onDeleteDownload),
                )
                DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING -> DropdownMenuItem(
                    text = { Text(stringResource(R.string.catalog_menu_download_cancel)) },
                    leadingIcon = { Icon(Icons.Filled.Close, contentDescription = null) },
                    onClick = dismissAnd(onCancelDownload),
                )
                DownloadStatus.FAILED -> {
                    if (onDownload != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.catalog_menu_download_retry)) },
                            leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null) },
                            onClick = dismissAnd(onDownload),
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.catalog_menu_download_delete)) },
                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                        onClick = dismissAnd(onDeleteDownload),
                    )
                }
                else -> if (onDownload != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.catalog_menu_download)) },
                        leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null) },
                        onClick = dismissAnd(onDownload),
                    )
                }
            }
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(
                            if (item.isFavorite) R.string.catalog_favorite_remove
                            else R.string.catalog_favorite_add,
                        ),
                    )
                },
                leadingIcon = {
                    Icon(
                        Icons.Filled.Star,
                        contentDescription = null,
                        tint = if (item.isFavorite) Carmine else Color.Unspecified,
                    )
                },
                onClick = dismissAnd(onToggleFavorite),
            )
        }
    }
}

/**
 * Esqueleto de la vista de descubrimiento (héroe + filas de pósters) durante
 * la primera carga: sustituye al estado vacío, que hacía parecer la sección
 * sin contenido mientras llegaban las consultas a Room.
 */
@Composable
internal fun BrowseSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Box(
            Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                .fillMaxWidth()
                .height(220.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Graphite),
        )
        repeat(3) {
            Column {
                Box(
                    Modifier.padding(horizontal = 16.dp)
                        .width(140.dp)
                        .height(20.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Graphite),
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    repeat(4) {
                        Box(
                            Modifier.width(128.dp)
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Graphite),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Parrilla paginada de pósters para resultados de búsqueda y "ver todo".
 * Con [onPlay] no nulo cada tarjeta ofrece el menú contextual (pulsación
 * larga) con reproducción y gestión de descargas.
 */
@Composable
internal fun PosterGrid(
    content: LazyPagingItems<ChannelEntity>,
    onClick: (Long) -> Unit,
    onToggleFavorite: (ChannelEntity) -> Unit,
    favOverride: (Long) -> Boolean? = { null },
    downloads: Map<Long, DownloadEntity> = emptyMap(),
    onPlay: ((ChannelEntity) -> Unit)? = null,
    onDownload: ((ChannelEntity) -> Unit)? = null,
    onCancelDownload: (ChannelEntity) -> Unit = {},
    onDeleteDownload: (DownloadEntity) -> Unit = {},
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(140.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(count = content.itemCount, key = content.itemKey { it.id }) { index ->
            content[index]?.let { raw ->
                // La estrella usa el estado optimista: el refresh de Paging
                // puede tardar segundos en catálogos grandes.
                val item = favOverride(raw.id)
                    ?.let { raw.copy(isFavorite = it) } ?: raw
                val download = downloads[item.id]
                if (onPlay != null) {
                    PosterCardWithMenu(
                        item = item,
                        download = download,
                        progress = null,
                        onClick = { onClick(item.id) },
                        onPlay = { onPlay(item) },
                        onToggleFavorite = { onToggleFavorite(item) },
                        onDownload = onDownload?.let { dl -> { dl(item) } },
                        onCancelDownload = { onCancelDownload(item) },
                        onDeleteDownload = { download?.let(onDeleteDownload) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    PosterCard(
                        item = item,
                        onClick = { onClick(item.id) },
                        onToggleFavorite = { onToggleFavorite(item) },
                        modifier = Modifier.fillMaxWidth(),
                        download = download,
                    )
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            PagingAppendState(content.loadState.append) { content.retry() }
        }
    }
}

/** Logo cuadrado de canal con marcador cuando no hay imagen. */
@Composable
internal fun ChannelLogo(
    logoUrl: String?,
    size: Dp = 60.dp,
) {
    // Si la carga falla (URL rota, formato no soportado) se muestra el icono
    // de play en lugar de la caja vacía del placeholder.
    var failed by remember(logoUrl) { mutableStateOf(false) }
    Box(
        modifier = Modifier.size(size).clip(RoundedCornerShape(10.dp)).background(GraphiteLight),
        contentAlignment = Alignment.Center,
    ) {
        if (logoUrl.isNullOrBlank() || failed) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Carmine, modifier = Modifier.size(32.dp))
        } else {
            IptvAsyncImage(
                model = logoUrl,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(5.dp),
                onError = { failed = true },
                // En TV un logo animado por fila re-decodifica a ~10fps en
                // bucle: con ~10 filas visibles es jank sostenido en SoCs
                // modestos. Sólo el primer fotograma.
                animated = !LocalIsTv.current,
            )
        }
    }
}
