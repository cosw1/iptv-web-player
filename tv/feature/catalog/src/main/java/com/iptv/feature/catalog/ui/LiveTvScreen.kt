package com.iptv.feature.catalog.ui

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ConnectedTv
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.iptv.core.designsystem.components.EmptyState
import com.iptv.core.designsystem.components.LoadingState
import com.iptv.core.designsystem.tv.LocalIsTv
import com.iptv.core.designsystem.tv.tvFocusAffordance
import com.iptv.core.storage.dao.GuideRow
import com.iptv.core.storage.entity.CategoryEntity
import com.iptv.core.storage.entity.ChannelEntity
import com.iptv.feature.catalog.R
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * Sección TV en directo: lista de zapping con el programa en emisión y el
 * siguiente por canal. La EPG se resuelve una vez por minuto en el ViewModel
 * y se consulta por `channelId` al componer cada fila.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveTvScreen(
    onChannelClick: (Long) -> Unit,
    onContentReady: () -> Unit = {},
    active: Boolean = true,
    viewModel: LiveTvViewModel = hiltViewModel(),
) {
    val filters by viewModel.filters.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val languages by viewModel.languages.collectAsStateWithLifecycle()
    // Con la pestaña oculta (keepComposed) no se suscribe la guía: tras ~5 s
    // su WhileSubscribed corta y la consulta periódica queda en pausa —
    // sin ella cada pestaña visitada seguía consultando Room en segundo
    // plano. Al volver, la pestaña retoma la suscripción como al abrirla.
    val guideByChannel by if (active) {
        viewModel.guideByChannel.collectAsStateWithLifecycle()
    } else {
        remember { mutableStateOf(emptyMap<Long, GuideRow>()) }
    }
    val programmeHits by viewModel.programmeResults.collectAsStateWithLifecycle()
    val favOverride = viewModel::favOverride
    val showQuickHint by viewModel.showQuickHint.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val content = viewModel.channels.collectAsLazyPagingItems()
    val reorderScope by viewModel.reorderScope.collectAsStateWithLifecycle()
    val remoteTvName by viewModel.remoteTvName.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val hiddenMessage = stringResource(R.string.catalog_channel_hidden)
    val undoLabel = stringResource(R.string.catalog_undo)
    var showLanguagePicker by remember { mutableStateOf(false) }
    var showCategoryPicker by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ChannelEntity?>(null) }
    // El pull-to-refresh también revalida el PagingSource: el indicador se
    // sostiene mientras dure ese refresh además del suelo del ViewModel.
    var pulledRefresh by remember { mutableStateOf(false) }
    var contentReadyNotified by remember { mutableStateOf(false) }
    LaunchedEffect(content.loadState.refresh) {
        if (content.loadState.refresh !is LoadState.Loading) {
            pulledRefresh = false
            // Primera carga resuelta (con datos, vacía o con error): la app
            // precarga Películas/Series en segundo plano.
            if (!contentReadyNotified) {
                contentReadyNotified = true
                onContentReady()
            }
        }
    }
    // Reloj de "ahora": se pasa como State para que el tic recomponga sólo
    // los textos que lo leen — la barra de progreso lo lee en draw, así que
    // el tic ni siquiera recompone las filas, sólo las redibuja. En pestaña
    // oculta el tic descansa.
    val now = produceState(System.currentTimeMillis(), active) {
        if (active) {
            while (true) {
                delay(30_000)
                value = System.currentTimeMillis()
            }
        }
    }

    BackHandler(enabled = active && filters.query.isNotBlank()) { viewModel.onQueryChange("") }

    // El hint del buscador anuncia el ámbito activo: con una categoría,
    // favoritos o idioma seleccionados el texto filtra sólo ese bucket.
    val scopeName = when {
        filters.favoritesOnly -> stringResource(R.string.catalog_favorites)
        filters.categoryId != null -> categories.firstOrNull {
            it.id == filters.categoryId
        }?.name
        filters.language != null -> languageLabel(filters.language!!)
        else -> null
    }
    // El mismo refresco lo dispara el pull-to-refresh táctil o el botón de
    // la cabecera que aparece en TV (donde no hay gesto de arrastre).
    val doRefresh = {
        pulledRefresh = true
        viewModel.refresh()
        content.refresh()
    }
    Column(Modifier.fillMaxSize().background(CinemaBlack)) {
        CatalogHeader(
            title = stringResource(R.string.catalog_title_tv),
            subtitle = stringResource(R.string.catalog_live_subtitle),
            query = filters.query,
            searchHint = scopeName?.let { stringResource(R.string.catalog_search_in, it) }
                ?: stringResource(R.string.catalog_search_tv),
            onQueryChange = viewModel::onQueryChange,
            onRefresh = doRefresh,
        )
        if (filters.query.isBlank()) {
            LiveFilterRail(
                categories = categories.filter {
                    filters.language == null || it.language == filters.language
                },
                languages = languages,
                selectedLanguage = filters.language,
                favoritesOnly = filters.favoritesOnly,
                selectedCategoryId = filters.categoryId,
                onSelectFavorites = viewModel::selectFavorites,
                onSelectAll = viewModel::selectAll,
                onSelectCategory = viewModel::selectCategory,
                onLanguageClick = { showLanguagePicker = true },
                onAllCategoriesClick = { showCategoryPicker = true },
            )
        } else if (scopeName != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                FilterChip(
                    selected = true,
                    onClick = viewModel::clearScopeKeepingQuery,
                    label = {
                        Text(
                            stringResource(R.string.catalog_search_scope_clear, scopeName),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    trailingIcon = {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    shape = RoundedCornerShape(20.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Carmine,
                        selectedLabelColor = Color.White,
                        selectedTrailingIconColor = Color.White,
                    ),
                    modifier = Modifier.heightIn(min = 40.dp)
                        .tvFocusAffordance(shape = RoundedCornerShape(20.dp), focusedScale = 1.04f),
                )
            }
        }
        if (showLanguagePicker) {
            LanguagePickerDialog(
                languages = languages,
                selected = filters.language,
                onSelect = viewModel::selectLanguage,
                onDismiss = { showLanguagePicker = false },
            )
        }
        if (showCategoryPicker) {
            CategoryPickerDialog(
                categories = categories.filter {
                    filters.language == null || it.language == filters.language
                },
                selected = filters.categoryId,
                onSelect = viewModel::selectCategory,
                onDismiss = { showCategoryPicker = false },
            )
        }
        PullToRefreshBox(
            isRefreshing = isRefreshing ||
                (pulledRefresh && content.loadState.refresh is LoadState.Loading),
            onRefresh = doRefresh,
            modifier = Modifier.weight(1f),
        ) {
            when {
                content.loadState.refresh is LoadState.Loading && content.itemCount == 0 && programmeHits.isEmpty() ->
                    LoadingState()
                content.itemCount == 0 && programmeHits.isEmpty() -> LazyColumn(Modifier.fillMaxSize()) {
                    // Scrollable para que el pull-to-refresh funcione también aquí.
                    item {
                        EmptyState(
                            text = liveEmptyMessage(filters),
                            modifier = Modifier.fillParentMaxSize(),
                        )
                    }
                }
                else -> ChannelList(
                    content = content,
                    guideByChannel = guideByChannel,
                    programmeHits = programmeHits,
                    now = now,
                    onClick = onChannelClick,
                    onToggleFavorite = viewModel::toggleFavorite,
                    favOverride = favOverride,
                    reorderItems = reorderScope,
                    onReorder = viewModel::persistReorder,
                    onRenameChannel = { channel -> renameTarget = channel },
                    onRestoreName = viewModel::restoreChannelName,
                    onHideChannel = { channel ->
                        viewModel.hideChannel(channel)
                        coroutineScope.launch {
                            snackbarHostState.currentSnackbarData?.dismiss()
                            val result = snackbarHostState.showSnackbar(
                                message = hiddenMessage,
                                actionLabel = undoLabel,
                                duration = SnackbarDuration.Short,
                            )
                            if (result == SnackbarResult.ActionPerformed) {
                                viewModel.unhideChannel(channel.id)
                            }
                        }
                    },
                    remoteTvName = remoteTvName,
                    onPlayOnTv = viewModel::playOnTv,
                )
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(16.dp),
            )
            renameTarget?.let { target ->
                RenameChannelDialog(
                    channel = target,
                    onSubmit = { newName ->
                        viewModel.renameChannel(target, newName)
                        renameTarget = null
                    },
                    onDismiss = { renameTarget = null },
                )
            }
            // Hint de onboarding táctil ("toca un canal"): en TV no aplica.
            if (showQuickHint && !LocalIsTv.current && content.itemCount > 0 &&
                snackbarHostState.currentSnackbarData == null
            ) {
                QuickHintBanner(
                    text = stringResource(R.string.catalog_quick_hint),
                    onClose = viewModel::markQuickHintSeen,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(16.dp),
                )
                LaunchedEffect(Unit) {
                    delay(8_000)
                    viewModel.markQuickHintSeen()
                }
            }
        }
    }
}

@Composable
private fun LiveFilterRail(
    categories: List<CategoryEntity>,
    languages: List<Pair<String, Int>>,
    selectedLanguage: String?,
    favoritesOnly: Boolean,
    selectedCategoryId: Long?,
    onSelectFavorites: () -> Unit,
    onSelectAll: () -> Unit,
    onSelectCategory: (Long) -> Unit,
    onLanguageClick: () -> Unit,
    onAllCategoriesClick: () -> Unit,
) {
    // En horizontal el rail compite con la lista por altura: padding justo.
    val railVPad =
        if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            4.dp
        } else {
            10.dp
        }
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = railVPad),
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (languages.isNotEmpty()) {
            item(key = "language") {
                LanguageChip(selected = selectedLanguage, onClick = onLanguageClick)
            }
        }
        item(key = "favorites") {
            CategoryChip(
                label = stringResource(R.string.catalog_favorites),
                selected = favoritesOnly,
                onClick = onSelectFavorites,
                leadingIcon = {
                    Icon(
                        Icons.Filled.Star,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
            )
        }
        item(key = "all") {
            CategoryChip(
                label = stringResource(R.string.catalog_all),
                selected = !favoritesOnly && selectedCategoryId == null && selectedLanguage == null,
                onClick = onSelectAll,
            )
        }
        // Las listas Xtream traen cientos de grupos: acceso fijo al diálogo
        // con búsqueda — al final del rail nadie lo encontraría sin scroll.
        if (categories.size > CATEGORY_SEARCH_THRESHOLD) {
            item(key = "allCategories") {
                CategoryChip(
                    label = stringResource(R.string.catalog_all_categories),
                    selected = false,
                    onClick = onAllCategoriesClick,
                    leadingIcon = {
                        Icon(
                            Icons.Filled.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )
            }
        }
        items(categories, key = { it.id }) { category ->
            CategoryChip(
                label = category.name,
                selected = selectedCategoryId == category.id,
                onClick = { onSelectCategory(category.id) },
            )
        }
    }
}

private const val CATEGORY_SEARCH_THRESHOLD = 10

@Composable
private fun ChannelList(
    content: LazyPagingItems<ChannelEntity>,
    guideByChannel: Map<Long, GuideRow>,
    programmeHits: List<LiveTvViewModel.ProgrammeHit>,
    now: State<Long>,
    onClick: (Long) -> Unit,
    onToggleFavorite: (ChannelEntity) -> Unit,
    favOverride: (Long) -> Boolean?,
    reorderItems: List<ChannelEntity>?,
    onReorder: (List<Long>) -> Unit,
    onRenameChannel: (ChannelEntity) -> Unit,
    onRestoreName: (ChannelEntity) -> Unit,
    onHideChannel: (ChannelEntity) -> Unit,
    remoteTvName: String?,
    onPlayOnTv: (Long) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val lazyListState = rememberLazyListState()
    // Copia local del ámbito mientras dura el drag; al soltar se persiste el
    // orden y la emisión de Room vuelve a mandar con ese mismo orden.
    val scopeItems = remember { mutableStateListOf<ChannelEntity>() }
    val reorderable = reorderItems != null
    // Los índices de onMove son del LazyColumn: la cabecera de programas desplaza.
    val headerItems = if (programmeHits.isNotEmpty()) 1 else 0
    val reorderableState = rememberReorderableLazyListState(lazyListState) { from, to ->
        scopeItems.add(to.index - headerItems, scopeItems.removeAt(from.index - headerItems))
        haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
    }
    LaunchedEffect(reorderItems, reorderableState.isAnyItemDragging) {
        if (!reorderableState.isAnyItemDragging) {
            scopeItems.clear()
            scopeItems.addAll(reorderItems.orEmpty())
        }
    }
    LazyColumn(
        state = lazyListState,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        // Sólo con búsqueda activa: "cuándo echan X" antes que los canales.
        if (programmeHits.isNotEmpty()) {
            item(key = "programme_hits") {
                ProgrammeHitsSection(
                    hits = programmeHits,
                    now = now,
                    onHitClick = { hit -> hit.channelId?.let(onClick) },
                )
            }
        }
        if (reorderable) {
            items(scopeItems, key = { it.id }) { raw ->
                val channel = favOverride(raw.id)
                    ?.let { raw.copy(isFavorite = it) } ?: raw
                ReorderableItem(reorderableState, key = raw.id) { isDragging ->
                    LiveChannelRow(
                        channel = channel,
                        guide = guideByChannel[channel.id],
                        now = now,
                        reorderable = true,
                        dragging = isDragging,
                        dragModifier = Modifier.longPressDraggableHandle(
                            onDragStarted = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            onDragStopped = { onReorder(scopeItems.map { it.id }) },
                        ),
                        onClick = { onClick(channel.id) },
                        onToggleFavorite = { onToggleFavorite(channel) },
                        onRename = { onRenameChannel(channel) },
                        onRestoreName = { onRestoreName(channel) },
                        onHide = { onHideChannel(channel) },
                        remoteTvName = remoteTvName,
                        onPlayOnTv = { onPlayOnTv(channel.id) },
                    )
                }
            }
        } else {
            items(count = content.itemCount, key = content.itemKey { it.id }) { index ->
                content[index]?.let { raw ->
                    // Estrella optimista: no esperar al refresh de Paging.
                    val channel = favOverride(raw.id)
                        ?.let { raw.copy(isFavorite = it) } ?: raw
                    LiveChannelRow(
                        channel = channel,
                        guide = guideByChannel[channel.id],
                        now = now,
                        reorderable = false,
                        dragging = false,
                        dragModifier = Modifier,
                        onClick = { onClick(channel.id) },
                        onToggleFavorite = { onToggleFavorite(channel) },
                        onRename = { onRenameChannel(channel) },
                        onRestoreName = { onRestoreName(channel) },
                        onHide = { onHideChannel(channel) },
                        remoteTvName = remoteTvName,
                        onPlayOnTv = { onPlayOnTv(channel.id) },
                    )
                }
            }
            item { PagingAppendState(content.loadState.append) { content.retry() } }
        }
    }
}

@Composable
private fun LiveChannelRow(
    channel: ChannelEntity,
    guide: GuideRow?,
    now: State<Long>,
    reorderable: Boolean,
    dragging: Boolean,
    dragModifier: Modifier,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onRestoreName: () -> Unit,
    onHide: () -> Unit,
    remoteTvName: String?,
    onPlayOnTv: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    var menuOpen by remember { mutableStateOf(false) }
    val elevation by animateDpAsState(if (dragging) 8.dp else 0.dp, label = "dragElevation")
    Box {
        Card(
            colors = CardDefaults.cardColors(containerColor = Graphite),
            shape = RoundedCornerShape(12.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = elevation),
            modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp)
                .tvFocusAffordance(shape = RoundedCornerShape(12.dp), focusedScale = 1.02f)
                .then(dragModifier)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = if (reorderable) {
                        null
                    } else {
                        {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            menuOpen = true
                        }
                    },
                ),
        ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChannelLogo(channel.logoUrl)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(Carmine))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = channel.name,
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                NowNext(guide, channel.groupTitle, now)
            }
            IconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggleFavorite()
                },
                modifier = Modifier.size(48.dp)
                    .tvFocusAffordance(shape = CircleShape, focusedScale = 1.15f),
            ) {
                Icon(
                    Icons.Filled.Star,
                    contentDescription = stringResource(
                        if (channel.isFavorite) {
                            R.string.catalog_favorite_remove
                        } else {
                            R.string.catalog_favorite_add
                        },
                    ),
                    tint = if (channel.isFavorite) Carmine else MutedText,
                )
            }
            // Con reorden por long-press el menú necesita ancla propia; en TV
            // se muestra siempre porque no hay pulsación larga con el mando.
            if (reorderable || LocalIsTv.current) {
                IconButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier
                        .size(40.dp)
                        .tvFocusAffordance(shape = CircleShape, focusedScale = 1.15f),
                ) {
                    Icon(
                        Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.catalog_channel_actions),
                        tint = MutedText,
                    )
                }
            }
        }
        }
        // Menú contextual: renombrar (la guía sigue casando por el nombre del
        // proveedor) y ocultar el canal de toda la app. En favoritos/categoría
        // se abre desde ⋮; fuera, con pulsación larga sobre la tarjeta.
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            fun dismissAnd(action: () -> Unit): () -> Unit = { menuOpen = false; action() }
            // Con una TV vinculada y conectada se ofrece enviar el canal allí
            // sin dejar de navegar el catálogo local.
            if (remoteTvName != null) {
                DropdownMenuItem(
                    text = {
                        Text(stringResource(R.string.catalog_channel_play_on_tv, remoteTvName))
                    },
                    leadingIcon = { Icon(Icons.Filled.ConnectedTv, contentDescription = null) },
                    onClick = dismissAnd(onPlayOnTv),
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.catalog_channel_rename)) },
                leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                onClick = dismissAnd(onRename),
            )
            if (channel.name != channel.providerName) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.catalog_channel_restore_name)) },
                    leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                    onClick = dismissAnd(onRestoreName),
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.catalog_channel_hide)) },
                leadingIcon = { Icon(Icons.Filled.VisibilityOff, contentDescription = null) },
                onClick = dismissAnd(onHide),
            )
        }
    }
}

