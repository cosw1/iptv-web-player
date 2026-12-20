package com.iptv.feature.player.session

import com.iptv.core.network.DEFAULT_USER_AGENT
import com.iptv.core.storage.entity.ChannelEntity
import com.iptv.core.storage.entity.SourceEntity

/**
 * Resolución de cabeceras HTTP de un stream: prioridad a las propias del
 * canal (#EXTVLCOPT user-agent / referrer) sobre las de su fuente.
 */
internal fun streamHeadersFor(channel: ChannelEntity, source: SourceEntity?): Pair<String, String?> {
    val userAgent = channel.userAgent?.takeIf { it.isNotBlank() }
        ?: source?.userAgent ?: DEFAULT_USER_AGENT
    val referrer = channel.referrer?.takeIf { it.isNotBlank() }
        ?: source?.referrer?.takeIf { it.isNotBlank() }
    return userAgent to referrer
}

internal fun requestHeaders(userAgent: String, referrer: String?) = buildMap {
    put("User-Agent", userAgent)
    referrer?.let { put("Referer", it) }
}
