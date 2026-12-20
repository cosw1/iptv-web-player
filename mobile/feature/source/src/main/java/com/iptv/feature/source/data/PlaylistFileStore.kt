package com.iptv.feature.source.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Copia playlists M3U importadas por fichero al almacenamiento interno:
 * deduplica por SHA-256 del contenido, detecta el charset del fichero y
 * limita el borrado al directorio propio de playlists.
 */
@Singleton
class PlaylistFileStore @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
) {

    fun copyToInternalStorage(uri: Uri): StoredPlaylist {
        val directory = playlistDirectory()
        val temporary = File(directory, "${UUID.randomUUID()}.tmp")
        val digest = MessageDigest.getInstance("SHA-256")
        val input = appContext.contentResolver.openInputStream(uri)
            ?: throw IOException("No se pudo abrir el archivo")

        DigestInputStream(input, digest).use { source ->
            temporary.outputStream().use { output -> source.copyTo(output) }
        }

        val target = File(directory, "${digest.digest().toHex()}.m3u")
        if (target.exists()) {
            temporary.delete()
            return StoredPlaylist(target, created = false)
        }
        if (!temporary.renameTo(target)) {
            temporary.delete()
            throw IOException("No se pudo guardar el archivo")
        }
        return StoredPlaylist(target, created = true)
    }

    fun detectCharset(file: File): Charset {
        val sample = ByteArray(CHARSET_SAMPLE_SIZE)
        val count = file.inputStream().use { it.read(sample) }.coerceAtLeast(0)
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val result = decoder.decode(ByteBuffer.wrap(sample, 0, count), CharBuffer.allocate(count * 2 + 1), false)
        return if (result.isError) StandardCharsets.ISO_8859_1 else StandardCharsets.UTF_8
    }

    fun delete(file: File) {
        if (file.canonicalFile.parentFile == playlistDirectory().canonicalFile) file.delete()
    }

    fun displayName(uri: Uri): String? =
        appContext.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
                .substringBeforeLast('.')
                .takeIf { it.isNotBlank() }
        }

    private fun playlistDirectory(): File =
        File(appContext.filesDir, PLAYLIST_DIRECTORY).apply { mkdirs() }

    private fun ByteArray.toHex(): String =
        joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }

    data class StoredPlaylist(val file: File, val created: Boolean)

    private companion object {
        const val CHARSET_SAMPLE_SIZE = 64 * 1024
        const val PLAYLIST_DIRECTORY = "playlists"
    }
}
