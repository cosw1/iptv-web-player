package com.iptv.feature.source.data.xtream

import okhttp3.HttpUrl.Companion.toHttpUrl

object XtreamStreamUrlBuilder {

    fun live(baseUrl: String, username: String, password: String, streamId: Long, extension: String?): String =
        stream(baseUrl, "live", username, password, streamId.toString(), extension)

    fun movie(baseUrl: String, username: String, password: String, streamId: Long, extension: String?): String =
        stream(baseUrl, "movie", username, password, streamId.toString(), extension)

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
            ?: if (kind == "live") "m3u8" else "mp4"
        return baseUrl.toHttpUrl().newBuilder()
            .addPathSegment(kind)
            .addPathSegment(username)
            .addPathSegment(password)
            .addPathSegment("$id.$safeExtension")
            .build()
            .toString()
    }
}
