package com.iptv.feature.catalog.data

import android.util.Log
import com.iptv.core.common.dispatchers.AppDispatchers
import com.iptv.core.common.xtream.XtreamApi
import com.iptv.core.storage.dao.SourceDao
import com.iptv.core.storage.entity.ChannelEntity
import com.iptv.core.storage.entity.SourceTypes
import com.iptv.core.storage.security.CredentialCrypto
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Metadatos de película vía `get_vod_info`. Devuelve `null` ante cualquier
 * fallo o fuente sin API (M3U): la pantalla de detalle siempre muestra la
 * información básica del catálogo.
 */
@Singleton
class VodInfoRepository @Inject constructor(
    private val sourceDao: SourceDao,
    private val credentialCrypto: CredentialCrypto,
    private val xtreamApi: XtreamApi,
    json: Json,
    private val dispatchers: AppDispatchers,
) {
    private val parser = VodInfoParser(json)

    suspend fun load(channel: ChannelEntity): VodInfo? = withContext(dispatchers.io) {
        val source = sourceDao.findById(channel.sourceId) ?: return@withContext null
        if (source.type != SourceTypes.XTREAM) return@withContext null
        val vodId = channel.externalId.removePrefix("vod:")
            .takeIf { it.isNotBlank() && it != channel.externalId }
            ?: return@withContext null
        val username = source.username?.takeIf { it.isNotBlank() } ?: return@withContext null
        val password = source.passwordEnc?.let(credentialCrypto::decrypt)
            ?: return@withContext null
        val baseUrl = source.url?.takeIf { "://" in it } ?: return@withContext null

        runCatching {
            val payload = xtreamApi.callPanel(
                baseUrl = baseUrl,
                username = username,
                password = password,
                action = "get_vod_info",
                params = mapOf("vod_id" to vodId),
                userAgent = source.userAgent,
            )
            parser.parse(payload, channel.name, channel.logoUrl)
        }.onFailure { Log.w(TAG, "get_vod_info falló para ${channel.id}", it) }
            .getOrNull()
    }

    private companion object {
        const val TAG = "VodInfoRepository"
    }
}
