package com.iptv.app

import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.iptv.core.common.pip.PipController
import com.iptv.core.common.platform.isTelevision
import com.iptv.core.designsystem.theme.IptvTheme
import com.iptv.feature.cast.CastVolumeKeyHandler
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var pipController: PipController
    @Inject lateinit var castVolumeKeys: CastVolumeKeyHandler

    override fun onCreate(savedInstanceState: Bundle?) {
        // Icono de marca durante el arranque; el tema Splash cede a
        // Theme.IPTVApp cuando Compose dibuja el primer frame (BrandSplash
        // usa el mismo icono y fondo, así que la continuidad es total).
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            IptvTheme {
                IptvApp(isTv = isTelevision())
            }
        }
    }

    /** Si el reproductor está activo, salir con Home minimiza a PiP. */
    override fun onUserLeaveHint() {
        if (pipController.autoEnterOnUserLeave) enterPip()
        super.onUserLeaveHint()
    }

    private fun enterPip() {
        runCatching {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .setSourceRectHint(pipSourceRect())
            // Android 12+: la transición a PiP al salir es fluida y no depende
            // del callback onUserLeaveHint (navigation gestures lo omiten).
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                params.setAutoEnterEnabled(true)
            }
            enterPictureInPictureMode(params.build())
        }
    }

    /** El vídeo del reproductor ocupa toda la ventana; el hint guía la
     *  animación de transición a PiP. */
    private fun pipSourceRect(): Rect {
        val rect = Rect()
        window.decorView.getWindowVisibleDisplayFrame(rect)
        return rect
    }

    /** Con una sesión Cast activa, las teclas de volumen controlan la TV. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean =
        castVolumeKeys.handle(event) || super.onKeyDown(keyCode, event)

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
        castVolumeKeys.handle(event) || super.onKeyUp(keyCode, event)

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pipController.onPipModeChanged(isInPictureInPictureMode)
    }
}
