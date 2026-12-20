package com.iptv.feature.tvlink.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iptv.core.common.tvlink.RemoteSession
import com.iptv.core.common.tvlink.RemoteSource
import com.iptv.core.designsystem.tv.tvFocusAffordance
import com.iptv.core.storage.entity.SourceEntity
import com.iptv.feature.tvlink.R

/**
 * Gestor de fuentes del host: lista con activa/recuento, alta M3U/Xtream con
 * progreso en vivo, resincronización, activar — y "sincronizar mi lista",
 * que empuja una a una las fuentes locales del móvil a la TV.
 */
@Composable
internal fun RemoteSourcesPanel(
    remote: RemoteSession,
    viewModel: TvLinkViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sources by remote.remoteSources.collectAsStateWithLifecycle()
    val op by remote.sourceOp.collectAsStateWithLifecycle()
    val localSources by viewModel.localSources.collectAsStateWithLifecycle()
    val syncing by viewModel.syncingSources.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }
    var showSyncPick by remember { mutableStateOf(false) }

    LaunchedEffect(remote) { remote.requestSources() }

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack, modifier = Modifier.tvFocusAffordance()) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.tvlink_back))
            }
            Spacer(Modifier.size(12.dp))
            Text(
                stringResource(R.string.tvlink_sources),
                style = MaterialTheme.typography.titleMedium,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val syncable = localSources.any { it.type != "M3U_FILE" }
            FilledTonalButton(
                onClick = { showSyncPick = true },
                enabled = !syncing && syncable,
                modifier = Modifier.tvFocusAffordance(),
            ) {
                if (syncing) {
                    CircularProgressIndicator(Modifier.size(16.dp))
                } else {
                    Icon(
                        Icons.Filled.Sync,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(Modifier.size(6.dp))
                Text(
                    stringResource(
                        if (syncing) R.string.tvlink_sources_syncing
                        else R.string.tvlink_sources_sync_mine,
                    ),
                )
            }
            FilledTonalButton(
                onClick = { showAdd = true },
                modifier = Modifier.tvFocusAffordance(),
            ) {
                Icon(
                    Icons.Filled.Add,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.tvlink_sources_add))
            }
        }

        op?.let { o ->
            Spacer(Modifier.height(10.dp))
            Card(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (o.running) {
                        CircularProgressIndicator(Modifier.size(18.dp))
                        Spacer(Modifier.size(10.dp))
                    }
                    Text(
                        when {
                            o.error != null -> stringResource(
                                R.string.tvlink_op_failed, sourceErrorText(o.error),
                            )
                            !o.running -> stringResource(R.string.tvlink_op_done)
                            o.count > 0 -> stringResource(R.string.tvlink_op_working, o.count)
                            else -> stringResource(R.string.tvlink_catalog_loading)
                        },
                        color = if (o.error != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(sources, key = { it.key }) { s ->
                RemoteSourceRow(
                    source = s,
                    onRefresh = { remote.refreshSource(s.key) },
                    onActivate = { remote.setActiveSource(s.key) },
                )
            }
            if (sources.isEmpty() && !syncing) {
                item {
                    Text(
                        stringResource(R.string.tvlink_sources_empty),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }
    }

    if (showAdd) {
        AddSourceDialog(
            onAddM3u = { name, url -> remote.addM3uSource(name, url); showAdd = false },
            onAddXtream = { name, server, user, pass ->
                remote.addXtreamSource(name, server, user, pass)
                showAdd = false
            },
            onDismiss = { showAdd = false },
        )
    }

    if (showSyncPick) {
        SyncSourcesDialog(
            sources = localSources,
            onSync = { picked ->
                viewModel.syncMySources(picked)
                showSyncPick = false
            },
            onDismiss = { showSyncPick = false },
        )
    }
}

/**
 * Selector de fuentes locales para "sincronizar mi lista": checkboxes con
 * todo marcado por defecto; los ficheros M3U del móvil se muestran
 * deshabilitados (su archivo no existe en la TV).
 */
@Composable
private fun SyncSourcesDialog(
    sources: List<SourceEntity>,
    onSync: (List<SourceEntity>) -> Unit,
    onDismiss: () -> Unit,
) {
    val syncable = sources.filter { it.type != "M3U_FILE" }
    var picked by remember { mutableStateOf(syncable.map { it.id }.toSet()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tvlink_sync_pick_title)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.tvlink_sync_pick_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                if (sources.isEmpty()) {
                    Text(
                        stringResource(R.string.tvlink_sync_none),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                sources.forEach { s ->
                    val enabled = s.type != "M3U_FILE"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (enabled) {
                                    Modifier
                                        .tvFocusAffordance()
                                        .clickable {
                                            picked = if (s.id in picked) {
                                                picked - s.id
                                            } else {
                                                picked + s.id
                                            }
                                        }
                                } else {
                                    Modifier
                                },
                            )
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = s.id in picked,
                            onCheckedChange = { on ->
                                picked = if (on) picked + s.id else picked - s.id
                            },
                            enabled = enabled,
                        )
                        Spacer(Modifier.size(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                s.name,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (enabled) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            Text(
                                if (enabled) {
                                    sourceTypeLabel(s.type)
                                } else {
                                    stringResource(R.string.tvlink_sync_local_file)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSync(sources.filter { it.id in picked }) },
                enabled = picked.isNotEmpty(),
                modifier = Modifier.tvFocusAffordance(),
            ) {
                Text(stringResource(R.string.tvlink_sync_send))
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
private fun RemoteSourceRow(
    source: RemoteSource,
    onRefresh: () -> Unit,
    onActivate: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(source.name, style = MaterialTheme.typography.bodyLarge)
                    if (source.active) {
                        Spacer(Modifier.size(8.dp))
                        Text(
                            stringResource(R.string.tvlink_sources_active),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Text(
                    listOfNotNull(
                        sourceTypeLabel(source.type),
                        source.detail,
                        stringResource(R.string.tvlink_sources_channels, source.channels),
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onRefresh,
                modifier = Modifier.tvFocusAffordance(shape = CircleShape),
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null)
            }
            if (!source.active) {
                TextButton(
                    onClick = onActivate,
                    modifier = Modifier.tvFocusAffordance(),
                ) {
                    Text(stringResource(R.string.tvlink_sources_set_active))
                }
            }
        }
    }
}

@Composable
private fun AddSourceDialog(
    onAddM3u: (String?, String) -> Unit,
    onAddXtream: (String?, String, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var xtream by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var server by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }

    val valid = if (xtream) {
        server.isNotBlank() && user.isNotBlank() && pass.isNotBlank()
    } else {
        url.isNotBlank()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tvlink_sources_add)) },
        text = {
            var passVisible by remember { mutableStateOf(false) }
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !xtream,
                        onClick = { xtream = false },
                        label = { Text(stringResource(R.string.tvlink_add_m3u)) },
                        modifier = Modifier.tvFocusAffordance(),
                    )
                    FilterChip(
                        selected = xtream,
                        onClick = { xtream = true },
                        label = { Text(stringResource(R.string.tvlink_add_xtream)) },
                        modifier = Modifier.tvFocusAffordance(),
                    )
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.tvlink_add_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (xtream) {
                    OutlinedTextField(
                        value = server,
                        onValueChange = { server = it },
                        label = { Text(stringResource(R.string.tvlink_add_server)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = user,
                        onValueChange = { user = it },
                        label = { Text(stringResource(R.string.tvlink_add_user)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = pass,
                        onValueChange = { pass = it },
                        label = { Text(stringResource(R.string.tvlink_add_pass)) },
                        singleLine = true,
                        visualTransformation = if (passVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(onClick = { passVisible = !passVisible }) {
                                Icon(
                                    if (passVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = stringResource(R.string.tvlink_cd_toggle_password),
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text(stringResource(R.string.tvlink_add_url)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (xtream) {
                        onAddXtream(
                            name.ifBlank { null },
                            server.trim(), user.trim(), pass.trim(),
                        )
                    } else {
                        onAddM3u(name.ifBlank { null }, url.trim())
                    }
                },
                enabled = valid,
                modifier = Modifier.tvFocusAffordance(),
            ) {
                Text(stringResource(R.string.tvlink_add_send))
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
private fun sourceTypeLabel(type: String): String = when (type) {
    "M3U_URL" -> stringResource(R.string.tvlink_source_type_m3u_url)
    "M3U_FILE" -> stringResource(R.string.tvlink_source_type_m3u_file)
    "XTREAM" -> stringResource(R.string.tvlink_source_type_xtream)
    else -> type
}

/** Clave de error del host ("invalid_url", "account_inactive:Paused"…) →
 *  recurso localizado del mando. */
@Composable
internal fun sourceErrorText(key: String?): String = when (key?.substringBefore(':')) {
    "invalid_url" -> stringResource(R.string.tvlink_error_invalid_url)
    "network" -> stringResource(R.string.tvlink_error_network)
    "invalid_credentials" -> stringResource(R.string.tvlink_error_invalid_credentials)
    "account_inactive" -> stringResource(R.string.tvlink_error_account_inactive)
    "empty_playlist" -> stringResource(R.string.tvlink_error_empty_playlist)
    "not_found" -> stringResource(R.string.tvlink_error_not_found)
    else -> stringResource(R.string.tvlink_error_unknown)
}
