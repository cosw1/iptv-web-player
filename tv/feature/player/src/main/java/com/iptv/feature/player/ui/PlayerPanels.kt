package com.iptv.feature.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iptv.core.designsystem.components.IptvAsyncImage
import com.iptv.core.storage.entity.ChannelEntity
import com.iptv.feature.player.R

/** Panel lateral con la lista de canales en directo; resalta el actual. */
@Composable
internal fun ChannelListPanel(
    channels: List<ChannelEntity>,
    currentId: Long?,
    onSelect: (Long) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val currentIndex = channels.indexOfFirst { it.id == currentId }
    LaunchedEffect(currentIndex) {
        if (currentIndex >= 0) listState.scrollToItem(currentIndex)
    }
    Surface(
        color = Color(0xF20F1014),
        modifier = Modifier.fillMaxHeight().width(340.dp),
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(vertical = 12.dp),
            modifier = Modifier.statusBarsPadding(),
        ) {
            items(channels, key = { it.id }) { channel ->
                val isCurrent = channel.id == currentId
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .background(if (isCurrent) PlayerCarmine.copy(alpha = 0.18f) else Color.Transparent)
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSelect(channel.id)
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(52.dp, 36.dp).clip(RoundedCornerShape(6.dp))
                            .background(PlayerGraphite),
                        contentAlignment = Alignment.Center,
                    ) {
                        IptvAsyncImage(
                            model = channel.logoUrl,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize().padding(3.dp),
                            animated = true,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = channel.name,
                        color = if (isCurrent) PlayerCarmine else Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/**
 * Pantalla mostrada mientras se emite: sustituye al vídeo (que va a la TV y
 * en el teléfono se ve negro) por el canal, el dispositivo de destino, el
 * volumen del receptor y la opción de devolver la reproducción al móvil.
 */
@Composable
internal fun CastBackdrop(
    state: PlayerViewModel.UiState,
    volume: Float,
    muted: Boolean,
    onVolumeChange: (Float) -> Unit,
    onMuteToggle: () -> Unit,
    onStopCasting: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.background(
            Brush.verticalGradient(listOf(Color(0xFF14161C), Color(0xFF0A0B0F))),
        ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 32.dp).widthIn(max = 460.dp),
        ) {
            Box(
                Modifier.size(96.dp).clip(RoundedCornerShape(16.dp))
                    .background(PlayerGraphite),
                contentAlignment = Alignment.Center,
            ) {
                if (state.channel?.logoUrl.isNullOrBlank()) {
                    Icon(
                        imageVector = Icons.Filled.Cast,
                        contentDescription = null,
                        tint = PlayerCarmine,
                        modifier = Modifier.size(40.dp),
                    )
                } else {
                    IptvAsyncImage(
                        model = state.channel?.logoUrl,
                        contentDescription = state.channel?.name,
                        modifier = Modifier.fillMaxSize().padding(10.dp),
                        animated = true,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = state.channel?.name.orEmpty(),
                color = Color.White,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Cast,
                    contentDescription = null,
                    tint = PlayerCarmine,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(
                        R.string.player_casting_to,
                        state.castDeviceName ?: stringResource(R.string.player_cast_device),
                    ),
                    color = PlayerMuted,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(22.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                IconButton(onClick = onMuteToggle) {
                    Icon(
                        imageVector = if (muted) {
                            Icons.AutoMirrored.Filled.VolumeOff
                        } else {
                            Icons.AutoMirrored.Filled.VolumeUp
                        },
                        contentDescription = stringResource(
                            if (muted) R.string.player_cast_unmute else R.string.player_cast_mute,
                        ),
                        tint = Color.White,
                    )
                }
                Slider(
                    value = if (muted) 0f else volume,
                    onValueChange = onVolumeChange,
                    colors = SliderDefaults.colors(
                        thumbColor = PlayerCarmine,
                        activeTrackColor = PlayerCarmine,
                        inactiveTrackColor = PlayerGraphite,
                    ),
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.player_cast_volume),
                color = PlayerMuted,
                style = MaterialTheme.typography.labelSmall,
            )
            Spacer(Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.player_cast_hint),
                color = PlayerMuted,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
            OutlinedButton(
                onClick = onStopCasting,
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(stringResource(R.string.player_return_to_mobile))
            }
        }
    }
}
