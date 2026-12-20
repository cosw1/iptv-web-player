package com.iptv.feature.source.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iptv.core.common.text.formatBytes
import com.iptv.core.storage.entity.CategoryEntity
import com.iptv.core.storage.entity.ChannelEntity
import com.iptv.core.storage.entity.DownloadEntity
import com.iptv.core.storage.entity.DownloadStatus
import com.iptv.feature.source.R
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@Composable
internal fun DownloadsDialog(
    items: List<DownloadEntity>,
    onDelete: (DownloadEntity) -> Unit,
    onDeleteAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_downloads_title)) },
        text = {
            if (items.isEmpty()) {
                Text(stringResource(R.string.settings_downloads_empty))
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(items, key = { it.id }) { download ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    download.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    downloadStatusLabel(download),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { onDelete(download) }) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription =
                                        stringResource(R.string.settings_downloads_delete_title),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.settings_close))
            }
        },
        dismissButton = if (items.isNotEmpty()) {
            {
                TextButton(onClick = onDeleteAll) {
                    Text(
                        stringResource(R.string.settings_downloads_delete_all),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        } else {
            null
        },
    )
}

@Composable
private fun downloadStatusLabel(download: DownloadEntity): String = when (download.status) {
    DownloadStatus.DONE -> stringResource(
        R.string.settings_download_state_done,
        formatBytes(download.totalBytes.takeIf { it > 0 } ?: download.downloadedBytes),
    )

    DownloadStatus.DOWNLOADING -> stringResource(
        R.string.settings_download_state_downloading,
        if (download.totalBytes > 0) {
            "${formatBytes(download.downloadedBytes)} / ${formatBytes(download.totalBytes)}"
        } else {
            formatBytes(download.downloadedBytes)
        },
    )

    DownloadStatus.FAILED -> listOfNotNull(
        stringResource(R.string.settings_download_state_failed),
        download.errorDetail?.takeIf { it.isNotBlank() },
    ).joinToString(" — ")

    else -> stringResource(R.string.settings_download_state_queued)
}

@Composable
internal fun PinDialog(
    prompt: SettingsViewModel.PinPrompt,
    error: Boolean,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var pin by remember(prompt) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    when (prompt) {
                        SettingsViewModel.PinPrompt.CREATE -> R.string.pin_create_title
                        SettingsViewModel.PinPrompt.CONFIRM_CREATE -> R.string.pin_confirm_title
                        SettingsViewModel.PinPrompt.DISABLE -> R.string.pin_unlock_disable_title
                        SettingsViewModel.PinPrompt.MANAGE -> R.string.pin_unlock_manage_title
                    },
                ),
            )
        },
        text = {
            Column {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) pin = it },
                    label = { Text(stringResource(R.string.pin_field)) },
                    singleLine = true,
                    isError = error,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.pin_error),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(pin) }, enabled = pin.length == 4) {
                Text(stringResource(R.string.pin_accept))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.pin_cancel)) }
        },
    )
}

/**
 * Gestión de categorías: reordenar dentro de cada grupo, ocultar/mostrar y
 * (si hay PIN parental) bloquear.
 */
