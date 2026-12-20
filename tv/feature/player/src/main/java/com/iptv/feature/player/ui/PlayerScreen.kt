package com.iptv.feature.player.ui

import android.Manifest
import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.graphics.Rect
import android.util.Rational
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious

import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import com.iptv.core.common.playback.PlaybackErrorKind
import com.iptv.core.designsystem.components.ConfirmDeleteDialog
import com.iptv.core.designsystem.components.LoadingState
import com.iptv.core.storage.entity.DownloadEntity
import com.iptv.core.storage.entity.DownloadStatus
import com.iptv.feature.player.R
import com.iptv.feature.player.ui.CastRouteButton
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Tipo de ajuste por deslizamiento vertical: brillo (izquierda) o volumen. */
private enum class GestureKind { BRIGHTNESS, VOLUME }
private data class GestureHud(val kind: GestureKind, val fraction: Float)
private data class SeekHud(val text: String, val left: Boolean)

/** Pantalla completa cuyos controles operan sobre el Player local o remoto activo. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun PlayerScreen(
    onBack: () -> Unit,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val player by viewModel.player.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var fullscreen by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(false) }
    var playbackState by remember { mutableIntStateOf(Player.STATE_IDLE) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var bufferedMs by remember { mutableLongStateOf(0L) }
    var scrubFraction by remember { mutableStateOf<Float?>(null) }
    var seekHud by remember { mutableStateOf<SeekHud?>(null) }
    var seekHudJob by remember { mutableStateOf<Job?>(null) }
    var channelListVisible by remember { mutableStateOf(false) }
    val channelList by viewModel.channelList.collectAsStateWithLifecycle()
    val hasChannelList by viewModel.hasChannelList.collectAsStateWithLifecycle()

    LaunchedEffect(channelListVisible) {
        if (channelListVisible) viewModel.requestChannelList()
    }
    val isInPipMode by viewModel.isInPipMode.collectAsStateWithLifecycle()
    val castVolume by viewModel.castVolume.collectAsStateWithLifecycle()
    val castMuted by viewModel.castMuted.collectAsStateWithLifecycle()
    val linkedTvName by viewModel.linkedTvName.collectAsStateWithLifecycle()
    val download by viewModel.download.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<DownloadEntity?>(null) }
    var tracksDialogVisible by remember { mutableStateOf(false) }
    var tracksTick by remember { mutableStateOf(0) }
    var resizeMode by remember { mutableStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var sleepDialogVisible by remember { mutableStateOf(false) }
    var gestureHud by remember { mutableStateOf<GestureHud?>(null) }
    var aspectHudRes by remember { mutableStateOf<Int?>(null) }
    var aspectHudJob by remember { mutableStateOf<Job?>(null) }
    var overflowVisible by remember { mutableStateOf(false) }
    var interactionTick by remember { mutableIntStateOf(0) }
    fun bumpControls() {
        controlsVisible = true
        interactionTick++
    }
    val isLandscape =
        LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    val activity = remember(context) { context.findActivity() }
    val audioManager = remember(context) { context.getSystemService(AudioManager::class.java) }
    val hudScope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val a11yManager = remember(context) { context.getSystemService(AccessibilityManager::class.java) }
    var touchExploration by remember { mutableStateOf(a11yManager?.isTouchExplorationEnabled == true) }

    // TalkBack activo: los controles no se auto-ocultan ni el vídeo responde
    // a gestos ambiguos mientras el lector de pantalla está explorando.
    DisposableEffect(a11yManager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { enabled ->
            touchExploration = enabled
        }
        a11yManager?.addTouchExplorationStateChangeListener(listener)
        onDispose { a11yManager?.removeTouchExplorationStateChangeListener(listener) }
    }

    fun readBrightness(): Float =
        activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f } ?: 0.5f

    fun applyBrightness(fraction: Float) {
        activity?.window?.let { window ->
            window.attributes = window.attributes.apply { screenBrightness = fraction }
        }
    }

    fun readVolume(): Float = audioManager?.let {
        val max = it.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        it.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
    } ?: 0f

    fun applyVolume(fraction: Float) {
        audioManager?.let {
            val max = it.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            it.setStreamVolume(
                AudioManager.STREAM_MUSIC,
                (fraction * max).roundToInt().coerceIn(0, max),
                0,
            )
        }
    }

    // La pantalla vuelve al brillo del sistema al salir del reproductor.
    DisposableEffect(Unit) {
        onDispose {
            activity?.window?.let { w ->
                w.attributes = w.attributes.apply {
                    screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                }
            }
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
            override fun onPlaybackStateChanged(state: Int) { playbackState = state }
            override fun onTracksChanged(tracks: Tracks) { tracksTick++ }
        }
        playbackState = player?.playbackState ?: Player.STATE_IDLE
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }

    // Android 13+: el servicio de Cast publica notificación de control y la
    // búsqueda de dispositivos usa NEARBY_WIFI_DEVICES. Se piden en contexto,
    // la primera vez que el botón de Cast está disponible; el flag persiste
    // para no re-pedirlos en cada arranque si el usuario los rechaza.
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { }
    LaunchedEffect(state.castButtonAvailable) {
        if (state.castButtonAvailable && Build.VERSION.SDK_INT >= 33 && !viewModel.wasMediaPermsAsked()) {
            viewModel.markMediaPermsAsked()
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.POST_NOTIFICATIONS,
                    Manifest.permission.NEARBY_WIFI_DEVICES,
                ),
            )
        }
    }

    DisposableEffect(fullscreen) {
        val window = activity?.window
        val controller = window?.let { WindowInsetsControllerCompat(it, it.decorView) }
        if (fullscreen) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
            controller?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Mantener pantalla encendida mientras haya vídeo reproduciéndose (en
    // vertical y horizontal); al pausar (incluido el temporizador) se libera.
    DisposableEffect(activity, isPlaying) {
        val window = activity?.window
        if (isPlaying) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    LaunchedEffect(playbackState) {
        if (playbackState == Player.STATE_ENDED) controlsVisible = true
    }

    // Girar a horizontal entra en pantalla completa solo (estilo YouTube);
    // volver a vertical la deshace. Si el usuario sale manualmente estando
    // horizontal no se re-impone: el efecto sólo corre al CAMBIAR la
    // orientación. En PiP no se toca la orientación ni las barras.
    LaunchedEffect(isLandscape) {
        if (!isInPipMode) fullscreen = isLandscape
    }

    // Posición, búfer y duración para la barra de progreso en VOD.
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

    // PiP: al salir con Home se minimiza si hay reproducción local en curso.
    // Durante Cast no tiene sentido: el PiP mostraría una ventana negra.
    fun syncPipAutoEnter(enabled: Boolean) {
        viewModel.setPipAutoEnter(enabled)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                activity?.setPictureInPictureParams(
                    PictureInPictureParams.Builder()
                        .setAspectRatio(Rational(16, 9))
                        .setSourceRectHint(activity.pipSourceRect())
                        .setAutoEnterEnabled(enabled)
                        .build(),
                )
            }
        }
    }

    LaunchedEffect(isPlaying, state.isCasting) {
        syncPipAutoEnter(isPlaying && !state.isCasting)
    }

    // Sincroniza el volumen del receptor al entrar en modo Cast.
    LaunchedEffect(state.isCasting) {
        if (state.isCasting) viewModel.refreshCastVolume()
    }
    // Al salir de la pantalla hay que desarmar también el autoEnter de la
    // Activity: si queda activo, salir de la app desde otra pantalla abre
    // un PiP vacío aunque ya no se esté reproduciendo nada.
    DisposableEffect(Unit) {
        onDispose { syncPipAutoEnter(false) }
    }

    // Auto-ocultado de controles mientras se reproduce (como en cualquier
    // reproductor moderno); pausado, al arrastrar la barra, con menús/diálogos
    // o lista de canales abiertos o con TalkBack activo permanecen visibles.
    LaunchedEffect(
        controlsVisible, isPlaying, fullscreen,
        scrubFraction == null, channelListVisible,
        overflowVisible, tracksDialogVisible, sleepDialogVisible,
        touchExploration, interactionTick,
    ) {
        if (controlsVisible && isPlaying && scrubFraction == null &&
            !channelListVisible && !overflowVisible &&
            !tracksDialogVisible && !sleepDialogVisible && !touchExploration
        ) {
            delay(CONTROLS_HIDE_DELAY_MS)
            controlsVisible = false
        }
    }

    fun cycleAspectMode() {
        bumpControls()
        resizeMode = when (resizeMode) {
            AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            AspectRatioFrameLayout.RESIZE_MODE_FILL -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        aspectHudRes = when (resizeMode) {
            AspectRatioFrameLayout.RESIZE_MODE_FILL -> R.string.player_aspect_fill
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> R.string.player_aspect_zoom
            else -> R.string.player_aspect_fit
        }
        aspectHudJob?.cancel()
        aspectHudJob = hudScope.launch {
            delay(GESTURE_HUD_MS)
            aspectHudRes = null
        }
    }

    BackHandler {
        when {
            channelListVisible -> channelListVisible = false
            fullscreen -> fullscreen = false
            else -> onBack()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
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

        // Toque simple: mostrar/ocultar controles al instante (la espera del
        // detector de doble toque hacía lenta la respuesta). Doble toque en
        // VOD: ±10 s según la mitad de la pantalla. En PiP no hay gestos.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(state.isLive, isInPipMode) {
                    if (isInPipMode) return@pointerInput
                    var lastTapAt = 0L
                    detectTapGestures { offset ->
                        val now = SystemClock.uptimeMillis()
                        val isDoubleTap = now - lastTapAt <= ViewConfiguration.getDoubleTapTimeout()
                        lastTapAt = now
                        if (isDoubleTap && !state.isLive) {
                            bumpControls()
                            val delta = if (offset.x < size.width / 2f) -SEEK_STEP_MS else SEEK_STEP_MS
                            viewModel.seekBy(delta)
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            seekHud = SeekHud(
                                text = if (delta < 0) "-10 s" else "+10 s",
                                left = delta < 0,
                            )
                            seekHudJob?.cancel()
                            seekHudJob = hudScope.launch {
                                delay(SEEK_HUD_MS)
                                seekHud = null
                            }
                        } else {
                            controlsVisible = !controlsVisible
                        }
                    }
                }
                .pointerInput(state.isCasting, isInPipMode) {
                    if (isInPipMode) return@pointerInput
                    var kind = GestureKind.VOLUME
                    var fraction = 0f
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            kind = if (offset.x < size.width / 2f) {
                                GestureKind.BRIGHTNESS
                            } else {
                                GestureKind.VOLUME
                            }
                            fraction = if (kind == GestureKind.BRIGHTNESS) {
                                readBrightness()
                            } else if (state.isCasting) {
                                castVolume
                            } else {
                                readVolume()
                            }
                            gestureHud = GestureHud(kind, fraction)
                        },
                        onVerticalDrag = { change, amount ->
                            change.consume()
                            fraction = (fraction - amount / (size.height * 0.6f)).coerceIn(0f, 1f)
                            if (kind == GestureKind.BRIGHTNESS) {
                                applyBrightness(fraction)
                            } else if (state.isCasting) {
                                viewModel.setCastVolume(fraction)
                            } else {
                                applyVolume(fraction)
                            }
                            gestureHud = GestureHud(kind, fraction)
                        },
                        onDragEnd = {
                            hudScope.launch {
                                delay(GESTURE_HUD_MS)
                                gestureHud = null
                            }
                        },
                        onDragCancel = { gestureHud = null },
                    )
                },
        )

        // Indicador temporal de brillo/volumen tras el gesto.
        gestureHud?.let { hud ->
            Surface(
                color = Color.Black.copy(alpha = 0.7f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .align(if (hud.kind == GestureKind.BRIGHTNESS) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(24.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (hud.kind == GestureKind.BRIGHTNESS) {
                            Icons.Filled.BrightnessMedium
                        } else {
                            Icons.AutoMirrored.Filled.VolumeUp
                        },
                        contentDescription = stringResource(
                            if (hud.kind == GestureKind.BRIGHTNESS) {
                                R.string.player_brightness
                            } else {
                                R.string.player_volume
                            },
                        ),
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${(hud.fraction * 100).roundToInt()}%",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }

        // Confirmación breve del modo de aspecto al ciclar Ajustar/Rellenar/Zoom.
        aspectHudRes?.let { res ->
            Surface(
                color = Color.Black.copy(alpha = 0.7f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 64.dp),
            ) {
                Text(
                    text = stringResource(res),
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                )
            }
        }

        // Confirmación breve del salto ±10 s en el lado donde se tocó.
        seekHud?.let { hud ->
            Surface(
                color = Color.Black.copy(alpha = 0.7f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .align(if (hud.left) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(24.dp),
            ) {
                Text(
                    text = hud.text,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                )
            }
        }

        // Emitiendo: la superficie de vídeo queda negra en el teléfono porque
        // el contenido va a la TV. Se muestra una pantalla informativa con el
        // canal, el dispositivo y el control de volumen siempre accesible.
        if (state.isCasting && !isInPipMode) {
            CastBackdrop(
                state = state,
                volume = castVolume,
                muted = castMuted,
                onVolumeChange = viewModel::setCastVolume,
                onMuteToggle = { viewModel.setCastMuted(!castMuted) },
                onStopCasting = viewModel::returnToMobile,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Negociación Cast: desde que el usuario elige el dispositivo hasta
        // que el receptor confirma la carga pueden pasar segundos; sin este
        // indicador no se percibe que la emisión está en curso.
        if (state.isCastConnecting && !state.isCasting && !isInPipMode) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator(color = PlayerCarmine)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Cast,
                        contentDescription = null,
                        tint = PlayerMuted,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            R.string.player_cast_connecting,
                            state.castDeviceName
                                ?: stringResource(R.string.player_cast_device),
                        ),
                        color = PlayerMuted,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Un stream que no arranca dejaba la pantalla negra sin feedback:
        // mientras bufferiza se muestra un indicador, visible aunque los
        // controles estén ocultos. Si el ViewModel está reconectando se dice
        // explícito (con el nº de intento) y sin red se avisa de que la
        // reproducción se reanudará sola.
        val reconnectAttempt = state.reconnectAttempt
        if ((playbackState == Player.STATE_BUFFERING || reconnectAttempt != null) &&
            !isInPipMode && !state.isCasting && !state.isCastConnecting &&
            state.errorRes == null
        ) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator(color = PlayerCarmine)
                Spacer(Modifier.height(12.dp))
                Text(
                    text = when {
                        state.networkLost -> stringResource(R.string.player_no_connection)
                        reconnectAttempt != null ->
                            stringResource(R.string.player_reconnecting, reconnectAttempt)
                        else -> stringResource(R.string.player_loading)
                    },
                    color = PlayerMuted,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        AnimatedVisibility(
            visible = controlsVisible && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier.fillMaxWidth().height(160.dp).align(Alignment.TopCenter).background(
                        Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.92f), Color.Transparent)),
                    ),
                )
                Box(
                    Modifier.fillMaxWidth().height(120.dp).align(Alignment.BottomCenter).background(
                        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))),
                    ),
                )

                Column(
                    modifier = Modifier.fillMaxWidth().statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.size(48.dp).clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.45f)),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.player_back),
                                tint = Color.White,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Box(Modifier.size(6.dp, 36.dp).clip(CircleShape).background(PlayerCarmine))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = state.channel?.name.orEmpty(),
                                color = Color.White,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            PlayerStatus(state)
                        }
                        IconButton(
                            onClick = {
                                bumpControls()
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                viewModel.toggleFavorite()
                            },
                            modifier = Modifier.size(48.dp).clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.45f)),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = stringResource(
                                    if (state.channel?.isFavorite == true) {
                                        R.string.player_favorite_remove
                                    } else {
                                        R.string.player_favorite_add
                                    },
                                ),
                                tint = if (state.channel?.isFavorite == true) PlayerCarmine else Color.White,
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        IconButton(
                            onClick = {
                                bumpControls()
                                sleepDialogVisible = true
                            },
                            modifier = Modifier.size(48.dp).clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.45f)),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Bedtime,
                                contentDescription = stringResource(R.string.player_sleep_timer),
                                tint = if (state.sleepTimerEndAtMs != null) PlayerCarmine else Color.White,
                            )
                        }
                    }
                    // Segunda fila: acciones secundarias — deja espacio real al
                    // título en pantallas estrechas (antes se aplastaba).
                    // En horizontal los iconos secundarios se pliegan en un
                    // menú "⋮" para no cubrir el vídeo de botones.
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (!isLandscape) {
                            if (state.isLive && hasChannelList) {
                                IconButton(
                                    onClick = {
                                        bumpControls()
                                        channelListVisible = !channelListVisible
                                    },
                                    modifier = Modifier.size(48.dp).clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.45f)),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.List,
                                        contentDescription = stringResource(R.string.player_channel_list),
                                        tint = Color.White,
                                    )
                                }
                                Spacer(Modifier.width(4.dp))
                            }
                            IconButton(
                                onClick = {
                                    bumpControls()
                                    tracksDialogVisible = true
                                },
                                modifier = Modifier.size(48.dp).clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.45f)),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Subtitles,
                                    contentDescription = stringResource(R.string.player_tracks),
                                    tint = Color.White,
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            if (!state.isCasting) {
                                // Descargar para ver sin conexión (sólo VOD).
                                if (!state.isLive) {
                                    IconButton(
                                        onClick = {
                                            bumpControls()
                                            val d = download
                                            if (d?.status == DownloadStatus.DONE) {
                                                pendingDelete = d
                                            } else {
                                                viewModel.toggleDownload()
                                            }
                                        },
                                        modifier = Modifier.size(48.dp).clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.45f)),
                                    ) {
                                        DownloadButtonContent(download)
                                    }
                                    Spacer(Modifier.width(4.dp))
                                }
                                IconButton(
                                    onClick = ::cycleAspectMode,
                                    modifier = Modifier.size(48.dp).clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.45f)),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AspectRatio,
                                        contentDescription = stringResource(R.string.player_aspect_ratio),
                                        tint = Color.White,
                                    )
                                }
                                Spacer(Modifier.width(4.dp))
                                IconButton(
                                    onClick = { activity?.enterPip() },
                                    modifier = Modifier.size(48.dp).clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.45f)),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PictureInPictureAlt,
                                        contentDescription = stringResource(R.string.player_pip),
                                        tint = Color.White,
                                    )
                                }
                                Spacer(Modifier.width(4.dp))
                            }
                        }
                        CastRouteButton(
                            contentDescription = stringResource(R.string.player_cast),
                            modifier = Modifier.size(48.dp),
                            linkedTvName = linkedTvName,
                            onSendToLinkedTv = viewModel::sendToLinkedTv,
                        )
                        Spacer(Modifier.width(4.dp))
                        if (isLandscape) {
                            Box {
                                IconButton(
                                    onClick = {
                                        bumpControls()
                                        overflowVisible = true
                                    },
                                    modifier = Modifier.size(48.dp).clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.45f)),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.MoreVert,
                                        contentDescription = stringResource(R.string.player_more),
                                        tint = Color.White,
                                    )
                                }
                                DropdownMenu(
                                    expanded = overflowVisible,
                                    onDismissRequest = { overflowVisible = false },
                                ) {
                                    if (state.isLive && hasChannelList) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.player_channel_list)) },
                                            leadingIcon = {
                                                Icon(Icons.AutoMirrored.Filled.List, contentDescription = null)
                                            },
                                            onClick = {
                                                overflowVisible = false
                                                bumpControls()
                                                channelListVisible = !channelListVisible
                                            },
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.player_tracks)) },
                                        leadingIcon = {
                                            Icon(Icons.Filled.Subtitles, contentDescription = null)
                                        },
                                        onClick = {
                                            overflowVisible = false
                                            bumpControls()
                                            tracksDialogVisible = true
                                        },
                                    )
                                    if (!state.isCasting) {
                                        if (!state.isLive) {
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        stringResource(
                                                            when (download?.status) {
                                                                DownloadStatus.DONE -> R.string.player_downloaded
                                                                DownloadStatus.QUEUED,
                                                                DownloadStatus.DOWNLOADING -> R.string.player_download_cancel
                                                                DownloadStatus.FAILED -> R.string.player_download_failed
                                                                else -> R.string.player_download
                                                            },
                                                        ),
                                                    )
                                                },
                                                leadingIcon = {
                                                    Box(
                                                        modifier = Modifier.size(24.dp),
                                                        contentAlignment = Alignment.Center,
                                                    ) { DownloadButtonContent(download) }
                                                },
                                                onClick = {
                                                    overflowVisible = false
                                                    bumpControls()
                                                    val d = download
                                                    if (d?.status == DownloadStatus.DONE) {
                                                        pendingDelete = d
                                                    } else {
                                                        viewModel.toggleDownload()
                                                    }
                                                },
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.player_aspect_ratio)) },
                                            leadingIcon = {
                                                Icon(Icons.Filled.AspectRatio, contentDescription = null)
                                            },
                                            onClick = {
                                                overflowVisible = false
                                                cycleAspectMode()
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.player_pip)) },
                                            leadingIcon = {
                                                Icon(Icons.Filled.PictureInPictureAlt, contentDescription = null)
                                            },
                                            onClick = {
                                                overflowVisible = false
                                                activity?.enterPip()
                                            },
                                        )
                                    }
                                }
                            }
                        } else {
                            IconButton(
                                onClick = { fullscreen = !fullscreen },
                                modifier = Modifier.size(48.dp).clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.45f)),
                            ) {
                                Icon(
                                    imageVector = if (fullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                                    contentDescription = stringResource(
                                        if (fullscreen) R.string.player_exit_fullscreen else R.string.player_fullscreen,
                                    ),
                                    tint = Color.White,
                                )
                            }
                        }
                    }
                }

                Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (state.isLive) {
                            IconButton(
                                onClick = {
                                    bumpControls()
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    viewModel.playAdjacent(-1)
                                },
                                modifier = Modifier.size(56.dp).clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.5f)),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SkipPrevious,
                                    contentDescription = stringResource(R.string.player_previous_channel),
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp),
                                )
                            }
                            Spacer(Modifier.width(28.dp))
                        } else {
                            IconButton(
                                onClick = {
                                    bumpControls()
                                    viewModel.seekBy(-SEEK_STEP_MS)
                                },
                                modifier = Modifier.size(56.dp).clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.5f)),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Replay10,
                                    contentDescription = stringResource(R.string.player_seek_back),
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp),
                                )
                            }
                            Spacer(Modifier.width(28.dp))
                        }
                        if (playbackState == Player.STATE_BUFFERING) {
                            // El spinner lo dibuja el overlay centrado; el hueco
                            // mantiene la fila de transporte alineada.
                            Spacer(Modifier.size(72.dp))
                        } else {
                            IconButton(
                                onClick = {
                                    bumpControls()
                                    player?.let {
                                        if (it.playbackState == Player.STATE_ENDED) {
                                            it.seekTo(0L)
                                            it.play()
                                        } else if (it.isPlaying) {
                                            it.pause()
                                        } else {
                                            it.play()
                                        }
                                    }
                                },
                                modifier = Modifier.size(72.dp).clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.5f)),
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = stringResource(
                                        if (isPlaying) R.string.player_pause else R.string.player_play,
                                    ),
                                    tint = Color.White,
                                    modifier = Modifier.size(36.dp),
                                )
                            }
                        }
                        Spacer(Modifier.width(28.dp))
                        if (state.isLive) {
                            IconButton(
                                onClick = {
                                    bumpControls()
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    viewModel.playAdjacent(1)
                                },
                                modifier = Modifier.size(56.dp).clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.5f)),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SkipNext,
                                    contentDescription = stringResource(R.string.player_next_channel),
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp),
                                )
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    bumpControls()
                                    viewModel.seekBy(SEEK_STEP_MS)
                                },
                                modifier = Modifier.size(56.dp).clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.5f)),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Forward10,
                                    contentDescription = stringResource(R.string.player_seek_forward),
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp),
                                )
                            }
                        }
                    }
                }

                // En horizontal el botón de pantalla completa vive abajo a la
                // derecha (estilo YouTube), fuera de la fila superior de
                // acciones.
                if (!state.isLive && durationMs > 0) {
                    Row(
                        modifier = Modifier.align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SeekBar(
                            positionMs = positionMs,
                            durationMs = durationMs,
                            bufferedFraction = (bufferedMs.toFloat() / durationMs).coerceIn(0f, 1f),
                            scrubFraction = scrubFraction,
                            onScrub = { scrubFraction = it },
                            onScrubFinished = { fraction ->
                                player?.seekTo((fraction * durationMs).toLong())
                                scrubFraction = null
                            },
                            modifier = Modifier.weight(1f),
                        )
                        if (isLandscape) {
                            Spacer(Modifier.width(8.dp))
                            FullscreenToggle(fullscreen = fullscreen) {
                                fullscreen = !fullscreen
                            }
                        }
                    }
                } else if (isLandscape) {
                    FullscreenToggle(
                        fullscreen = fullscreen,
                        modifier = Modifier.align(Alignment.BottomEnd)
                            .padding(end = 20.dp, bottom = 20.dp),
                    ) {
                        fullscreen = !fullscreen
                    }
                }
            }
        }

        // Scrim + lista lateral de canales: zapping sin salir del reproductor.
        AnimatedVisibility(
            visible = channelListVisible && state.isLive && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable { channelListVisible = false },
            )
        }
        AnimatedVisibility(
            visible = channelListVisible && state.isLive && !isInPipMode,
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            ChannelListPanel(
                channels = channelList,
                currentId = state.channel?.id,
                onSelect = { id ->
                    channelListVisible = false
                    viewModel.playChannel(id)
                },
            )
        }

        if (tracksDialogVisible) {
            // tracksTick fuerza recomposición cuando cambian las pistas.
            @Suppress("UNUSED_EXPRESSION") tracksTick
            TracksDialog(player = player, onDismiss = { tracksDialogVisible = false })
        }

        if (sleepDialogVisible) {
            SleepTimerDialog(
                endAtMs = state.sleepTimerEndAtMs,
                onSelect = { minutes ->
                    viewModel.setSleepTimer(minutes)
                    sleepDialogVisible = false
                },
                onDismiss = { sleepDialogVisible = false },
            )
        }

        pendingDelete?.let { dl ->
            ConfirmDeleteDialog(
                title = stringResource(R.string.player_download_delete_title),
                text = stringResource(R.string.player_download_delete_confirm),
                onConfirm = {
                    pendingDelete = null
                    viewModel.deleteDownload()
                },
                onDismiss = { pendingDelete = null },
            )
            @Suppress("UNUSED_EXPRESSION") dl
        }

        val externalUrl = state.channel?.streamUrl
        val canOpenExternal = (state.errorKind == PlaybackErrorKind.CODEC ||
            state.errorKind == PlaybackErrorKind.FORMAT) && !externalUrl.isNullOrBlank()
        when {
            state.channel == null && state.errorRes == null -> LoadingState()
            state.errorRes != null -> ErrorOverlay(
                message = stringResource(state.errorRes!!),
                detail = state.castErrorDetail,
                actionText = if (state.showReturnToMobile) {
                    stringResource(R.string.player_return_to_mobile)
                } else {
                    stringResource(R.string.player_retry)
                },
                onAction = if (state.showReturnToMobile) viewModel::returnToMobile else viewModel::retry,
                onOpenExternal = if (canOpenExternal) {
                    {
                        runCatching {
                            val intent = Intent(Intent.ACTION_VIEW)
                                .setDataAndType(Uri.parse(externalUrl), "video/*")
                            context.startActivity(Intent.createChooser(intent, null))
                        }
                    }
                } else {
                    null
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)

private const val CONTROLS_HIDE_DELAY_MS = 4_000L
private const val SEEK_STEP_MS = 10_000L
private const val GESTURE_HUD_MS = 900L
private const val SEEK_HUD_MS = 700L

private fun Activity.enterPip() {
    runCatching {
        enterPictureInPictureMode(
            android.app.PictureInPictureParams.Builder()
                .setAspectRatio(android.util.Rational(16, 9))
                .setSourceRectHint(pipSourceRect())
                .build(),
        )
    }
}

/** El vídeo ocupa toda la ventana del reproductor; el hint guía la
 *  animación de transición a PiP. */
private fun Activity?.pipSourceRect(): Rect {
    val rect = Rect()
    this?.window?.decorView?.getWindowVisibleDisplayFrame(rect)
    return rect
}

private fun android.content.Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is android.content.ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

