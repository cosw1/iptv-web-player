package com.iptv.feature.player.tv

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.media3.ui.compose.state.PlayerStateObserver
import androidx.media3.ui.compose.state.rememberPlayPauseButtonState
import com.iptv.core.designsystem.components.IptvAsyncImage
import com.iptv.core.designsystem.tv.tvFocusAffordance
import com.iptv.core.designsystem.tv.tvSafeArea
import com.iptv.feature.player.R
import com.iptv.feature.player.ui.PlayerViewModel
import com.iptv.feature.player.ui.SleepTimerDialog
import com.iptv.feature.player.ui.TracksDialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

private const val CONTROLS_HIDE_DELAY_MS = 8_000L
private const val INFO_HIDE_DELAY_MS = 4_500L
private const val OSD_CONFIRM_DELAY_MS = 2_500L
private const val GUIDE_REFRESH_MS = 60_000L

/** Diálogo modal abierto desde el menú contextual (vive fuera de overlays). */
private enum class TvMenuDialog { TRACKS, SLEEP }

/**
 * Shell de TV player-first: el vídeo es permanente y toda la navegación
 * son overlays sobre él (rail de canales, info, controles, OSD numérico).
 * Reutiliza [PlayerViewModel] — el motor es el mismo que en la pantalla
 * táctil; lo que cambia es el modelo de interacción (teclas, no gestos).
 */
/**
 * Clave de savedStateHandle por la que el catálogo devuelve un canal al
 * reproductor-raíz: en TV nunca se apila un segundo `player/{id}` (cada
 * PlayerViewModel tendría su propio ExoPlayer y sonarían dos pistas).
 */
