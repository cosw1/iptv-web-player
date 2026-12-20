package com.iptv.feature.source.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.iptv.core.common.prefs.AppPreferences
import com.iptv.core.designsystem.tv.tvFocusAffordance
import com.iptv.core.storage.entity.SourceTypes
import com.iptv.feature.source.R
import java.text.DateFormat
import java.util.Date

@Composable
internal fun bufferProfileLabel(profile: String): String = stringResource(
    when (profile) {
        AppPreferences.BUFFER_LOW -> R.string.settings_buffer_low
        AppPreferences.BUFFER_HIGH -> R.string.settings_buffer_high
        else -> R.string.settings_buffer_auto
    },
)

@Composable
internal fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        // El hijo enfocable es el Switch: hasFocus lo ilumina en TV.
        modifier = Modifier.fillMaxWidth().tvFocusAffordance(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
internal fun AboutRow(label: String, value: String? = null, onClick: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.tvFocusAffordance().clickable(onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (value != null) {
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (onClick != null) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun SourceCard(
    row: SourcesViewModel.SourceRow,
    refreshing: Boolean,
    onActivate: () -> Unit,
    onRefresh: () -> Unit,
    onDelete: () -> Unit,
) {
    val source = row.source
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusAffordance()
            .clickable(onClick = onActivate),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = stringResource(
                    if (source.isActive) R.string.sources_active else R.string.sources_inactive
                ),
                tint = if (source.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(source.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = listOfNotNull(
                        typeLabel(source.type),
                        stringResource(R.string.sources_channels, row.channelCount),
                        lastSyncLabel(source.lastSyncAt),
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (refreshing) {
                CircularProgressIndicator(Modifier.size(24.dp).semantics { contentDescription = "" })
            } else {
                IconButton(onClick = onRefresh, modifier = Modifier.tvFocusAffordance(CircleShape)) {
                    Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.sources_refresh))
                }
            }
            IconButton(onClick = onDelete, modifier = Modifier.tvFocusAffordance(CircleShape)) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.sources_delete))
            }
        }
    }
}

@Composable
private fun typeLabel(type: String): String = when (type) {
    SourceTypes.M3U_URL, SourceTypes.M3U_FILE -> stringResource(R.string.sources_type_m3u)
    SourceTypes.XTREAM -> stringResource(R.string.sources_type_xtream)
    else -> type
}

@Composable
private fun lastSyncLabel(timestamp: Long?): String =
    if (timestamp == null) {
        stringResource(R.string.sources_last_sync_never)
    } else {
        stringResource(
            R.string.sources_last_sync,
            DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(timestamp)),
        )
    }
