package com.iptv.feature.catalog.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import android.content.res.Configuration
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iptv.core.designsystem.tv.LocalIsTv
import com.iptv.core.designsystem.tv.TvSearchField
import com.iptv.core.designsystem.tv.tvFocusAffordance
import com.iptv.feature.catalog.R

// Alias semánticos sobre el esquema del tema: una sola paleta en toda la app.
internal val CinemaBlack: Color @Composable get() = MaterialTheme.colorScheme.background
internal val Graphite: Color @Composable get() = MaterialTheme.colorScheme.surfaceVariant
internal val GraphiteLight: Color @Composable get() = MaterialTheme.colorScheme.secondaryContainer
internal val Carmine: Color @Composable get() = MaterialTheme.colorScheme.primary
internal val MutedText: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

/** Cabecera con título, subtítulo y campo de búsqueda, común a las secciones. */
@Composable
internal fun CatalogHeader(
    title: String,
    subtitle: String,
    query: String,
    searchHint: String,
    onQueryChange: (String) -> Unit,
    // Sólo se pinta en TV: el pull-to-refresh no existe con mando.
    onRefresh: (() -> Unit)? = null,
) {
    // En horizontal la cabecera apilada ocupaba casi media pantalla: pasa a
    // una fila — título compacto a la izquierda y el buscador a la derecha.
    val isLandscape =
        LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    if (isLandscape) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .background(CinemaBlack)
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.padding(end = 16.dp)) {
                Text(
                    text = title,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    color = MutedText,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            CatalogSearchField(
                query = query,
                searchHint = searchHint,
                onQueryChange = onQueryChange,
                modifier = Modifier.weight(1f),
            )
            if (LocalIsTv.current && onRefresh != null) {
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.padding(start = 12.dp)
                        .tvFocusAffordance(shape = CircleShape, focusedScale = 1.15f),
                ) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.catalog_refresh),
                        tint = MutedText,
                    )
                }
            }
        }
    } else {
        Column(
            Modifier.fillMaxWidth()
                .background(CinemaBlack)
                .padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 14.dp),
        ) {
            Text(
                text = title,
                color = Color.White,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.5).sp,
            )
            Text(
                text = subtitle,
                color = MutedText,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(16.dp))
            CatalogSearchField(
                query = query,
                searchHint = searchHint,
                onQueryChange = onQueryChange,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun CatalogSearchField(
    query: String,
    searchHint: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // En TV el campo crudo abría el IME al recibir el foco del mando: la
    // fila consciente del factor lo aplaza a un diálogo que se abre con OK.
    if (LocalIsTv.current) {
        TvSearchField(
            value = query,
            onValueChange = onQueryChange,
            hint = searchHint,
            modifier = modifier.heightIn(min = 52.dp),
        )
        return
    }
    val keyboardController = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(searchHint) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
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
        shape = CircleShape,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedContainerColor = Graphite,
            unfocusedContainerColor = Graphite,
            focusedBorderColor = Color.Transparent,
            unfocusedBorderColor = Color.Transparent,
            focusedLeadingIconColor = Color.White,
            unfocusedLeadingIconColor = MutedText,
            focusedPlaceholderColor = MutedText,
            unfocusedPlaceholderColor = MutedText,
            cursorColor = Carmine,
        ),
        modifier = modifier.heightIn(min = 52.dp),
    )
}

@Composable
internal fun CategoryChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1) },
        leadingIcon = leadingIcon,
        shape = RoundedCornerShape(20.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Graphite,
            labelColor = MutedText,
            selectedContainerColor = Carmine,
            selectedLabelColor = Color.White,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = GraphiteLight,
            selectedBorderColor = Carmine,
        ),
        modifier = Modifier.heightIn(min = 48.dp)
            .tvFocusAffordance(shape = RoundedCornerShape(20.dp), focusedScale = 1.06f),
    )
}

internal fun searchHintFor(kind: ContentKind): Int = when (kind) {
    ContentKind.TV -> R.string.catalog_search_tv
    ContentKind.MOVIES -> R.string.catalog_search_movies
    ContentKind.SERIES -> R.string.catalog_search_series
}

internal fun emptyMessageFor(kind: ContentKind): Int = when (kind) {
    ContentKind.TV -> R.string.catalog_empty_tv
    ContentKind.MOVIES -> R.string.catalog_empty_movies
    ContentKind.SERIES -> R.string.catalog_empty_series
}

