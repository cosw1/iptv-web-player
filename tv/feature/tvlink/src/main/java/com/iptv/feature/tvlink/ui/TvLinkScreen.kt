package com.iptv.feature.tvlink.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.SendToMobile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iptv.core.common.tvlink.TvLinkConnection
import com.iptv.core.designsystem.components.ConfirmDeleteDialog
import com.iptv.core.designsystem.tv.LocalIsTv
import com.iptv.core.designsystem.tv.tvFocusAffordance
import com.iptv.core.designsystem.tv.tvSafeArea
import com.iptv.feature.tvlink.R

/**
 * Pantalla única de vinculación: el mismo composable sirve de host (la TV
 * enseña el PIN y sus clientes) y de mando (el móvil descubre, empareja y
 * controla). Las secciones se reordenan según el dispositivo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TvLinkScreen(
    onBack: () -> Unit,
    onPlayLocal: (Long) -> Unit,
    viewModel: TvLinkViewModel = hiltViewModel(),
) {
    val host by viewModel.hostStatus.collectAsStateWithLifecycle()
    val discovered by viewModel.discovered.collectAsStateWithLifecycle()
    val paired by viewModel.pairedTvs.collectAsStateWithLifecycle()
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val remote by viewModel.remote.collectAsStateWithLifecycle()
    val localNow by viewModel.localNowPlaying.collectAsStateWithLifecycle()

    var showManual by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showInstallOnTv by remember { mutableStateOf(false) }
    val context = LocalContext.current
    // "Instalar en más dispositivos" sólo existe si la ficha de Play
    // está publicada: en builds sideload el acceso no se muestra.
    val installedFromPlay = remember { isInstalledFromPlay(context) }
    // Subpaneles del mando: catálogo y fuentes del host ocupan toda la vista.
    var panel by remember { mutableStateOf(LinkPanel.NONE) }
    var confirmUnpair by remember { mutableStateOf<Pair<String, String>?>(null) }
    var confirmRevoke by remember { mutableStateOf<Pair<String, String>?>(null) }
    LaunchedEffect(connection.state) {
        if (connection.state != TvLinkConnection.CONNECTED) panel = LinkPanel.NONE
    }
    BackHandler(enabled = panel != LinkPanel.NONE) {
        panel = LinkPanel.NONE
    }

    // Tras un handoff TV→aquí la sesión local ya reproduce: a la pantalla.
    LaunchedEffect(Unit) {
        viewModel.handoffApplied.collect(onPlayLocal)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tvlink_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.tvFocusAffordance(shape = CircleShape),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
            )
        },
    ) { padding ->
        val isTv = LocalIsTv.current

        // En la TV el caso de uso habitual es "sacar el PIN de vinculación";
        // en el móvil es "encontrar y controlar la TV". La sección útil va
        // primero en cada factor.
        fun LazyListScope.remoteSection() {
            item {
                Text(
                    stringResource(R.string.tvlink_remote_section),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            when (connection.state) {
                TvLinkConnection.CONNECTED -> item {
                    RemotePanel(
                        viewModel = viewModel,
                        deviceName = connection.deviceName.orEmpty(),
                        hasLocalContent = localNow != null,
                        onDisconnect = viewModel::disconnect,
                        onSleepTimer = { showSleep = true },
                        onOpenPanel = { panel = it },
                    )
                }
                else -> {
                    item {
                        ConnectionStateCard(
                            connection = connection,
                            onCancel = viewModel::disconnect,
                        )
                    }
                    if (connection.state == TvLinkConnection.PIN_REQUIRED) {
                        item { PinEntry(onSubmit = viewModel::submitPin) }
                    }
                    items(discovered, key = { it.id }) { tv ->
                        val isPaired = paired.any { it.id == tv.id }
                        DeviceRow(
                            name = tv.name,
                            subtitle = "${tv.host}:${tv.port}",
                            onClick = { viewModel.connect(tv) },
                            isPaired = isPaired,
                            onUnpair = if (isPaired) {
                                { confirmUnpair = tv.id to tv.name }
                            } else {
                                null
                            },
                        )
                    }
                    items(
                        paired.filter { known -> discovered.none { it.id == known.id } },
                        key = { "paired-${it.id}" },
                    ) { tv ->
                        PairedRow(
                            tv = tv,
                            onClick = { viewModel.connect(tv) },
                            onUnpair = { confirmUnpair = tv.id to tv.name },
                        )
                    }
                    item {
                        TextButton(
                            onClick = { showManual = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusAffordance(),
                        ) {
                            Text(stringResource(R.string.tvlink_manual))
                        }
                    }
                    if (!isTv && installedFromPlay) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .tvFocusAffordance()
                                    .clickable { showInstallOnTv = true }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.AutoMirrored.Filled.SendToMobile, contentDescription = null)
                                Spacer(Modifier.size(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        stringResource(R.string.tvlink_install_on_tv),
                                        style = MaterialTheme.typography.bodyLarge,
                                    )
                                    Text(
                                        stringResource(R.string.tvlink_install_on_tv_sub),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        fun LazyListScope.hostSection() {
            item {
                Text(
                    stringResource(R.string.tvlink_host_section),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusAffordance(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.tvlink_host_enable),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            stringResource(
                                when {
                                    !host.enabled -> R.string.tvlink_host_off_sub
                                    host.running -> R.string.tvlink_host_on_sub
                                    else -> R.string.tvlink_host_error_sub
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = host.enabled, onCheckedChange = viewModel::setHostEnabled)
                }
            }
            if (host.enabled && host.running) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            val ip = host.hostIp
                            if (!ip.isNullOrBlank()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        stringResource(R.string.tvlink_host_address, ip, host.port),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    IconButton(
                                        onClick = { copyHostAddress(context, ip, host.port) },
                                        modifier = Modifier
                                            .size(32.dp)
                                            .tvFocusAffordance(shape = CircleShape),
                                    ) {
                                        Icon(
                                            Icons.Filled.ContentCopy,
                                            contentDescription = stringResource(R.string.tvlink_copy_address),
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    stringResource(R.string.tvlink_port_sub, host.port),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        FilledTonalButton(
                            onClick = viewModel::showPin,
                            modifier = Modifier.tvFocusAffordance(),
                        ) {
                            Text(stringResource(R.string.tvlink_show_pin))
                        }
                    }
                }
                host.clients.forEach { client ->
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = if (client.connected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            Spacer(Modifier.size(12.dp))
                            Text(client.name, Modifier.weight(1f))
                            TextButton(
                                onClick = { confirmRevoke = client.id to client.name },
                                modifier = Modifier.tvFocusAffordance(),
                            ) {
                                Text(stringResource(R.string.tvlink_revoke))
                            }
                        }
                    }
                }
            }
        }

        val remoteNow = remote
        when {
            panel == LinkPanel.CATALOG && remoteNow != null -> RemoteCatalogPanel(
                remote = remoteNow,
                onBack = { panel = LinkPanel.NONE },
                modifier = Modifier.padding(padding),
            )
            panel == LinkPanel.SOURCES && remoteNow != null -> RemoteSourcesPanel(
                remote = remoteNow,
                viewModel = viewModel,
                onBack = { panel = LinkPanel.NONE },
                modifier = Modifier.padding(padding),
            )
            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .then(if (isTv) Modifier.tvSafeArea() else Modifier),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (isTv) {
                    hostSection()
                    item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
                    remoteSection()
                } else {
                    remoteSection()
                    item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
                    hostSection()
                }
            }
        }
    }

    if (showManual) {
        ManualDialog(
            onConnect = { host_, port -> viewModel.connectManual(host_, port); showManual = false },
            onDismiss = { showManual = false },
        )
    }

    if (showInstallOnTv) {
        AlertDialog(
            onDismissRequest = { showInstallOnTv = false },
            title = { Text(stringResource(R.string.tvlink_install_title)) },
            text = { Text(stringResource(R.string.tvlink_install_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showInstallOnTv = false
                        openPlayListing(context)
                    },
                    modifier = Modifier.tvFocusAffordance(),
                ) {
                    Text(stringResource(R.string.tvlink_install_open_play))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showInstallOnTv = false },
                    modifier = Modifier.tvFocusAffordance(),
                ) {
                    Text(stringResource(R.string.tvlink_cancel))
                }
            },
        )
    }

    // PIN de vinculación en modal opaco: imposible de pasar por alto en la
    // TV y con fondo oscurecido detrás (antes era texto suelto en la lista).
    host.pairingPin?.let { pin ->
        AlertDialog(
            onDismissRequest = viewModel::hidePin,
            title = { Text(stringResource(R.string.tvlink_show_pin)) },
            text = {
                Column {
                    Text(
                        stringResource(R.string.tvlink_pin_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    host.hostIp?.takeIf { it.isNotBlank() }?.let { ip ->
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.tvlink_host_address, ip, host.port),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            IconButton(
                                onClick = { copyHostAddress(context, ip, host.port) },
                                modifier = Modifier
                                    .size(32.dp)
                                    .tvFocusAffordance(shape = CircleShape),
                            ) {
                                Icon(
                                    Icons.Filled.ContentCopy,
                                    contentDescription = stringResource(R.string.tvlink_copy_address),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        pin,
                        style = MaterialTheme.typography.displayMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::hidePin,
                    modifier = Modifier.tvFocusAffordance(),
                ) {
                    Text(stringResource(R.string.tvlink_pin_hide))
                }
            },
        )
    }

    val remoteSession = remote
    if (showSleep && remoteSession != null) {
        SleepTimerDialog(
            onSelect = { remoteSession.setSleepTimer(it); showSleep = false },
            onDismiss = { showSleep = false },
        )
    }

    confirmUnpair?.let { (id, name) ->
        ConfirmDeleteDialog(
            title = stringResource(R.string.tvlink_unpair_title),
            text = stringResource(R.string.tvlink_unpair_confirm, name),
            confirmLabel = stringResource(R.string.tvlink_revoke),
            onConfirm = {
                confirmUnpair = null
                viewModel.unpair(id)
            },
            onDismiss = { confirmUnpair = null },
        )
    }

    confirmRevoke?.let { (id, name) ->
        ConfirmDeleteDialog(
            title = stringResource(R.string.tvlink_revoke_title),
            text = stringResource(R.string.tvlink_revoke_confirm, name),
            confirmLabel = stringResource(R.string.tvlink_revoke),
            onConfirm = {
                confirmRevoke = null
                viewModel.revoke(id)
            },
            onDismiss = { confirmRevoke = null },
        )
    }
}

private fun copyHostAddress(context: Context, ip: String, port: Int) {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return
    cm.setPrimaryClip(ClipData.newPlainText("TV Link", "$ip:$port"))
    Toast.makeText(context, R.string.tvlink_address_copied, Toast.LENGTH_SHORT).show()
}

/** ¿Llegó la app por Play? Es la señal de que la ficha existe y el
 *  flujo "Instalar en más dispositivos" puede funcionar. */
private fun isInstalledFromPlay(context: Context): Boolean {
    val installer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        runCatching {
            context.packageManager
                .getInstallSourceInfo(context.packageName)
                .installingPackageName
        }.getOrNull()
    } else {
        @Suppress("DEPRECATION")
        context.packageManager.getInstallerPackageName(context.packageName)
    }
    return installer == "com.android.vending"
}

/** Abre la ficha de Play; sin la app de Play se cae al navegador. */
private fun openPlayListing(context: Context) {
    val details = "details?id=${context.packageName}"
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("market://$details")),
        )
    }.onFailure {
        runCatching {
            context.startActivity(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/$details"),
                ),
            )
        }
    }
}
