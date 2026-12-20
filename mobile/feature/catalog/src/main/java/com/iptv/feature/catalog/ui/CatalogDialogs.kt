package com.iptv.feature.catalog.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.iptv.core.common.text.TextNormalizer
import com.iptv.core.designsystem.tv.LocalIsTv
import com.iptv.core.designsystem.tv.TvSearchField
import com.iptv.core.designsystem.tv.tvFocusAffordance
import com.iptv.core.storage.entity.CategoryEntity
import com.iptv.feature.catalog.R

/** Chip que abre el selector de idioma. */
@Composable
internal fun LanguageChip(
    selected: String?,
    onClick: () -> Unit,
) {
    CategoryChip(
        label = selected?.let { languageLabel(it) } ?: stringResource(R.string.catalog_language),
        selected = selected != null,
        onClick = onClick,
        leadingIcon = {
            Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(16.dp))
        },
    )
}

/** Nombre legible de la familia de idioma; el resto usa Locale como país. */
@Composable
internal fun languageLabel(code: String): String {
    val manual = when (code) {
        "EN" -> R.string.lang_en
        "ES" -> R.string.lang_es
        "AR" -> R.string.lang_ar
        "DE" -> R.string.lang_de
        "FR" -> R.string.lang_fr
        "PT" -> R.string.lang_pt
        "IT" -> R.string.lang_it
        "TR" -> R.string.lang_tr
        "NL" -> R.string.lang_nl
        "SCANDI" -> R.string.lang_scandi
        "EXYU" -> R.string.lang_exyu
        "RU" -> R.string.lang_ru
        "PL" -> R.string.lang_pl
        "RO" -> R.string.lang_ro
        "GR" -> R.string.lang_gr
        "IL" -> R.string.lang_il
        "IN" -> R.string.lang_in
        "IR" -> R.string.lang_ir
        "KU" -> R.string.lang_ku
        "CN" -> R.string.lang_cn
        "JP" -> R.string.lang_jp
        "KR" -> R.string.lang_kr
        "SEA" -> R.string.lang_sea
        "AFR" -> R.string.lang_afr
        "ASIA" -> R.string.lang_asia
        "EU" -> R.string.lang_eu
        "INT" -> R.string.lang_int
        "AL" -> R.string.lang_al
        "MV" -> R.string.lang_mv
        "MC" -> R.string.lang_mc
        "RX" -> R.string.lang_rx
        else -> null
    }
    if (manual != null) return stringResource(manual)
    val country = java.util.Locale("", code)
        .getDisplayCountry(LocalLocale.current.platformLocale)
    return if (country.isBlank() || country.equals(code, ignoreCase = true)) code else "$code · $country"
}

/** Diálogo con los idiomas detectados en el origen activo. */
@Composable
internal fun LanguagePickerDialog(
    languages: List<Pair<String, Int>>,
    selected: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.catalog_language_title)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                item(key = "all") {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.catalog_language_all)) },
                        trailingContent = {
                            if (selected == null) {
                                Icon(Icons.Filled.Check, contentDescription = null, tint = Carmine)
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable {
                            onSelect(null)
                            onDismiss()
                        },
                    )
                }
                items(languages, key = { it.first }) { (code, count) ->
                    ListItem(
                        headlineContent = { Text(languageLabel(code)) },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "$count",
                                    color = MutedText,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                if (selected == code) {
                                    Spacer(Modifier.width(6.dp))
                                    Icon(Icons.Filled.Check, contentDescription = null, tint = Carmine)
                                }
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable {
                            onSelect(code)
                            onDismiss()
                        },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.catalog_close))
            }
        },
    )
}

/**
 * Listado completo de categorías con filtro en memoria: alternativa al rail
 * de chips cuando el proveedor trae más categorías de las que caben en un
 * scroll horizontal cómodo. La selección marca con ✓ la activa.
 */
@Composable
internal fun CategoryPickerDialog(
    categories: List<CategoryEntity>,
    selected: Long?,
    onSelect: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var filter by remember { mutableStateOf("") }
    val clean = TextNormalizer.searchKey(filter)
    val shown = if (clean.isEmpty()) {
        categories
    } else {
        categories.filter { TextNormalizer.searchKey(it.name).contains(clean) }
    }
    val keyboardController = LocalSoftwareKeyboardController.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.catalog_all_categories)) },
        text = {
            Column {
                if (LocalIsTv.current) {
                    TvSearchField(
                        value = filter,
                        onValueChange = { filter = it },
                        hint = stringResource(R.string.catalog_search_categories),
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    OutlinedTextField(
                        value = filter,
                        onValueChange = { filter = it },
                        placeholder = { Text(stringResource(R.string.catalog_search_categories)) },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            if (filter.isNotEmpty()) {
                                IconButton(onClick = { filter = "" }) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = stringResource(R.string.catalog_clear_search),
                                        tint = MutedText,
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { keyboardController?.hide() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (shown.isEmpty()) {
                    Text(
                        text = stringResource(R.string.catalog_empty_search),
                        color = MutedText,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                } else {
                    LazyColumn(Modifier.heightIn(max = 380.dp).padding(top = 8.dp)) {
                        items(shown, key = { it.id }) { category ->
                            ListItem(
                                headlineContent = { Text(category.name, maxLines = 1) },
                                trailingContent = {
                                    if (selected == category.id) {
                                        Icon(Icons.Filled.Check, contentDescription = null, tint = Carmine)
                                    }
                                },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                modifier = Modifier
                                    .tvFocusAffordance(
                                        shape = RoundedCornerShape(8.dp),
                                        focusedScale = 1.02f,
                                    )
                                    .clickable {
                                        onSelect(category.id)
                                        onDismiss()
                                    },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.tvFocusAffordance(),
            ) {
                Text(stringResource(R.string.catalog_close))
            }
        },
    )
}
