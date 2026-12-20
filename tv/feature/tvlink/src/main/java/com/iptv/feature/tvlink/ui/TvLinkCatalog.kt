package com.iptv.feature.tvlink.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iptv.core.common.tvlink.RemoteChannel
import com.iptv.core.common.tvlink.RemoteSession
import com.iptv.core.designsystem.components.IptvAsyncImage
import com.iptv.core.designsystem.tv.LocalIsTv
import com.iptv.core.designsystem.tv.TvSearchField
import com.iptv.core.designsystem.tv.tvFocusAffordance
import com.iptv.feature.tvlink.R
import kotlinx.coroutines.delay

/**
 * Catálogo del host a pantalla completa: pestañas por tipo, chips de grupo,
 * favoritos, búsqueda con debounce y paginación al llegar al final.
 * Tocar un canal envía PLAY con su clave estable — la TV resuelve el canal
 * en su propia base de datos.
 */
@Composable
internal fun RemoteCatalogPanel(
    remote: RemoteSession,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val catalog by remote.catalog.collectAsStateWithLifecycle()
    val now by remote.nowPlaying.collectAsStateWithLifecycle()
    var kind by remember { mutableStateOf("LIVE") }
    var group by remember { mutableStateOf<String?>(null) }
    var favOnly by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    // Un solo origen de peticiones: cambiar de filtro recarga al instante y
    // teclear aplica un debounce de 300 ms sin disparar duplicados.
    val trimmedQuery = query.trim()
    var lastQuery by remember { mutableStateOf(trimmedQuery) }
    LaunchedEffect(kind, group, favOnly, trimmedQuery) {
        if (trimmedQuery != lastQuery) {
            lastQuery = trimmedQuery
            delay(300)
        }
        remote.browseCatalog(kind, trimmedQuery.ifBlank { null }, group, favOnly, offset = 0)
    }

    // Carga la página siguiente al acercarse al final de la lista.
    val lastVisible by remember {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        }
    }
    LaunchedEffect(lastVisible, catalog.items.size) {
        if (!catalog.loading && catalog.items.isNotEmpty() &&
            catalog.items.size < catalog.total &&
            lastVisible >= catalog.items.size - 20
        ) {
            remote.browseCatalog(
                catalog.kind, catalog.query, catalog.group,
                catalog.favoritesOnly, catalog.items.size,
            )
        }
    }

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
                stringResource(R.string.tvlink_catalog),
                style = MaterialTheme.typography.titleMedium,
            )
        }

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Series se omiten en el catálogo remoto hasta soportar selección de episodio.
            val kinds = listOf(
                "LIVE" to R.string.tvlink_catalog_live,
                "VOD" to R.string.tvlink_catalog_vod,
            )
            kinds.forEach { (k, label) ->
                FilterChip(
                    selected = kind == k,
                    onClick = { kind = k; group = null },
                    label = { Text(stringResource(label)) },
                    modifier = Modifier.tvFocusAffordance(),
                )
            }
            FilterChip(
                selected = favOnly,
                onClick = { favOnly = !favOnly },
                label = { Text(stringResource(R.string.tvlink_catalog_favs)) },
                leadingIcon = {
                    Icon(
                        Icons.Filled.Star,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                modifier = Modifier.tvFocusAffordance(),
            )
        }

        Spacer(Modifier.height(8.dp))
        if (LocalIsTv.current) {
            // Una TV actuando de mando navega con D-pad: el campo crudo
            // abriría el IME al recibir el foco; la fila aplaza el
            // teclado al diálogo que se abre con OK.
            TvSearchField(
                value = query,
                onValueChange = { query = it },
                hint = stringResource(R.string.tvlink_catalog_search),
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            val keyboard = LocalSoftwareKeyboardController.current
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text(stringResource(R.string.tvlink_catalog_search)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { query = "" }) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.tvlink_clear_search),
                            )
                        }
                    }
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            )
        }

        if (catalog.groups.size > 1) {
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = group == null,
                        onClick = { group = null },
                        label = { Text(stringResource(R.string.tvlink_catalog_all)) },
                        modifier = Modifier.tvFocusAffordance(),
                    )
                }
                items(catalog.groups) { g ->
                    FilterChip(
                        selected = group == g.key,
                        onClick = { group = g.key },
                        label = {
                            Text(
                                g.name.ifEmpty {
                                    stringResource(R.string.tvlink_catalog_uncat)
                                } + " · " + g.count,
                            )
                        },
                        modifier = Modifier.tvFocusAffordance(),
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(catalog.items, key = { it.kind + "|" + it.key }) { ch ->
                RemoteChannelRow(
                    channel = ch,
                    playing = now?.channelKey == ch.key,
                    onPlay = { remote.playKey(ch.key, ch.name) },
                    onToggleFav = { remote.setFavoriteKey(ch.key, !ch.isFavorite) },
                )
            }
            when {
                catalog.loading -> item {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator(Modifier.size(22.dp))
                    }
                }
                catalog.items.isEmpty() -> item {
                    Text(
                        stringResource(R.string.tvlink_catalog_empty),
                        modifier = Modifier.padding(14.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> item {
                    Text(
                        stringResource(R.string.tvlink_catalog_total, catalog.total),
                        modifier = Modifier.padding(14.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
internal fun RemoteChannelRow(
    channel: RemoteChannel,
    playing: Boolean,
    onPlay: () -> Unit,
    onToggleFav: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusAffordance()
            .clickable(onClick = onPlay)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IptvAsyncImage(
            model = channel.logoUrl,
            contentDescription = null,
            modifier = Modifier
                .size(40.dp)
                .background(
                    MaterialTheme.colorScheme.surfaceVariant,
                    RoundedCornerShape(6.dp),
                ),
        )
        Spacer(Modifier.size(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                channel.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
            )
            channel.group?.takeIf { it.isNotEmpty() }?.let { g ->
                Text(
                    g,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (playing) {
            Text(
                stringResource(R.string.tvlink_now_playing_tag),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.size(6.dp))
        }
        IconButton(
            onClick = onToggleFav,
            modifier = Modifier.tvFocusAffordance(shape = CircleShape),
        ) {
            Icon(
                if (channel.isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                contentDescription = null,
                tint = if (channel.isFavorite) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}
