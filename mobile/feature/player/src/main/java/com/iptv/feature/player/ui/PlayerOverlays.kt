package com.iptv.feature.player.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iptv.core.storage.entity.DownloadEntity
import com.iptv.core.storage.entity.DownloadStatus
import com.iptv.feature.player.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SeekBar(
    positionMs: Long,
    durationMs: Long,
    bufferedFraction: Float,
    scrubFraction: Float?,
    onScrub: (Float) -> Unit,
    onScrubFinished: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shownFraction = scrubFraction
        ?: if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val shownPosition = (shownFraction * durationMs).toLong()
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = formatDuration(shownPosition),
            color = Color.White,
            style = MaterialTheme.typography.labelMedium,
        )
        Slider(
            value = shownFraction,
            onValueChange = onScrub,
            onValueChangeFinished = { onScrubFinished(shownFraction) },
            colors = SliderDefaults.colors(thumbColor = PlayerCarmine),
            // Pista propia: fondo grafito, tramo bufferizado en gris y lo
            // reproducido en carmín (muestra la salud del stream).
            track = { sliderState ->
                val trackColor = PlayerGraphite
                val bufferedColor = PlayerMuted.copy(alpha = 0.35f)
                val playedColor = PlayerCarmine
                Canvas(Modifier.fillMaxWidth().height(3.dp)) {
                    val radius = CornerRadius(size.height / 2f)
                    drawRoundRect(trackColor, size = size, cornerRadius = radius)
                    drawRoundRect(
                        bufferedColor,
                        size = size.copy(width = size.width * bufferedFraction.coerceIn(0f, 1f)),
                        cornerRadius = radius,
                    )
                    drawRoundRect(
                        playedColor,
                        size = size.copy(width = size.width * sliderState.value.coerceIn(0f, 1f)),
                        cornerRadius = radius,
                    )
                }
            },
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
        )
        Text(
            text = formatDuration(durationMs),
            color = PlayerMuted,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

/** Botón redondo de entrada/salida de pantalla completa (esquina en horizontal). */
@Composable
internal fun FullscreenToggle(
    fullscreen: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(48.dp).clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.45f)),
    ) {
        Icon(
            imageVector = if (fullscreen) {
                Icons.Filled.FullscreenExit
            } else {
                Icons.Filled.Fullscreen
            },
            contentDescription = stringResource(
                if (fullscreen) R.string.player_exit_fullscreen else R.string.player_fullscreen,
            ),
            tint = Color.White,
        )
    }
}

@Composable
internal fun PlayerStatus(state: PlayerViewModel.UiState) {
    when {
        state.isCasting -> Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(PlayerCarmine))
            Spacer(Modifier.width(7.dp))
            Text(
                text = stringResource(
                    R.string.player_casting_to,
                    state.castDeviceName ?: stringResource(R.string.player_cast_device),
                ),
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        state.isLive -> Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(PlayerCarmine))
            Spacer(Modifier.width(7.dp))
            Text(
                text = stringResource(R.string.player_live),
                color = PlayerCarmine,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
            )
        }
        else -> Text(
            text = stringResource(R.string.player_on_demand),
            color = PlayerMuted,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
internal fun ErrorOverlay(
    message: String,
    actionText: String,
    onAction: () -> Unit,
    detail: String? = null,
    onOpenExternal: (() -> Unit)? = null,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.78f)).padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = PlayerGraphite,
            shape = RoundedCornerShape(18.dp),
            tonalElevation = 8.dp,
            modifier = Modifier.fillMaxWidth().widthIn(max = 460.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(10.dp, 42.dp).clip(CircleShape).background(PlayerCarmine))
                Spacer(Modifier.height(20.dp))
                Text(
                    text = stringResource(R.string.player_playback_interrupted),
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = message,
                    color = PlayerMuted,
                    style = MaterialTheme.typography.bodyLarge,
                )
                detail?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = it,
                        color = PlayerMuted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = onAction,
                    colors = ButtonDefaults.buttonColors(containerColor = PlayerCarmine, contentColor = Color.White),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Text(actionText, fontWeight = FontWeight.Bold)
                }
                if (onOpenExternal != null) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onOpenExternal,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        Text(stringResource(R.string.player_open_external))
                    }
                }
            }
        }
    }
}

/** Icono del botón de descarga según el estado de la fila `downloads`. */
@Composable
internal fun DownloadButtonContent(download: DownloadEntity?) {
    when (download?.status) {
        DownloadStatus.QUEUED,
        DownloadStatus.DOWNLOADING,
        -> {
            val pct = if (download.totalBytes > 0) {
                (download.downloadedBytes * 100 / download.totalBytes).toInt()
            } else {
                -1
            }
            Box(contentAlignment = Alignment.Center) {
                if (pct >= 0) {
                    CircularProgressIndicator(
                        progress = { pct / 100f },
                        modifier = Modifier.size(30.dp),
                        color = PlayerCarmine,
                        strokeWidth = 2.dp,
                    )
                    Text(
                        "$pct%",
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 8.sp,
                    )
                } else {
                    CircularProgressIndicator(
                        modifier = Modifier.size(30.dp),
                        color = PlayerCarmine,
                        strokeWidth = 2.dp,
                    )
                }
            }
        }
        DownloadStatus.DONE -> Icon(
            imageVector = Icons.Filled.DownloadDone,
            contentDescription = stringResource(R.string.player_downloaded),
            tint = PlayerCarmine,
        )
        DownloadStatus.FAILED -> Icon(
            imageVector = Icons.Filled.ErrorOutline,
            contentDescription = stringResource(R.string.player_download_failed),
            tint = Color.White,
        )
        else -> Icon(
            imageVector = Icons.Filled.Download,
            contentDescription = stringResource(R.string.player_download),
            tint = Color.White,
        )
    }
}

private fun formatDuration(ms: Long): String {
    val totalSeconds = (ms / 1_000).coerceAtLeast(0L)
    val hours = totalSeconds / 3_600
    val minutes = (totalSeconds % 3_600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format("%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%d:%02d", minutes, seconds)
    }
}
