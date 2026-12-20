package com.iptv.feature.player.tv

import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iptv.core.designsystem.components.IptvAsyncImage
import com.iptv.core.designsystem.tv.tvFocusable
import com.iptv.core.designsystem.tv.tvSafeArea
import com.iptv.core.storage.entity.ChannelEntity
import com.iptv.feature.player.R
import kotlinx.coroutines.delay

private const val SEEK_STEP_MS = 10_000L
private const val SCRUB_COMMIT_MS = 700L

/**
 * Barra de transporte de TV: botones enfocables navegables con las
 * flechas del mando. Al abrirse el foco cae en play/pausa. Los gestos de
 * la versión táctil (swipe de volumen, doble-tap) no existen aquí — el
 * volumen lo gestiona el propio televisor vía CEC.
 *
 * En contenido bajo demanda la barra remata con una línea temporal: al
 * enfocarla las flechas IZQ/DER mueven la posición prevista en saltos de
 * 10 s y el seek se confirma al soltar (700 ms sin pulsar), con OK o al
 * perder el foco — así un salto largo no encadena un buffering por salto.
 */
@Composable
fun TvControlsOverlay(
    channel: ChannelEntity?,
    isLive: Boolean,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    bufferedFraction: Float,
    onTogglePlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    onOpenRail: () -> Unit,
    onOpenTracks: () -> Unit,
    onOpenMenu: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playPauseFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) { playPauseFocus.requestFocus() }

    Surface(
        color = Color.Black.copy(alpha = 0.85f),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.tvSafeArea().padding(bottom = 10.dp),
        ) {
            // Identidad del canal en reproducción.
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (channel?.logoUrl != null) {
                    IptvAsyncImage(
                        model = channel.logoUrl,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)),
                    )
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = channel?.name.orEmpty(),
                        color = Color.White,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(
                            if (isLive) R.string.player_live else R.string.player_on_demand,
                        ),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Spacer(Modifier.size(10.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvControlButton(
                    icon = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = stringResource(
                        if (isPlaying) R.string.player_pause else R.string.player_play,
                    ),
                    onClick = onTogglePlayPause,
                    modifier = Modifier.focusRequester(playPauseFocus),
                )
                if (!isLive) {
                    TvControlButton(
                        icon = Icons.Filled.Replay10,
                        contentDescription = stringResource(R.string.player_seek_back),
                        onClick = { onSeek(-SEEK_STEP_MS) },
                    )
                    TvControlButton(
                        icon = Icons.Filled.Forward10,
                        contentDescription = stringResource(R.string.player_seek_forward),
                        onClick = { onSeek(SEEK_STEP_MS) },
                    )
                }
                TvControlButton(
                    icon = Icons.Filled.Subtitles,
                    contentDescription = stringResource(R.string.player_tracks),
                    onClick = onOpenTracks,
                )
                TvControlButton(
                    icon = Icons.AutoMirrored.Filled.List,
                    contentDescription = stringResource(R.string.player_channel_list),
                    onClick = onOpenRail,
                )
                TvControlButton(
                    icon = Icons.Filled.Star,
                    contentDescription = stringResource(
                        if (channel?.isFavorite == true) {
                            R.string.player_favorite_remove
                        } else {
                            R.string.player_favorite_add
                        },
                    ),
                    tint = if (channel?.isFavorite == true) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        Color.White
                    },
                    onClick = onToggleFavorite,
                )
                // El menú (guía, aspecto, temporizador…) también abre con la
                // tecla MENU, pero muchos mandos Android TV no la tienen.
                TvControlButton(
                    icon = Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.player_more),
                    onClick = onOpenMenu,
                )
            }

            // Línea temporal (sólo VOD): última fila para que el foco no
            // se escape hacia el sumidero invisible de la pantalla.
            if (!isLive && durationMs > 0) {
                Spacer(Modifier.size(6.dp))
                TvSeekRow(
                    positionMs = positionMs,
                    durationMs = durationMs,
                    bufferedFraction = bufferedFraction,
                    onSeekTo = onSeekTo,
                )
            }
        }
    }
}

/**
 * Línea temporal enfocable: IZQ/DER ajustan la posición prevista sin
 * emitir seeks por pulsación; el seek real sale al confirmar con OK, al
 * perder el foco o tras [SCRUB_COMMIT_MS] sin pulsar.
 */
@Composable
private fun TvSeekRow(
    positionMs: Long,
    durationMs: Long,
    bufferedFraction: Float,
    onSeekTo: (Long) -> Unit,
) {
    var pendingMs by remember { mutableStateOf<Long?>(null) }

    // Debounce: cada flecha reinicia la espera; al soltar se emite un
    // único seek a la posición prevista.
    LaunchedEffect(pendingMs) {
        val target = pendingMs ?: return@LaunchedEffect
        delay(SCRUB_COMMIT_MS)
        onSeekTo(target)
        pendingMs = null
    }

    fun commitPending() {
        pendingMs?.let(onSeekTo)
        pendingMs = null
    }

    val shownMs = pendingMs ?: positionMs
    val playedFraction = (shownMs.toFloat() / durationMs).coerceIn(0f, 1f)
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val bufferedColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    val playedColor = MaterialTheme.colorScheme.primary

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { if (!it.hasFocus) commitPending() }
            .onPreviewKeyEvent { event ->
                val code = event.nativeKeyEvent.keyCode
                when {
                    event.type == KeyEventType.KeyDown &&
                        (code == KeyEvent.KEYCODE_DPAD_LEFT ||
                            code == KeyEvent.KEYCODE_DPAD_RIGHT) -> {
                        val base = pendingMs ?: positionMs
                        val delta = if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
                            -SEEK_STEP_MS
                        } else {
                            SEEK_STEP_MS
                        }
                        pendingMs = (base + delta).coerceIn(0L, durationMs)
                        true
                    }
                    // Las teclas ya consumidas en DOWN no deben llegar en UP
                    // al sistema de foco (movería el foco tras el salto).
                    event.type == KeyEventType.KeyUp &&
                        (code == KeyEvent.KEYCODE_DPAD_LEFT ||
                            code == KeyEvent.KEYCODE_DPAD_RIGHT) -> true
                    else -> false
                }
            }
            .tvFocusable(
                shape = RoundedCornerShape(8.dp),
                focusedScale = 1.02f,
                onClick = ::commitPending,
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Text(
            text = formatDurationMs(shownMs),
            color = if (pendingMs != null) playedColor else Color.White,
            style = MaterialTheme.typography.labelMedium,
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp)
                .height(12.dp),
        ) {
            val radius = CornerRadius(size.height / 2f)
            drawRoundRect(trackColor, size = size, cornerRadius = radius)
            drawRoundRect(
                bufferedColor,
                size = size.copy(width = size.width * bufferedFraction.coerceIn(0f, 1f)),
                cornerRadius = radius,
            )
            drawRoundRect(
                playedColor,
                size = size.copy(width = size.width * playedFraction),
                cornerRadius = radius,
            )
            drawCircle(
                color = playedColor,
                radius = size.height / 2f,
                center = Offset(x = size.width * playedFraction, y = size.height / 2f),
            )
        }
        Text(
            text = formatDurationMs(durationMs),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
private fun TvControlButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
) {
    Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .size(56.dp)
            .clip(CircleShape)
            .tvFocusable(shape = CircleShape, onClick = onClick)
            .padding(14.dp),
    )
}

private fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1_000).coerceAtLeast(0L)
    val h = totalSec / 3_600
    val m = (totalSec % 3_600) / 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
