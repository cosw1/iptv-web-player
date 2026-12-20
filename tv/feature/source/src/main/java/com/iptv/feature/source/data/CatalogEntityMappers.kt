package com.iptv.feature.source.data

import com.iptv.core.common.text.LanguageTag
import com.iptv.core.common.text.TextNormalizer
import com.iptv.core.storage.entity.CategoryEntity
import com.iptv.core.storage.entity.CategoryStagingEntity
import com.iptv.core.storage.entity.ChannelEntity
import com.iptv.core.storage.entity.ChannelStagingEntity
import com.iptv.feature.source.data.m3u.ParsedChannel

/**
 * Conversión entre modelos de catálogo y entidades Room, compartida por los
 * flujos de importación M3U y Xtream. `categoryKey` es el formato con el que
 * los `externalId`/`groupTitle` de canales y categorías se enlazan en el
 * merge de staging.
 */
internal fun categoryKey(kind: String, categoryId: String) = "$kind:$categoryId"

internal fun ChannelEntity.withLanguage(langByGroup: Map<String, String>) = copy(
    language = groupTitle?.let { langByGroup[it] }?.takeIf { it.isNotBlank() }
        ?: LanguageTag.detect(name),
)

internal fun addCategory(
    categories: MutableMap<String, CategoryEntity>,
    sourceId: Long,
    groupTitle: String?,
    kind: String,
) {
    val name = groupTitle?.takeIf { it.isNotBlank() } ?: return
    val key = categoryKey(kind, name)
    categories.getOrPut(key) {
        CategoryEntity(
            sourceId = sourceId,
            externalId = key,
            kind = kind,
            name = name,
            sortOrder = categories.size,
            language = LanguageTag.detect(name),
        )
    }
}

/** `tvg-country` llega como "ES", "ES;FR" o "ES, EN": primer código válido. */
internal fun ParsedChannel.countryCode(): String? =
    tvgCountry?.substringBefore(';')?.substringBefore(',')?.trim()?.uppercase()
        ?.takeIf { it.length in 2..3 && it.all(Char::isLetter) }

internal fun ParsedChannel.toStagingEntity(sourceId: Long, kind: String) = ChannelStagingEntity(
    sourceId = sourceId,
    externalId = url,
    name = name,
    nameNorm = TextNormalizer.searchKey(name),
    streamUrl = url,
    logoUrl = tvgLogo,
    tvgId = tvgId,
    groupTitle = groupTitle?.let { categoryKey(kind, it) },
    kind = kind,
    containerExt = containerExt,
    sortOrder = sortOrder,
    userAgent = userAgent?.takeIf { it.isNotBlank() },
    referrer = referrer?.takeIf { it.isNotBlank() },
)

internal fun ChannelEntity.toStaging() = ChannelStagingEntity(
    sourceId = sourceId,
    externalId = externalId,
    name = name,
    nameNorm = nameNorm,
    streamUrl = streamUrl,
    logoUrl = logoUrl,
    tvgId = tvgId,
    groupTitle = groupTitle,
    kind = kind,
    containerExt = containerExt,
    sortOrder = sortOrder,
    language = language,
    userAgent = userAgent,
    referrer = referrer,
)

internal fun CategoryEntity.toStaging() = CategoryStagingEntity(
    sourceId = sourceId,
    externalId = externalId,
    kind = kind,
    name = name,
    sortOrder = sortOrder,
    language = language,
)
