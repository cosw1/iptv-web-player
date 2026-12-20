package com.iptv.feature.cast

/**
 * Reescritura de manifiestos HLS/DASH para que el receptor Cast resuelva
 * segmentos y recursos a través del proxy local, y codec de los tokens
 * URL-safe que llevan las URLs upstream en los paths del proxy.
 *
 * IMPORTANT: el host anunciado debe ser la dirección LAN del teléfono — el
 * manifiesto lo parsea el Chromecast, así que "localhost" apuntaría a la
 * propia TV y cada fetch de segmento fallaría.
 */

internal fun encodeUrlToken(url: String): String =
    java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(url.toByteArray(Charsets.UTF_8))

internal fun decodeUrlToken(token: String): String? = runCatching {
    val padding = (4 - token.length % 4) % 4
    String(
        java.util.Base64.getUrlDecoder().decode(token + "=".repeat(padding)),
        Charsets.UTF_8,
    )
}.getOrNull()

/**
 * Rewrites HLS manifest URLs to route through the local proxy. Handles
 * absolute, host-relative and relative URIs, plus URI= attributes in
 * #EXT-X-KEY / #EXT-X-MAP / #EXT-X-MEDIA tags.
 */
internal fun rewriteHlsManifest(manifest: String, manifestUrl: String, proxyBase: String): String {
    val baseUrl = manifestUrl.substringBeforeLast('/')
    val lines = manifest.lines().map { line ->
        val trimmed = line.trim()
        when {
            // The Cast receiver requires BANDWIDTH on variant streams; many
            // IPTV playlists omit it. A flat value makes every variant look
            // identical so the receiver picks the first — estimate from
            // RESOLUTION instead so quality tiers stay distinguishable.
            trimmed.startsWith("#EXT-X-STREAM-INF:") && !trimmed.contains("BANDWIDTH=") ->
                "$trimmed,BANDWIDTH=${CastMediaDecisions.estimateBandwidth(trimmed)}"

            trimmed.isEmpty() || trimmed.startsWith("#") ->
                if (trimmed.contains("URI=\"")) rewriteUriAttribute(trimmed, baseUrl, proxyBase) else line

            trimmed.startsWith("http://") || trimmed.startsWith("https://") ->
                "$proxyBase/proxy/${encodeUrlToken(trimmed)}"

            trimmed.startsWith("/") -> {
                val absoluteUrl = baseUrl.substringBefore("://") + "://" +
                    baseUrl.substringAfter("://").substringBefore('/') + trimmed
                "$proxyBase/proxy/${encodeUrlToken(absoluteUrl)}"
            }

            else -> {
                val absoluteUrl = "$baseUrl/$trimmed"
                "$proxyBase/proxy/${encodeUrlToken(absoluteUrl)}"
            }
        }
    }
    return lines.joinToString("\n")
}

private fun rewriteUriAttribute(line: String, baseUrl: String, proxyBase: String): String {
    val regex = Regex("URI=\"([^\"]+)\"")
    return regex.replace(line) { match ->
        val uri = match.groupValues[1]
        val absoluteUri = when {
            uri.startsWith("http://") || uri.startsWith("https://") -> uri
            uri.startsWith("/") -> baseUrl.substringBefore("://") + "://" +
                baseUrl.substringAfter("://").substringBefore('/') + uri
            else -> "$baseUrl/$uri"
        }
        "URI=\"$proxyBase/proxy/${encodeUrlToken(absoluteUri)}\""
    }
}

internal const val PD_PREFIX = "/pd/"
internal const val PA_PREFIX = "/pa/"

/**
 * Rewrites an MPD so the receiver resolves segment URLs through the proxy.
 *
 * An MPD-level `<BaseURL>` pointing at `/pd/<dirToken>/` is injected right
 * after the `<MPD …>` opening tag: relative references (`media="seg.m4s"`,
 * `$Number$`/`$Representation$` templates included — the receiver expands
 * them after base resolution) resolve to the proxy and are joined back onto
 * the upstream directory by the /pd/ route.
 *
 * URL-bearing attributes are also rewritten where the BaseURL can't reach:
 * path-absolute refs (`media="/v/s.m4s"`) become `/pa/<originToken>/v/s.m4s`
 * so they still hit the proxy; absolute URLs under the same directory are
 * shortened to relative (this is what keeps templated absolute attrs
 * working through the proxy); same-origin absolutes go through /pa/.
 * Foreign-origin URLs stay as-is — the receiver fetches them directly.
 */
internal fun rewriteMpdManifest(
    manifest: String,
    manifestUrl: String,
    proxyBase: String,
): String {
    val dirBase = manifestUrl.substringBeforeLast('/')
    val origin = manifestUrl.substringBefore("://") + "://" +
        manifestUrl.substringAfter("://").substringBefore('/')
    val dirToken = encodeUrlToken(dirBase)
    val originToken = encodeUrlToken(origin)
    // Path-absolute refs resolve against the document-base host root, so the
    // emitted value must carry the secret prefix itself to reach /pa/.
    val absPrefix = "/" + proxyBase.substringAfter("://").substringAfter('/') + PA_PREFIX + originToken

    fun proxyAttr(value: String): String = when {
        value.startsWith("$dirBase/") -> value.substring(dirBase.length + 1)
        value.startsWith("http://") || value.startsWith("https://") ->
            if (value.startsWith("$origin/")) {
                "$absPrefix${value.substring(origin.length)}"
            } else {
                value
            }
        value.startsWith("/") -> "$absPrefix$value"
        else -> value
    }

    val rewritten = MPD_URL_ATTR.replace(manifest) { match ->
        "${match.groupValues[1]}=${match.groupValues[2]}${proxyAttr(match.groupValues[3])}${match.groupValues[2]}"
    }
    return MPD_OPEN_TAG.replace(rewritten) {
        "${it.value}<BaseURL>$proxyBase$PD_PREFIX$dirToken/</BaseURL>"
    }
}

private val MPD_OPEN_TAG = Regex("""<MPD(\s[^>]*)?>""")
private val MPD_URL_ATTR =
    Regex("""\b(media|initialization|index|sourceURL)\s*=\s*(["'])([^"']*?)\2""")
