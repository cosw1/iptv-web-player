package com.iptv.feature.catalog.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import com.iptv.core.common.text.formatBytes
import com.iptv.core.designsystem.components.IptvAsyncImage
import com.iptv.core.storage.entity.ChannelEntity
import com.iptv.core.storage.entity.DownloadEntity
import com.iptv.core.storage.entity.DownloadStatus
import com.iptv.feature.catalog.R

/**
 * Lista de descargas con el progreso claramente visible: miniatura, estado
 * con porcentaje y tamaño, barra de progreso y la acción que corresponde al
 * estado (reproducir, cancelar, reintentar o eliminar).
 */
@Composable
internal fun DownloadsList(
    content: LazyPagingItems<ChannelEntity>,
    downloads: Map<Long, DownloadEntity>,
    onClick: (Long) -> Unit,
    onDownload: (ChannelEntity) -> Unit,
    onCancelDownload: (ChannelEntity) -> Unit,
    onDeleteDownload: (DownloadEntity) -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(count = content.itemCount, key = content.itemKey { it.id }) { index ->
            content[index]?.let { item ->
                DownloadRow(
                    item = item,
                    download = downloads[item.id],
                    onClick = { onClick(item.id) },
                    onRetry = { onDownload(item) },
                    onCancel = { onCancelDownload(item) },
                    onDelete = { downloads[item.id]?.let(onDeleteDownload) },
                )
            }
        }
        item { PagingAppendState(content.loadState.append) { content.retry() } }
        if (content.loadState.refresh !is LoadState.Loading && content.itemCount == 0) {
            item {
                Box(
                    Modifier.fillParentMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.catalog_downloads_empty),
                        color = MutedText,
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloadRow(
    item: ChannelEntity,
    download: DownloadEntity?,
    onClick: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    val done = download?.status == DownloadStatus.DONE
    val failed = download == null || download.status == DownloadStatus.FAILED
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(GraphiteLight)
            .clickable(enabled = done || failed) { if (done) onClick() else onRetry() }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.width(52.dp).aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(8.dp))
                .background(Graphite),
            contentAlignment = Alignment.Center,
        ) {
            if (item.logoUrl.isNullOrBlank()) {
                Icon(
                    Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = Carmine,
                    modifier = Modifier.size(22.dp),
                )
            } else {
                IptvAsyncImage(
                    model = item.logoUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    animated = true,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.name,
                color = Color.White,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = downloadStatusText(download),
                color = if (failed) MaterialTheme.colorScheme.error else MutedText,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (download?.status == DownloadStatus.QUEUED ||
                download?.status == DownloadStatus.DOWNLOADING
            ) {
                Spacer(Modifier.height(6.dp))
                if (download.status == DownloadStatus.DOWNLOADING && download.totalBytes > 0) {
                    LinearProgressIndicator(
                        progress = {
                            download.downloadedBytes / download.totalBytes.toFloat()
                        },
                        color = Carmine,
                        trackColor = Graphite,
                        modifier = Modifier.fillMaxWidth().height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                    )
                } else {
                    LinearProgressIndicator(
                        color = Carmine,
                        trackColor = Graphite,
                        modifier = Modifier.fillMaxWidth().height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                    )
                }
            }
        }
        Spacer(Modifier.width(4.dp))
        when {
            done -> IconButton(onClick = onDelete) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = stringResource(R.string.catalog_menu_download_delete),
                    tint = MutedText,
                )
            }
            failed -> {
                IconButton(onClick = onRetry) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.catalog_menu_download_retry),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
                IconButton(onClick = onCancel) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.catalog_menu_download_delete),
                        tint = MutedText,
                    )
                }
            }
            else -> IconButton(onClick = onCancel) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = stringResource(R.string.catalog_menu_download_cancel),
                    tint = MutedText,
                )
            }
        }
    }
}

/** Línea de estado legible de una descarga: porcentaje y tamaño si se conocen. */
@Composable
private fun downloadStatusText(download: DownloadEntity?): String = when {
    download == null || download.status == DownloadStatus.FAILED ->
        stringResource(R.string.download_state_failed)
    download.status == DownloadStatus.QUEUED ->
        stringResource(R.string.download_state_queued)
    download.status == DownloadStatus.DOWNLOADING && download.totalBytes > 0 ->
        stringResource(
            R.string.download_state_progress,
            (download.downloadedBytes * 100 / download.totalBytes).toInt(),
            formatBytes(download.downloadedBytes),
            formatBytes(download.totalBytes),
        )
    download.status == DownloadStatus.DOWNLOADING ->
        stringResource(
            R.string.download_state_progress_unknown,
            formatBytes(download.downloadedBytes),
        )
    else -> stringResource(
        R.string.download_state_done,
        formatBytes(download.totalBytes.takeIf { it > 0 } ?: download.downloadedBytes),
    )
}

/**
 * Pie de lista para la página siguiente: progreso discreto al cargar y
 * mensaje con reintento si falla (antes una página fallida quedaba muda).
 */
@Composable
internal fun PagingAppendState(state: LoadState, onRetry: () -> Unit) {
    when (state) {
        is LoadState.Loading -> Box(
            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(Modifier.size(26.dp), color = Carmine, strokeWidth = 2.dp)
        }
        is LoadState.Error -> Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.catalog_paging_error),
                color = MutedText,
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onClick = onRetry) {
                Text(stringResource(com.iptv.core.designsystem.R.string.ds_retry), color = Carmine)
            }
        }
        else -> Unit
    }
}
