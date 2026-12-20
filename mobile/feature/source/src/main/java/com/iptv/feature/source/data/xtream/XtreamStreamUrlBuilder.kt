package com.iptv.feature.source.data.xtream

import okhttp3.HttpUrl.Companion.toHttpUrl

object XtreamStreamUrlBuilder {

    fun live(baseUrl: String, username: String, password: String, streamId: Long, extension: String?): String =
        stream(baseUrl, "live", username, password, streamId.toString(), extension)

    fun movie(baseUrl: String, username: String, password: String, streamId: Long, extension: String?): String =
        stream(baseUrl, "movie", username, password, streamId.toString(), extension)

    /**
     * Forma `{baseUrl}/{kind}/{user}/{pass}/{id}.{ext}` para cualquier tipo
     * de stream Xtream ("live", "movie", "series"). La extensión se sanea a
     * alfanumérica: si falta o es inválida se usa "ts" en directo y "mp4"
     * en el resto.
     */
    fun stream(
        baseUrl: String,
        kind: String,
        username: String,
        password: String,
        id: String,
        extension: String?,
    ): String {
        val safeExtension = extension?.trim()?.removePrefix(".")
            ?.takeIf { it.matches(Regex("[A-Za-z0-9]+")) }
            ?: if (kind == "live") "ts" else "mp4"
        return baseUrl.toHttpUrl().newBuilder()
            .addPathSegment(kind)
            .addPathSegment(username)
            .addPathSegment(password)
            .addPathSegment("$id.$safeExtension")
            .build()
            .toString()
    }
}