/** Resultados "cuándo lo echan": emisiones de la guía sobre la lista de canales. */
@Composable
private fun ProgrammeHitsSection(
    hits: List<LiveTvViewModel.ProgrammeHit>,
    now: State<Long>,
    onHitClick: (LiveTvViewModel.ProgrammeHit) -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
    ) {
        Text(
            text = stringResource(R.string.catalog_programmes_header),
            style = MaterialTheme.typography.labelLarge,
            color = Carmine,
        )
        hits.forEach { hit ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
                    .tvFocusAffordance(shape = RoundedCornerShape(10.dp), focusedScale = 1.02f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Graphite)
                    .clickable(enabled = hit.channelId != null) { onHitClick(hit) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = hit.title,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            append(programmeTimeLabel(hit, now.value))
                            hit.channelName?.let { append(" · ").append(it) }
                            if (hit.channelCount > 1) {
                                append(" · ").append(
                                    stringResource(
                                        R.string.catalog_programme_channels,
                                        hit.channelCount,
                                    ),
                                )
                            }
                        },
                        color = if (hit.startUtc <= now.value) Carmine else MutedText,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun programmeTimeLabel(hit: LiveTvViewModel.ProgrammeHit, now: Long): String {
    if (hit.startUtc <= now) return stringResource(R.string.catalog_programme_now)
    val start = Date(hit.startUtc)
    val today = java.util.Calendar.getInstance().apply { time = Date(now) }
    val airing = java.util.Calendar.getInstance().apply { time = start }
    val sameDay = today.get(java.util.Calendar.YEAR) == airing.get(java.util.Calendar.YEAR) &&
        today.get(java.util.Calendar.DAY_OF_YEAR) == airing.get(java.util.Calendar.DAY_OF_YEAR)
    val tomorrow = (today.clone() as java.util.Calendar)
        .apply { add(java.util.Calendar.DAY_OF_YEAR, 1) }
    val isTomorrow = tomorrow.get(java.util.Calendar.YEAR) == airing.get(java.util.Calendar.YEAR) &&
        tomorrow.get(java.util.Calendar.DAY_OF_YEAR) == airing.get(java.util.Calendar.DAY_OF_YEAR)
    return when {
        sameDay -> stringResource(
            R.string.catalog_programme_today,
            formatTime(hit.startUtc),
        )
        isTomorrow -> stringResource(
            R.string.catalog_programme_tomorrow,
            formatTime(hit.startUtc),
        )
        else -> dateTimeFormat.format(start)
    }
}

@Composable
private fun RenameChannelDialog(
    channel: ChannelEntity,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(channel.id) { mutableStateOf(channel.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.catalog_rename_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text(stringResource(R.string.catalog_rename_field)) },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onSubmit(name) },
                enabled = name.isNotBlank(),
            ) {
                Text(stringResource(R.string.catalog_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.catalog_cancel))
            }
        },
    )
}

