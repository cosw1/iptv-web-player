package com.iptv.feature.source.data

import com.iptv.core.common.text.LanguageTag
import com.iptv.core.common.text.TextNormalizer
import com.iptv.core.storage.entity.CategoryEntity
import com.iptv.core.storage.entity.ChannelEntity
import com.iptv.core.storage.entity.Kinds
import com.iptv.feature.source.data.xtream.XtCategory
import com.iptv.feature.source.data.xtream.XtSeries
import com.iptv.feature.source.data.xtream.XtStream
import com.iptv.feature.source.data.xtream.XtreamStreamUrlBuilder

/** Servidor Xtream normalizado a partir de la entrada del usuario. */
internal data class ParsedServer(val scheme: String, val host: String, val port: Int) {
    val baseUrl: String = "$scheme://$host:$port"
}

internal fun List<XtCategory>.toEntities(
    sourceId: Long,
    kind: String,
): List<CategoryEntity> = distinctBy { it.category_id }.mapIndexed { index, category ->
    CategoryEntity(
        sourceId = sourceId,
        externalId = categoryKey(kind, category.category_id),
        kind = kind,
        name = category.category_name,
        sortOrder = index,
        language = LanguageTag.detect(category.category_name),
    )
}

internal fun XtStream.toLiveEntity(
    sourceId: Long,
    server: ParsedServer,
    username: String,
    password: String,
) = ChannelEntity(
    sourceId = sourceId,
    externalId = "live:$stream_id",
    name = name,
    nameNorm = TextNormalizer.searchKey(name),
    streamUrl = direct_source?.takeIf { it.isNotBlank() }
        ?: XtreamStreamUrlBuilder.live(server.baseUrl, username, password, stream_id, container_extension),
    logoUrl = stream_icon,
    tvgId = epg_channel_id,
    groupTitle = effectiveCategoryId.takeIf { it.isNotBlank() }
        ?.let { categoryKey(Kinds.LIVE, it) },
    kind = Kinds.LIVE,
    containerExt = container_extension,
    sortOrder = num,
)

internal fun XtStream.toVodEntity(
    sourceId: Long,
    server: ParsedServer,
    username: String,
    password: String,
) = ChannelEntity(
    sourceId = sourceId,
    externalId = "vod:$stream_id",
    name = name,
    nameNorm = TextNormalizer.searchKey(name),
    streamUrl = direct_source?.takeIf { it.isNotBlank() }
        ?: XtreamStreamUrlBuilder.movie(server.baseUrl, username, password, stream_id, container_extension),
    logoUrl = stream_icon,
    groupTitle = effectiveCategoryId.takeIf { it.isNotBlank() }
        ?.let { categoryKey(Kinds.VOD, it) },
    kind = Kinds.VOD,
    containerExt = container_extension,
    sortOrder = num,
)

internal fun XtSeries.toSeriesEntity(sourceId: Long) = ChannelEntity(
    sourceId = sourceId,
    externalId = "series:$series_id",
    name = name,
    nameNorm = TextNormalizer.searchKey(name),
    streamUrl = "",
    logoUrl = cover,
    groupTitle = effectiveCategoryId.takeIf { it.isNotBlank() }
        ?.let { categoryKey(Kinds.SERIES, it) },
    kind = Kinds.SERIES,
    sortOrder = num,
)