@Composable
internal fun CategoriesDialog(
    categories: List<CategoryEntity>,
    hiddenChannels: List<ChannelEntity>,
    parentalEnabled: Boolean,
    onToggleLock: (Long, Boolean) -> Unit,
    onToggleHidden: (Long, Boolean) -> Unit,
    onReorderCategories: (List<Long>) -> Unit,
    onRename: (Long, String) -> Unit,
    onRestoreName: (Long) -> Unit,
    onUnhideChannel: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var renameTarget by remember { mutableStateOf<CategoryEntity?>(null) }
    val listState = rememberLazyListState()
    // Una fila por elemento del diálogo; las cabeceras no se arrastran y una
    // categoría no puede cruzar a otro grupo de tipo.
    val slots = remember { mutableStateListOf<ManageSlot>() }
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        val f = slots.getOrNull(from.index)
        val t = slots.getOrNull(to.index)
        if (f is ManageSlot.Category && t is ManageSlot.Category &&
            f.entity.kind == t.entity.kind
        ) {
            slots.add(to.index, slots.removeAt(from.index))
        }
    }
    LaunchedEffect(categories, hiddenChannels, reorderState.isAnyItemDragging) {
        if (!reorderState.isAnyItemDragging) {
            slots.clear()
            categories.groupBy { it.kind }.forEach { (kind, group) ->
                slots.add(ManageSlot.KindHeader(kind))
                group.forEach { slots.add(ManageSlot.Category(it)) }
            }
            if (hiddenChannels.isNotEmpty()) {
                slots.add(ManageSlot.HiddenHeader)
                hiddenChannels.forEach { slots.add(ManageSlot.HiddenChannel(it)) }
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_categories_manage)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.category_drag_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                LazyColumn(state = listState) {
                items(slots, key = { it.key }) { slot ->
                    when (slot) {
                        is ManageSlot.KindHeader -> Text(
                            kindLabel(slot.kind),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                        )
                        ManageSlot.HiddenHeader -> Text(
                            stringResource(R.string.settings_hidden_channels),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                        )
                        is ManageSlot.Category -> ReorderableItem(
                            reorderState,
                            key = slot.key,
                        ) { isDragging ->
                            CategoryManageRow(
                                category = slot.entity,
                                showLock = parentalEnabled,
                                dragging = isDragging,
                                dragModifier = Modifier.longPressDraggableHandle(
                                    onDragStopped = {
                                        onReorderCategories(
                                            slots.filterIsInstance<ManageSlot.Category>()
                                                .map { it.entity.id },
                                        )
                                    },
                                ),
                                onToggleLock = onToggleLock,
                                onToggleHidden = onToggleHidden,
                                onRenameClick = { renameTarget = slot.entity },
                            )
                        }
                        is ManageSlot.HiddenChannel -> Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                slot.entity.name,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { onUnhideChannel(slot.entity.id) }) {
                                Icon(
                                    Icons.Filled.Visibility,
                                    contentDescription =
                                        stringResource(R.string.category_show),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.pin_accept)) }
        },
    )
    renameTarget?.let { target ->
        RenameCategoryDialog(
            category = target,
            onSubmit = { newName ->
                onRename(target.id, newName)
                renameTarget = null
            },
            onRestore = {
                onRestoreName(target.id)
                renameTarget = null
            },
            onDismiss = { renameTarget = null },
        )
    }
}

/** Filas del diálogo de categorías: cabecera, categoría reordenable u oculto. */
private sealed interface ManageSlot {
    val key: String

    data class KindHeader(val kind: String) : ManageSlot {
        override val key get() = "header_$kind"
    }
    data object HiddenHeader : ManageSlot {
        override val key get() = "header_hidden_channels"
    }
    data class Category(val entity: CategoryEntity) : ManageSlot {
        override val key get() = "cat_${entity.id}"
    }
    data class HiddenChannel(val entity: ChannelEntity) : ManageSlot {
        override val key get() = "hidden_${entity.id}"
    }
}

@Composable
private fun CategoryManageRow(
    category: CategoryEntity,
    showLock: Boolean,
    dragging: Boolean,
    dragModifier: Modifier,
    onToggleLock: (Long, Boolean) -> Unit,
    onToggleHidden: (Long, Boolean) -> Unit,
    onRenameClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .background(
                if (dragging) MaterialTheme.colorScheme.surfaceVariant
                else Color.Transparent,
            )
            .then(dragModifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            category.name,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onRenameClick) {
            Icon(
                Icons.Filled.Edit,
                contentDescription = stringResource(R.string.category_rename),
            )
        }
        IconButton(onClick = { onToggleHidden(category.id, !category.hidden) }) {
            Icon(
                if (category.hidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                contentDescription = stringResource(
                    if (category.hidden) R.string.category_show else R.string.category_hide
                ),
                tint = if (category.hidden) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        }
        if (showLock) {
            Switch(
                checked = category.isLocked,
                onCheckedChange = { onToggleLock(category.id, it) },
            )
        }
    }
}

/** Renombrar categoría; "Restaurar" vuelve al nombre del proveedor. */
@Composable
private fun RenameCategoryDialog(
    category: CategoryEntity,
    onSubmit: (String) -> Unit,
    onRestore: () -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(category.id) { mutableStateOf(category.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.category_rename_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text(stringResource(R.string.category_rename_field)) },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(name) }, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.pin_accept))
            }
        },
        dismissButton = {
            Row {
                if (category.name != category.providerName) {
                    TextButton(onClick = onRestore) {
                        Text(stringResource(R.string.category_restore_name))
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.pin_cancel)) }
            }
        },
    )
}

@Composable
private fun kindLabel(kind: String): String = when (kind) {
    "VOD" -> stringResource(R.string.nav_movies_kind)
    "SERIES" -> stringResource(R.string.nav_series_kind)
    else -> stringResource(R.string.nav_live_kind)
}

@Composable
internal fun TextDialog(title: String, body: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn { item { Text(body, style = MaterialTheme.typography.bodySmall) } }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.pin_accept)) }
        },
    )
}
