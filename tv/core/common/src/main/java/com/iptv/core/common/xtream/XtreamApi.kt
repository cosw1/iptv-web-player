package com.iptv.core.common.xtream

import java.io.IOException

/**
 * Fallo al invocar `player_api.php` de un panel Xtream: la URL del panel no
 * es válida, el servidor respondió un código no exitoso ([httpCode]) o el
 * cuerpo llegó vacío. Los errores de transporte siguen llegando como
 * [IOException] plana.
 */
class XtreamApiException(
    message: String,
    val httpCode: Int? = null,
    cause: Throwable? = null,
) : IOException(message, cause)

/**
 * Contrato neutral del protocolo Xtream Codes: unifica la construcción de
 * URLs de `player_api.php` y de streams `{base}/{tipo}/{user}/{pass}/{id}.{ext}`
 * para que los features no reimplementen el esquema por su cuenta.
 *
 * La implementación vive en `:feature:source` (`XtreamClient`). La firma usa
 * sólo tipos neutros (sin OkHttp ni serialización) para no contaminar el
 * classpath de los consumidores.
 */
interface XtreamApi {

    /**
     * GET a `{baseUrl}/player_api.php?username&password&action=<action>&<params>`.
     *
     * @return cuerpo de la respuesta en crudo; el caller decide cómo parsearlo.
     * @throws XtreamApiException URL inválida, HTTP no exitoso o cuerpo vacío.
     * @throws IOException error de transporte.
     */
    suspend fun callPanel(
        baseUrl: String,
        username: String,
        password: String,
        action: String,
        params: Map<String, String> = emptyMap(),
        userAgent: String? = null,
    ): String

    /**
     * URL de stream `{baseUrl}/{kind}/{user}/{pass}/{id}.{ext}`.
     * [kind] es el segmento Xtream ("live", "movie", "series"). La extensión
     * se sanea a alfanumérica; si falta o es inválida se usa "ts" para
     * "live" y "mp4" para el resto.
     */
    fun streamUrl(
        baseUrl: String,
        username: String,
        password: String,
        kind: String,
        id: String,
        extension: String?,
    ): String
}
