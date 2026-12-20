package com.iptv.core.designsystem.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.decode.BitmapFactoryDecoder
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.iptv.core.designsystem.tv.LocalIsTv

/**
 * Imagen de red con el tratamiento común de la app: fundido de entrada y
 * marcador grafito mientras carga o si la URL falla. Sin él los pósters y
 * logos aparecían de golpe o dejaban huecos vacíos.
 *
 * [onError] permite al llamador sustituir el marcador por un fallback con
 * más significado (p. ej. el icono de play en los logos de canal). Es una
 * lambda vacía a propósito: exponer el `Error` de Coil obligaría a todos
 * los consumidores a declarar coil-compose sólo para tipar el callback.
 *
 * [fadeIn] desactiva el fundido de entrada: en parrillas densas cada póster
 * que entra durante un fling lanzaba una transición alfa simultánea — jank
 * medible. En héroes y fichas sigue activo. En TV se ignora siempre: cada
 * fila que se revela al navegar con el mando lanzaba el mismo coste.
 *
 * [animated] = false decodifica sólo el primer fotograma de GIF/WebP
 * animados: un póster animado re-decodifica a ~10fps y cada tick invalida
 * y re-graba el árbol de dibujo — jank sostenido medido durante el scroll.
 * La animación queda reservada a los logos de canal.
 */
@Composable
fun IptvAsyncImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    onError: (() -> Unit)? = null,
    fadeIn: Boolean = true,
    animated: Boolean = false,
) {
    val placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceVariant)
    val fade = fadeIn && !LocalIsTv.current
    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current)
            .data(model)
            .apply {
                if (fade) crossfade(true)
                if (!animated) decoderFactory(BitmapFactoryDecoder.Factory())
            }
            .build(),
        contentDescription = contentDescription,
        contentScale = contentScale,
        placeholder = placeholder,
        error = placeholder,
        fallback = placeholder,
        onError = onError?.let { cb -> { cb() } },
        modifier = modifier,
    )
}