const val PENDING_TV_CHANNEL_KEY = "tv_pending_channel"

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun TvPlayerScreen(
    /** BACK sin overlays: el nivel de navegación decide (ir al menú). */
    onExit: () -> Unit,
    /** "Salir" del menú contextual: cerrar la app de verdad. */
    onQuit: () -> Unit,
    onBrowse: () -> Unit,
    savedStateHandle: SavedStateHandle? = null,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val player by viewModel.player.collectAsStateWithLifecycle()
    val channelList by viewModel.channelList.collectAsStateWithLifecycle()
    val channelOrder by viewModel.channelOrder.collectAsStateWithLifecycle()
    val hasChannelList by viewModel.hasChannelList.collectAsStateWithLifecycle()
    val nowNext by viewModel.nowNext.collectAsStateWithLifecycle()
    val guideRows by viewModel.guideRows.collectAsStateWithLifecycle()
    val railCategories by viewModel.railCategories.collectAsStateWithLifecycle()
    val railFilter by viewModel.railFilter.collectAsStateWithLifecycle()
    val railLoaded by viewModel.channelListLoaded.collectAsStateWithLifecycle()
    val playPause = player?.let { rememberPlayPauseButtonState(it) }

    // Buffering no tiene holder oficial en media3-ui-compose: se observa
    // con PlayerStateObserver, la primitiva sobre la que se construyen
    // todos los remember*State de la librería.
    var isBuffering by remember { mutableStateOf(false) }
    var isPlaying by remember(player) { mutableStateOf(player?.isPlaying == true) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
        }
        isPlaying = player?.isPlaying == true
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }
    LaunchedEffect(player) {
        val p = player
        if (p == null) {
            isBuffering = false
            return@LaunchedEffect
        }
        PlayerStateObserver(p, Player.EVENT_PLAYBACK_STATE_CHANGED) {
            isBuffering = it.playbackState == Player.STATE_BUFFERING
        }.observe()
    }

    // Posición, búfer y duración para la línea temporal del modo VOD
    // (mismo sondeo que la versión táctil; en directo no aplica).
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var bufferedMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(player, state.isLive) {
        while (true) {
            if (!state.isLive) {
                positionMs = player?.currentPosition?.coerceAtLeast(0L) ?: 0L
                bufferedMs = player?.bufferedPosition?.coerceAtLeast(0L) ?: 0L
                val d = player?.duration ?: 0L
                durationMs = if (d > 0) d else 0L
            }
            delay(500)
        }
    }

    // Relación de aspecto como en la pantalla táctil: FIT → FILL → ZOOM.
    var resizeMode by remember {
        mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT)
    }

    var overlay by remember { mutableStateOf(TvOverlay.NONE) }
    var osdDigits by remember { mutableStateOf("") }
    var menuDialog by remember { mutableStateOf<TvMenuDialog?>(null) }
    // Latido de interacción como Flow, no como estado: cada tecla enrutada
    // lo emite sin recomponer. Como `var by remember` su lectura en el
    // LaunchedEffect recomponía la pantalla entera por pulsación — jank
    // al mantener una flecha sobre la superficie de vídeo.
    val interactions = remember { MutableStateFlow(System.currentTimeMillis()) }

    // Canal elegido en el catálogo: llega por savedStateHandle al volver a
    // este destino y se consume una sola vez (se borra para no releerlo).
    LaunchedEffect(savedStateHandle) {
        savedStateHandle?.getStateFlow(PENDING_TV_CHANNEL_KEY, -1L)?.collect { id ->
            if (id > 0L) {
                viewModel.playChannel(id)
                savedStateHandle.remove<Long>(PENDING_TV_CHANNEL_KEY)
                overlay = TvOverlay.INFO
            }
        }
    }

    val activity = LocalContext.current.findActivity()

    // En TV la pantalla sólo se mantiene encendida mientras hay vídeo reproduciéndose;
    // al pausar (p. ej. por el temporizador de apagado) permite el reposo.
    DisposableEffect(activity, isPlaying) {
        val window = activity?.window
        if (isPlaying) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    fun confirmDigits() {
        val n = osdDigits.toIntOrNull() ?: 0
        osdDigits = ""
        // La lista del rail (puede venir filtrada y es la numeración que el
        // usuario vio) manda cuando ya cargó; si nunca se abrió, se resuelve
        // contra el orden de proveedor — siempre presente en directo.
        val target = if (railLoaded) {
            channelList.getOrNull(n - 1)?.id
        } else {
            channelOrder.getOrNull(n - 1)
        }
        if (target == null) {
            overlay = TvOverlay.NONE
            return
        }
        viewModel.playChannel(target)
        overlay = TvOverlay.INFO
    }

    fun handleAction(action: TvAction) {
        when (action) {
            TvAction.OpenControls -> overlay = TvOverlay.CONTROLS
            TvAction.CloseOverlay -> {
                overlay = TvOverlay.NONE
                osdDigits = ""
                menuDialog = null
            }
            TvAction.OpenRail -> {
                viewModel.requestChannelList()
                overlay = TvOverlay.RAIL
            }
            TvAction.OpenInfo -> overlay = TvOverlay.INFO
            TvAction.OpenGuide -> {
                viewModel.refreshGuide()
                overlay = TvOverlay.GUIDE
            }
            TvAction.OpenMenu -> overlay = TvOverlay.MENU
            TvAction.TogglePlayPause -> playPause?.onClick()
            TvAction.Play -> player?.play()
            TvAction.Pause -> player?.pause()
            is TvAction.SeekBy -> viewModel.seekBy(action.deltaMs)
            is TvAction.ZapBy -> {
                viewModel.playAdjacent(action.delta)
                overlay = TvOverlay.INFO
            }
            TvAction.ZapPrevious -> {
                viewModel.zapToPrevious()
                overlay = TvOverlay.INFO
            }
            is TvAction.Digit -> {
                osdDigits = (osdDigits + action.n).take(4)
                overlay = TvOverlay.NUMBER_OSD
            }
            TvAction.ConfirmDigits -> if (osdDigits.isNotEmpty()) confirmDigits()
            TvAction.Back -> onExit()
        }
    }

    val ctx = TvInputContext(
        overlay = overlay,
        isLive = state.isLive,
        hasChannelList = hasChannelList,
    )

    // En Android moderno (API 35+, "predictive back") la tecla BACK del
    // mando no viaja por onPreviewKeyEvent: llega al OnBackPressedDispatcher
    // y cerraría la actividad directamente. Este handler le da la misma
    // semántica que el router de teclas en todas las versiones: con overlay
    // abierto lo cierra; sin overlay sale de la reproducción.
    BackHandler {
        handleAction(
            if (overlay != TvOverlay.NONE) TvAction.CloseOverlay else TvAction.Back,
        )
    }

    // Sumidero de foco: sin ningún nodo enfocado, las teclas del mando no
    // llegan a onPreviewKeyEvent (Android sólo las despacha por la cadena
    // de foco). La raíz retiene el foco cuando ningún overlay lo reclama;
    // al abrirse un overlay su propio FocusRequester se lo lleva, y al
    // cerrarse éste lo recupera.
    // INFO y el OSD numérico no tienen nada enfocable: también ahí la raíz
    // debe tener el foco. Antes sólo se recuperaba con NONE, así que al
    // elegir canal en el rail/guía (→ INFO) el nodo enfocado desaparecía y
    // el mando quedaba "muerto" hasta que la tarjeta se ocultaba. Lo mismo
    // tras cerrar la tarjeta de error o un diálogo del menú.
    val rootFocus = remember { FocusRequester() }
    val rootOwnsFocus = overlay == TvOverlay.NONE ||
        overlay == TvOverlay.INFO ||
        overlay == TvOverlay.NUMBER_OSD
    LaunchedEffect(rootOwnsFocus, state.errorRes, menuDialog) {
        if (rootOwnsFocus && state.errorRes == null && menuDialog == null) {
            // Un frame de margen: el nodo de la raíz puede no estar
            // adjunto todavía en la primera composición.
            withFrameNanos { }
            runCatching { rootFocus.requestFocus() }
        }
    }

    // Teclas cuyo DOWN se consumió aquí: su UP se consume también, decida lo
    // que decida el router con el overlay ya cambiado. Sin esto el OK que
    // abre los controles llegaba en UP al botón play/pausa recién enfocado
    // (pausa fantasma), y el UP de una flecha consumida movía el foco.
    val consumedDowns = remember { mutableSetOf<Int>() }

    // Auto-ocultado: los controles se repliegan pasado el delay desde la
    // última tecla; la tarjeta info desaparece sola; el OSD confirma solo.
    // isPlaying en la clave: si la cuenta venció en pausa, al reanudar se
    // rearma (antes la barra quedaba fija para siempre).
    LaunchedEffect(overlay, overlay == TvOverlay.CONTROLS && isPlaying) {
        val hideMs = when (overlay) {
            TvOverlay.CONTROLS -> CONTROLS_HIDE_DELAY_MS
            TvOverlay.INFO -> INFO_HIDE_DELAY_MS
            TvOverlay.NUMBER_OSD -> OSD_CONFIRM_DELAY_MS
            else -> return@LaunchedEffect
        }
        // Cada latido reinicia la cuenta; expira sólo si nadie toca el mando.
        var since = interactions.value
        while (true) {
            val wait = hideMs - (System.currentTimeMillis() - since)
            if (wait <= 0) break
            since = withTimeoutOrNull(wait) { interactions.first { it > since } }
                ?: break
        }
        when (overlay) {
            // Al pulsar cualquier tecla se reinicia el contador; cuando deja de
            // usarse el mando (y sigue reproduciendo), la barra se repliega sola.
            TvOverlay.CONTROLS -> if (isPlaying) overlay = TvOverlay.NONE
            TvOverlay.INFO -> if (overlay == TvOverlay.INFO) overlay = TvOverlay.NONE
            TvOverlay.NUMBER_OSD -> if (overlay == TvOverlay.NUMBER_OSD) confirmDigits()
            else -> Unit
        }
    }

    // Mientras la guía está visible sus datos se refrescan cada minuto:
    // la lista es una foto puntual de "ahora y a continuación".
    LaunchedEffect(overlay) {
        while (overlay == TvOverlay.GUIDE) {
            delay(GUIDE_REFRESH_MS)
            if (overlay == TvOverlay.GUIDE) viewModel.refreshGuide()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                val keyCode = event.nativeKeyEvent.keyCode
                if (event.type == KeyEventType.KeyUp) {
                    // El UP sigue al DOWN: consumido sí y sólo si su DOWN lo fue.
                    return@onPreviewKeyEvent consumedDowns.remove(keyCode)
                }
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                // Un DOWN nuevo implica que el UP anterior ya pasó (quizá por
                // otra ventana, p. ej. un diálogo): sin restos de él.
                if (event.nativeKeyEvent.repeatCount == 0) consumedDowns -= keyCode
                // Con un diálogo modal o tarjeta de error abierta, las flechas
                // son suyas: evita que el router las consuma o zapee.
                if (menuDialog != null || state.errorRes != null) return@onPreviewKeyEvent false
                interactions.value = System.currentTimeMillis()
                // BACK nunca se consume aquí: si el view path lo toma en
                // DOWN y navegamos fuera, su KEY_UP cae al dispatcher con
                // la pantalla en transición y cierra la app (visto en
                // emulador). Toda la tecla va al OnBackPressedDispatcher —
                // ver el BackHandler más abajo con la misma semántica.
                if (keyCode == android.view.KeyEvent.KEYCODE_BACK) {
                    return@onPreviewKeyEvent false
                }
                val tvKey = TvKey(
                    code = keyCode,
                    action = TvKeyAction.DOWN,
                    repeat = event.nativeKeyEvent.repeatCount,
                )
                when (val result = routeTvKey(tvKey, ctx)) {
                    is TvKeyResult.Perform -> {
                        consumedDowns += keyCode
                        handleAction(result.action)
                        true
                    }
                    TvKeyResult.Consume -> {
                        consumedDowns += keyCode
                        true
                    }
                    TvKeyResult.Ignore -> false
                }
            },
    ) {
        // PlayerView (no PlayerSurface): AspectRatioFrameLayout da los
        // modos de ajuste del menú y su SubtitleView renderiza las pistas
        // de texto — PlayerSurface no pinta subtítulos en absoluto.
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                }
            },
            update = { view ->
                view.player = player
                view.resizeMode = resizeMode
            },
            onRelease = { view ->
                view.player = null
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Carga inicial / reconexión / pérdida de red.
        val reconnectAttempt = state.reconnectAttempt
        if ((isBuffering || reconnectAttempt != null) &&
            !state.isCasting && !state.isCastConnecting && state.errorRes == null
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.7f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(28.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = when {
                            state.networkLost -> stringResource(R.string.player_no_connection)
                            reconnectAttempt != null ->
                                stringResource(R.string.player_reconnecting, reconnectAttempt)
                            else -> stringResource(R.string.player_loading)
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        // Emitiendo: la superficie queda negra, se informa del destino.
        if (state.isCasting) {
            Surface(
                color = Color.Black.copy(alpha = 0.85f),
                modifier = Modifier.fillMaxSize(),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().tvSafeArea(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Cast,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(56.dp),
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = stringResource(
                            R.string.player_casting_to,
                            state.castDeviceName
                                ?: stringResource(R.string.player_cast_device),
                        ),
                        color = Color.White,
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
            }
        }

        // Error de reproducción: reintentar o salir.
        state.errorRes?.let { res ->
            TvErrorCard(
                message = stringResource(res),
                actionText = stringResource(R.string.player_retry),
                onAction = viewModel::retry,
                onDismiss = onExit,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        // Tarjeta de canal: post-zap e INFO.
        AnimatedVisibility(
            visible = overlay == TvOverlay.INFO && !state.isCasting,
            enter = fadeIn() + slideInHorizontally { -it / 4 },
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomStart).tvSafeArea(),
        ) {
            TvInfoCard(
                // Misma numeración que resuelve la entrada por dígitos: la del
                // rail si ya cargó, si no el orden de zap (antes sin rail
                // abierto la tarjeta nunca mostraba número).
                number = state.channel?.id?.let { id ->
                    if (railLoaded) {
                        channelList.indexOfFirst { it.id == id }
                    } else {
                        channelOrder.indexOf(id)
                    }
                }?.takeIf { it >= 0 }?.plus(1),
                name = state.channel?.name.orEmpty(),
                logoUrl = state.channel?.logoUrl,
                isLive = state.isLive,
                nowNext = nowNext,
            )
        }

        // OSD numérico.
        if (overlay == TvOverlay.NUMBER_OSD) {
            Surface(
                color = Color.Black.copy(alpha = 0.8f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.align(Alignment.TopEnd).tvSafeArea(),
            ) {
                Text(
                    text = osdDigits.ifEmpty { "_" },
                    color = Color.White,
                    style = MaterialTheme.typography.displayMedium,
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp),
                )
            }
        }

        // Rail lateral de canales.
        AnimatedVisibility(
            visible = overlay == TvOverlay.RAIL,
            enter = slideInHorizontally { -it },
            exit = slideOutHorizontally { -it },
            modifier = Modifier.align(Alignment.CenterStart),
        ) {
            TvChannelRail(
                channels = channelList,
                categories = railCategories,
                filter = railFilter,
                currentChannelId = state.channel?.id,
                loaded = railLoaded,
                onFilterPick = viewModel::selectRailFilter,
                onClose = { handleAction(TvAction.CloseOverlay) },
                onPick = { id ->
                    viewModel.playChannel(id)
                    overlay = TvOverlay.INFO
                },
            )
        }

        // Panel EPG (derecha): entra/sale deslizando sobre el vídeo.
        AnimatedVisibility(
            visible = overlay == TvOverlay.GUIDE,
            enter = slideInHorizontally { it },
            exit = slideOutHorizontally { it },
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            TvGuideOverlay(
                rows = guideRows,
                currentChannelId = state.channel?.id,
                onPick = { id ->
                    viewModel.playChannel(id)
                    overlay = TvOverlay.INFO
                },
            )
        }

        // Menú contextual (tecla MENU): acciones sobre la reproducción.
        AnimatedVisibility(
            visible = overlay == TvOverlay.MENU,
            enter = slideInHorizontally { it },
            exit = slideOutHorizontally { it },
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            TvMenuOverlay(
                channelName = state.channel?.name.orEmpty(),
                isFavorite = state.channel?.isFavorite == true,
                aspectModeLabel = stringResource(
                    when (resizeMode) {
                        AspectRatioFrameLayout.RESIZE_MODE_FILL ->
                            R.string.player_aspect_fill
                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM ->
                            R.string.player_aspect_zoom
                        else -> R.string.player_aspect_fit
                    },
                ),
                onCycleAspect = {
                    resizeMode = when (resizeMode) {
                        AspectRatioFrameLayout.RESIZE_MODE_FIT ->
                            AspectRatioFrameLayout.RESIZE_MODE_FILL
                        AspectRatioFrameLayout.RESIZE_MODE_FILL ->
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                },
                onOpenRail = { handleAction(TvAction.OpenRail) },
                onOpenGuide = { handleAction(TvAction.OpenGuide) },
                onBrowse = onBrowse,
                onToggleFavorite = {
                    viewModel.toggleFavorite()
                    overlay = TvOverlay.NONE
                },
                onOpenTracks = {
                    menuDialog = TvMenuDialog.TRACKS
                    overlay = TvOverlay.NONE
                },
                onOpenSleepTimer = {
                    menuDialog = TvMenuDialog.SLEEP
                    overlay = TvOverlay.NONE
                },
                onExit = onQuit,
            )
        }

        // Diálogos lanzados desde el menú: ventana propia, el foco y el
        // BACK los gestiona el propio AlertDialog.
        when (menuDialog) {
            TvMenuDialog.TRACKS -> TracksDialog(
                player = player,
                onDismiss = { menuDialog = null },
            )
            TvMenuDialog.SLEEP -> SleepTimerDialog(
                endAtMs = state.sleepTimerEndAtMs,
                onSelect = { minutes ->
                    viewModel.setSleepTimer(minutes)
                    menuDialog = null
                },
                onDismiss = { menuDialog = null },
            )
            null -> Unit
        }

        // Barra de transporte.
        AnimatedVisibility(
            visible = overlay == TvOverlay.CONTROLS && !state.isCasting,
            enter = fadeIn() + slideInHorizontally { it / 6 },
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            TvControlsOverlay(
                channel = state.channel,
                isLive = state.isLive,
                isPlaying = playPause?.showPlay == false,
                positionMs = positionMs,
                durationMs = durationMs,
                bufferedFraction = if (durationMs > 0) {
                    (bufferedMs.toFloat() / durationMs).coerceIn(0f, 1f)
                } else {
                    0f
                },
                onTogglePlayPause = { handleAction(TvAction.TogglePlayPause) },
                onSeek = { delta -> handleAction(TvAction.SeekBy(delta)) },
                onSeekTo = viewModel::seekTo,
                onOpenRail = { handleAction(TvAction.OpenRail) },
                onOpenTracks = {
                    menuDialog = TvMenuDialog.TRACKS
                    overlay = TvOverlay.NONE
                },
                onOpenMenu = { handleAction(TvAction.OpenMenu) },
                onToggleFavorite = viewModel::toggleFavorite,
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Tarjeta de error a pantalla completa: acción principal + salida. */
@Composable
private fun TvErrorCard(
    message: String,
    actionText: String,
    onAction: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val retryFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { retryFocus.requestFocus() }
    Box(
        modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.82f)).padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().widthIn(max = 460.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = Icons.Filled.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp),
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.player_playback_interrupted),
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = message,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = onAction,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = Color.White,
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .focusRequester(retryFocus)
                        .tvFocusAffordance(shape = RoundedCornerShape(12.dp)),
                ) {
                    Text(actionText, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(4.dp))
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.tvFocusAffordance(),
                ) {
                    Text(
                        stringResource(R.string.player_back),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

/** Tarjeta informativa del canal en curso (post-zap / tecla INFO). */
@Composable
private fun TvInfoCard(
    number: Int?,
    name: String,
    logoUrl: String?,
    isLive: Boolean,
    nowNext: PlayerViewModel.NowNext?,
) {
    Surface(
        color = Color.Black.copy(alpha = 0.78f),
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
        ) {
            if (logoUrl != null) {
                IptvAsyncImage(
                    model = logoUrl,
                    contentDescription = null,
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)),
                )
                Spacer(Modifier.width(14.dp))
            }
            if (number != null) {
                Text(
                    text = number.toString(),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.width(14.dp))
            }
            Column(Modifier.widthIn(max = 420.dp)) {
                Text(
                    text = name,
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(
                        if (isLive) R.string.player_live else R.string.player_on_demand,
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                )
                val current = nowNext?.current
                if (current != null) {
                    Text(
                        text = "${formatTvTime(current.startUtc)} – " +
                            "${formatTvTime(current.endUtc)} · ${current.title}",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    if (current.endUtc > current.startUtc) {
                        val progress = (
                            (System.currentTimeMillis() - current.startUtc).toFloat() /
                                (current.endUtc - current.startUtc).toFloat()
                            ).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { progress },
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = Color.White.copy(alpha = 0.22f),
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp)),
                        )
                    }
                }
                nowNext?.next?.let { next ->
                    Text(
                        text = "› ${formatTvTime(next.startUtc)} · ${next.title}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}