@Composable
private fun NowNext(guide: GuideRow?, groupTitle: String?, now: State<Long>) {
    val start = guide?.currentStartUtc
    val end = guide?.currentEndUtc
    val currentTitle = guide?.currentTitle
    when {
        currentTitle != null -> {
            Column {
                Text(
                    text = currentTitle,
                    color = Carmine,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (start != null && end != null && end > start) {
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        // Lectura en la lambda de progreso = fase de draw:
                        // el tic de 30 s redibuja sin recomponer la fila.
                        progress = {
                            ((now.value - start).toFloat() / (end - start).toFloat())
                                .coerceIn(0f, 1f)
                        },
                        color = Carmine,
                        trackColor = GraphiteLight,
                        modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
                    )
                    Text(
                        text = "${formatTime(start)} – ${formatTime(end)}",
                        color = MutedText,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                guide.nextTitle?.let {
                    Text(
                        text = stringResource(
                            R.string.catalog_next_programme,
                            guide.nextStartUtc?.let(::formatTime).orEmpty(),
                            it,
                        ),
                        color = MutedText,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        else -> Text(
            text = groupTitle?.substringAfter(':')
                ?.takeUnless { it.isBlank() || it.all(Char::isDigit) }
                ?: stringResource(R.string.catalog_live_now),
            color = MutedText,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun liveEmptyMessage(filters: LiveTvViewModel.Filters): String = stringResource(
    when {
        filters.query.isNotBlank() -> R.string.catalog_empty_search
        filters.favoritesOnly -> R.string.catalog_empty_favorites
        else -> R.string.catalog_empty_tv
    },
)

// DateFormat no es thread-safe pero sí caro de construir: se cachea uno
// por tipo porque todas las llamadas corren en el hilo de composición.
private val timeFormat = DateFormat.getTimeInstance(DateFormat.SHORT)
private val dateTimeFormat =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)

private fun formatTime(timestamp: Long): String = timeFormat.format(Date(timestamp))

/**
 * Pista de primer uso: banner inferior auto-ocultable (también por la X y por
 * el temporizador del llamante). Se muestra una única vez por instalación.
 */
@Composable
private fun QuickHintBanner(
    text: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shape = RoundedCornerShape(12.dp),
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onClose) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = stringResource(R.string.catalog_close),
                    tint = MaterialTheme.colorScheme.inverseOnSurface,
                )
            }
        }
    }
}
