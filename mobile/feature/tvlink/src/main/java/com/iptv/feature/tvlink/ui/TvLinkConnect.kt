package com.iptv.feature.tvlink.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.iptv.core.common.tvlink.LinkFailure
import com.iptv.core.common.tvlink.PairedTv
import com.iptv.core.common.tvlink.TvLinkConnection
import com.iptv.core.common.tvlink.TvLinkConnectionState
import com.iptv.core.designsystem.tv.TvTextField
import com.iptv.core.designsystem.tv.tvFocusAffordance
import com.iptv.feature.tvlink.R
import com.iptv.feature.tvlink.wire.LINK_PORT_FALLBACK

// -- Estado de conexión, emparejado y diálogos del mando ------------------------

@Composable
internal fun ConnectionStateCard(
    connection: TvLinkConnectionState,
    onCancel: (() -> Unit)? = null,
) {
    val text = when (connection.state) {
        TvLinkConnection.DISCONNECTED -> stringResource(R.string.tvlink_scanning)
        TvLinkConnection.CONNECTING -> stringResource(R.string.tvlink_connecting)
        TvLinkConnection.PIN_REQUIRED -> stringResource(
            if (connection.failure == LinkFailure.PIN_WRONG) {
                R.string.tvlink_wrong_pin
            } else {
                R.string.tvlink_enter_pin_hint
            },
        )
        TvLinkConnection.CONNECTED -> return
        TvLinkConnection.FAILED -> stringResource(
            when (connection.failure) {
                LinkFailure.VERSION -> R.string.tvlink_fail_version
                LinkFailure.PIN_WRONG -> R.string.tvlink_fail_rejected
                else -> R.string.tvlink_fail_unreachable
            },
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (connection.state == TvLinkConnection.CONNECTING ||
            connection.state == TvLinkConnection.DISCONNECTED
        ) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(Modifier.size(10.dp))
        }
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        if (onCancel != null &&
            (connection.state == TvLinkConnection.CONNECTING ||
                connection.state == TvLinkConnection.PIN_REQUIRED)
        ) {
            TextButton(
                onClick = onCancel,
                modifier = Modifier.tvFocusAffordance(),
            ) {
                Text(stringResource(R.string.tvlink_cancel_connect))
            }
        }
    }
}

@Composable
internal fun PinEntry(onSubmit: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TvTextField(
            value = pin,
            onValueChange = { if (it.length <= 6) pin = it.filter(Char::isDigit) },
            label = stringResource(R.string.tvlink_pin_field),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.size(10.dp))
        Button(
            onClick = { onSubmit(pin) },
            enabled = pin.length == 6,
            modifier = Modifier.tvFocusAffordance(),
        ) {
            Text(stringResource(R.string.tvlink_pair))
        }
    }
}

@Composable
internal fun DeviceRow(
    name: String,
    subtitle: String,
    onClick: () -> Unit,
    isPaired: Boolean = false,
    onUnpair: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusAffordance()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Tv, contentDescription = null)
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            Text(
                if (isPaired) {
                    "$subtitle · ${stringResource(R.string.tvlink_paired_online)}"
                } else {
                    subtitle
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (isPaired) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        if (onUnpair != null) {
            IconButton(
                onClick = onUnpair,
                modifier = Modifier.tvFocusAffordance(),
            ) {
                Icon(
                    Icons.Filled.LinkOff,
                    contentDescription = stringResource(R.string.tvlink_revoke),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
internal fun PairedRow(tv: PairedTv, onClick: () -> Unit, onUnpair: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusAffordance()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Filled.Tv,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(tv.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(R.string.tvlink_paired_offline),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(
            onClick = onUnpair,
            modifier = Modifier.tvFocusAffordance(),
        ) {
            Text(stringResource(R.string.tvlink_revoke))
        }
    }
}

@Composable
internal fun ManualDialog(onConnect: (String, Int) -> Unit, onDismiss: () -> Unit) {
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf(LINK_PORT_FALLBACK.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tvlink_manual)) },
        text = {
            Column {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text(stringResource(R.string.tvlink_manual_host)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = port,
                    onValueChange = { port = it.filter(Char::isDigit).take(5) },
                    label = { Text(stringResource(R.string.tvlink_manual_port)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConnect(host, port.toIntOrNull() ?: 0) },
                enabled = host.isNotBlank() && (port.toIntOrNull() ?: 0) > 0,
                modifier = Modifier.tvFocusAffordance(),
            ) {
                Text(stringResource(R.string.tvlink_connect))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.tvFocusAffordance()) {
                Text(stringResource(R.string.tvlink_cancel))
            }
        },
    )
}

@Composable
internal fun SleepTimerDialog(onSelect: (Int?) -> Unit, onDismiss: () -> Unit) {
    val options = listOf(15, 30, 45, 60, 90)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tvlink_sleep)) },
        text = {
            Column {
                options.forEach { minutes ->
                    Text(
                        stringResource(R.string.tvlink_sleep_minutes, minutes),
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusAffordance()
                            .clickable { onSelect(minutes) }
                            .padding(vertical = 12.dp),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                HorizontalDivider()
                Text(
                    stringResource(R.string.tvlink_sleep_off),
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusAffordance()
                        .clickable { onSelect(null) }
                        .padding(vertical = 12.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.tvFocusAffordance()) {
                Text(stringResource(R.string.tvlink_cancel))
            }
        },
    )
}
