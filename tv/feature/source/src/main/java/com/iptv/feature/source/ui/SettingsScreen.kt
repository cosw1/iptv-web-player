package com.iptv.feature.source.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iptv.core.common.prefs.AppPreferences
import com.iptv.core.common.text.formatBytes
import com.iptv.core.designsystem.components.ConfirmDeleteDialog
import com.iptv.core.designsystem.tv.LocalIsTv
import com.iptv.core.designsystem.tv.tvFocusAffordance
import com.iptv.core.designsystem.tv.tvSafeArea
import com.iptv.feature.source.R

/**
 * Pestaña Ajustes: fuentes, opciones (refresco automático y control
 * parental con PIN) y Acerca de (versión, licencias, privacidad).
 */
@Composable
fun SettingsScreen(
    appVersion: String,
    onAddSource: () -> Unit,
    onShowTutorial: () -> Unit,
    onLinkedDevices: (() -> Unit)? = null,
    sourcesViewModel: SourcesViewModel = hiltViewModel(),
    settingsViewModel: SettingsViewModel = hiltViewModel(),
) {
    val sourcesState by sourcesViewModel.uiState.collectAsStateWithLifecycle()
    val settings by settingsViewModel.uiState.collectAsStateWithLifecycle()
    val downloadsUi by settingsViewModel.downloadsUi.collectAsStateWithLifecycle()
    var showLicenses by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }
    var showDownloads by remember { mutableStateOf(false) }
    var showBufferDialog by remember { mutableStateOf(false) }
    val isTv = LocalIsTv.current

    // Surface y no sólo Modifier.background: además del fondo opaco fija el
    // color de contenido, así los Text sin color explícito no dependen del
    // host — en TV el contenido no va dentro de Scaffold y LocalContentColor
    // llegaba en negro (texto negro sobre fondo negro).
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .then(if (isTv) Modifier.tvSafeArea() else Modifier),
    ) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(
                stringResource(R.string.sources_title),
                style = MaterialTheme.typography.titleMedium,
            )
        }

        if (sourcesState.rows.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.sources_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(sourcesState.rows, key = { it.source.id }) { row ->
                SourceCard(
                    row = row,
                    refreshing = row.source.id in sourcesState.refreshingIds,
                    onActivate = { sourcesViewModel.setActive(row.source.id) },
                    onRefresh = { sourcesViewModel.refresh(row.source) },
                    onDelete = { sourcesViewModel.requestDelete(row.source) },
                )
            }
        }

        sourcesState.noticeRes?.let { res ->
            item {
                val sections = mutableListOf<String>()
                for (sectionRes in sourcesState.noticeSections) sections += stringResource(sectionRes)
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Row(
                        modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (sections.isEmpty()) {
                                stringResource(res)
                            } else {
                                stringResource(res, sections.joinToString(", "))
                            },
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = sourcesViewModel::dismissNotice) {
                            Text(stringResource(R.string.pin_accept))
                        }
                    }
                }
            }
        }

        item {
            Button(
                onClick = onAddSource,
                modifier = Modifier.fillMaxWidth().tvFocusAffordance(),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.sources_add))
            }
        }

        item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }

        item {
            Text(
                stringResource(R.string.settings_options_title),
                style = MaterialTheme.typography.titleMedium,
            )
        }

        item {
            SwitchRow(
                title = stringResource(R.string.settings_auto_refresh),
                subtitle = stringResource(R.string.settings_auto_refresh_sub),
                checked = settings.autoRefresh,
                onCheckedChange = settingsViewModel::setAutoRefresh,
            )
        }

        item {
            SwitchRow(
                title = stringResource(R.string.settings_wifi_only),
                subtitle = stringResource(R.string.settings_wifi_only_sub),
                checked = settings.wifiOnly,
                enabled = settings.autoRefresh,
                onCheckedChange = settingsViewModel::setWifiOnly,
            )
        }

        item {
            SwitchRow(
                title = stringResource(R.string.settings_downloads_wifi_only),
                subtitle = stringResource(R.string.settings_downloads_wifi_only_sub),
                checked = settings.downloadsWifiOnly,
                onCheckedChange = settingsViewModel::setDownloadsWifiOnly,
            )
        }

        item {
            SwitchRow(
                title = stringResource(R.string.settings_crash_reporting),
                subtitle = stringResource(R.string.settings_crash_reporting_sub),
                checked = settings.crashReporting,
                onCheckedChange = settingsViewModel::setCrashReporting,
            )
        }

        if (settings.categories.isNotEmpty() || settings.hiddenChannels.isNotEmpty()) {
            item {
                TextButton(
                    onClick = settingsViewModel::onManageCategoriesClick,
                    modifier = Modifier.fillMaxWidth().tvFocusAffordance(),
                ) {
                    Icon(Icons.Filled.Lock, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.settings_categories_manage))
                }
            }
        }

        item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }

        item {
            Text(
                stringResource(R.string.settings_playback_title),
                style = MaterialTheme.typography.titleMedium,
            )
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .tvFocusAffordance()
                    .clickable { showBufferDialog = true }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.settings_buffer_size),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        bufferProfileLabel(settings.bufferProfile),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            SwitchRow(
                title = stringResource(R.string.settings_reconnect_continuous),
                subtitle = stringResource(R.string.settings_reconnect_continuous_sub),
                checked = settings.liveReconnectContinuous,
                onCheckedChange = settingsViewModel::setLiveReconnectContinuous,
            )
        }

        if (onLinkedDevices != null) {
            item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }

            item {
                Text(
                    stringResource(R.string.settings_devices_title),
                    style = MaterialTheme.typography.titleMedium,
                )
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusAffordance()
                        .clickable { onLinkedDevices() }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.settings_linked_devices),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            stringResource(R.string.settings_linked_devices_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }

        item {
            Text(
                stringResource(R.string.settings_downloads_title),
                style = MaterialTheme.typography.titleMedium,
            )
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .tvFocusAffordance()
                    .clickable { showDownloads = true }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.settings_downloads_manage),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        stringResource(
                            R.string.settings_downloads_storage_sub,
                            downloadsUi.items.size,
                            formatBytes(downloadsUi.usedBytes),
                            formatBytes(downloadsUi.freeBytes),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }

        item {
            Text(
                stringResource(R.string.settings_parental_title),
                style = MaterialTheme.typography.titleMedium,
            )
        }

        item {
            SwitchRow(
                title = stringResource(R.string.settings_parental),
                subtitle = stringResource(
                    if (settings.parentalEnabled) {
                        R.string.settings_parental_on_sub
                    } else {
                        R.string.settings_parental_off_sub
                    },
                ),
                checked = settings.parentalEnabled,
                onCheckedChange = { settingsViewModel.onParentalToggleClick() },
            )
        }

        item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }

        item {
            Text(
                stringResource(R.string.settings_about_title),
                style = MaterialTheme.typography.titleMedium,
            )
        }

        item {
            AboutRow(
                label = stringResource(R.string.settings_version),
                value = appVersion,
            )
        }
        item {
            AboutRow(
                label = stringResource(R.string.settings_licenses),
                onClick = { showLicenses = true },
            )
        }
        item {
            AboutRow(
                label = stringResource(R.string.settings_privacy),
                onClick = { showPrivacy = true },
            )
        }
        item {
            AboutRow(
                label = stringResource(R.string.settings_tutorial),
                onClick = onShowTutorial,
            )
        }
    }
    }

    // -- Diálogos ---------------------------------------------------------

    sourcesState.pendingDelete?.let { pending ->
        AlertDialog(
            onDismissRequest = sourcesViewModel::dismissDelete,
            title = { Text(stringResource(R.string.sources_delete_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.sources_delete_confirm, pending.source.name))
                    if (pending.downloadCount > 0) {
                        Text(
                            stringResource(
                                R.string.sources_delete_confirm_downloads,
                                pending.downloadCount,
                            ),
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = sourcesViewModel::confirmDelete) {
                    Text(stringResource(R.string.sources_delete_yes))
                }
            },
            dismissButton = {
                TextButton(onClick = sourcesViewModel::dismissDelete) {
                    Text(stringResource(R.string.sources_delete_no))
                }
            },
        )
    }

    if (showDownloads) {
        DownloadsDialog(
            items = downloadsUi.items,
            onDelete = settingsViewModel::requestDownloadDelete,
            onDeleteAll = {
                showDownloads = false
                settingsViewModel.requestDeleteAllDownloads()
            },
            onDismiss = { showDownloads = false },
        )
    }

    downloadsUi.pendingDelete?.let { download ->
        ConfirmDeleteDialog(
            title = stringResource(R.string.settings_downloads_delete_title),
            text = stringResource(R.string.settings_downloads_delete_confirm, download.title),
            onConfirm = settingsViewModel::confirmDownloadDelete,
            onDismiss = settingsViewModel::dismissDownloadDelete,
        )
    }

    if (downloadsUi.confirmDeleteAll) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.settings_downloads_delete_all_title),
            text = stringResource(
                R.string.settings_downloads_delete_all_confirm,
                downloadsUi.items.size,
                formatBytes(downloadsUi.usedBytes),
            ),
            onConfirm = settingsViewModel::confirmDeleteAllDownloads,
            onDismiss = settingsViewModel::dismissDeleteAllDownloads,
        )
    }

    if (showBufferDialog) {
        AlertDialog(
            onDismissRequest = { showBufferDialog = false },
            title = { Text(stringResource(R.string.settings_buffer_size)) },
            text = {
                Column {
                    listOf(
                        AppPreferences.BUFFER_AUTO to R.string.settings_buffer_auto,
                        AppPreferences.BUFFER_LOW to R.string.settings_buffer_low,
                        AppPreferences.BUFFER_HIGH to R.string.settings_buffer_high,
                    ).forEach { (profile, labelRes) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusAffordance()
                                .clickable {
                                    settingsViewModel.setBufferProfile(profile)
                                    showBufferDialog = false
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(labelRes),
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            if (settings.bufferProfile == profile) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBufferDialog = false }) {
                    Text(stringResource(R.string.settings_close))
                }
            },
        )
    }

    settings.pinPrompt?.let { prompt ->
        PinDialog(
            prompt = prompt,
            error = settings.pinError,
            onSubmit = settingsViewModel::submitPin,
            onDismiss = settingsViewModel::dismissPin,
        )
    }

    if (settings.managingCategories) {
        CategoriesDialog(
            categories = settings.categories,
            hiddenChannels = settings.hiddenChannels,
            parentalEnabled = settings.parentalEnabled,
            onToggleLock = settingsViewModel::setCategoryLocked,
            onToggleHidden = settingsViewModel::setCategoryHidden,
            onReorderCategories = settingsViewModel::persistCategoryOrder,
            onRename = settingsViewModel::renameCategory,
            onRestoreName = settingsViewModel::restoreCategoryName,
            onUnhideChannel = settingsViewModel::unhideChannel,
            onDismiss = settingsViewModel::closeCategories,
        )
    }

    if (showLicenses) {
        TextDialog(
            title = stringResource(R.string.settings_licenses),
            body = stringResource(R.string.settings_licenses_body),
            onDismiss = { showLicenses = false },
        )
    }

    if (showPrivacy) {
        TextDialog(
            title = stringResource(R.string.settings_privacy),
            body = stringResource(R.string.settings_privacy_body),
            onDismiss = { showPrivacy = false },
        )
    }
}

