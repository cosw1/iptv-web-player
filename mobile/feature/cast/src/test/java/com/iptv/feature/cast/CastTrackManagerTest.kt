package com.iptv.feature.cast

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import com.google.android.gms.cast.MediaTrack
import com.iptv.feature.cast.CastTrackManager.CastTrackInfo
import com.iptv.feature.cast.CastTrackManager.Desired
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CastTrackManagerTest {

    private fun track(
        id: Long,
        type: Int = MediaTrack.TYPE_TEXT,
        language: String? = null,
        name: String? = null,
        subtype: Int = MediaTrack.SUBTYPE_SUBTITLES,
        contentType: String? = "text/vtt",
    ) = CastTrackInfo(id, type, subtype, language, name, contentType)

    // -- normalizeLanguage ----------------------------------------------------

    @Test
    fun `languages normalize to iso3 so local and receiver tags match`() {
        assertEquals("spa", CastTrackManager.normalizeLanguage("es"))
        assertEquals("spa", CastTrackManager.normalizeLanguage("spa"))
        assertEquals("spa", CastTrackManager.normalizeLanguage("es-ES"))
        assertEquals("eng", CastTrackManager.normalizeLanguage("en"))
        assertEquals("eng", CastTrackManager.normalizeLanguage("eng"))
        assertNull(CastTrackManager.normalizeLanguage("und"))
        assertNull(CastTrackManager.normalizeLanguage(null))
        assertNull(CastTrackManager.normalizeLanguage(""))
    }

    // -- chooseTrack -----------------------------------------------------------

    @Test
    fun `explicit cast track id wins when still present`() {
        val tracks = listOf(
            track(1, language = "en"),
            track(2, language = "es"),
        )
        val desired = Desired.Track(language = "en", name = null, mimeType = null, castTrackId = 2L)
        assertEquals(2L, CastTrackManager.chooseTrack(tracks, desired)?.id)
    }

    @Test
    fun `language fallback applies when stored id vanished after zap`() {
        // After a channel change the same logical track has another id.
        val tracks = listOf(
            track(10, language = "eng"),
            track(11, language = "spa"),
        )
        val desired = Desired.Track(language = "es", name = null, mimeType = null, castTrackId = 2L)
        assertEquals(11L, CastTrackManager.chooseTrack(tracks, desired)?.id)
    }

    @Test
    fun `name breaks ties between same-language tracks`() {
        val tracks = listOf(
            track(1, language = "spa", name = "Forced"),
            track(2, language = "spa", name = "Full"),
        )
        val desired = Desired.Track(language = "spa", name = "full", mimeType = null, castTrackId = null)
        assertEquals(2L, CastTrackManager.chooseTrack(tracks, desired)?.id)
    }

    @Test
    fun `no match returns null so caller keeps current selection`() {
        val tracks = listOf(track(1, language = "eng"))
        val desired = Desired.Track(language = "fre", name = null, mimeType = null, castTrackId = null)
        assertNull(CastTrackManager.chooseTrack(tracks, desired))
    }

    // -- targetIds --------------------------------------------------------------

    @Test
    fun `disabled type removes its tracks from the active set`() {
        val tracks = listOf(
            track(1, type = MediaTrack.TYPE_AUDIO, language = "eng"),
            track(2, type = MediaTrack.TYPE_TEXT, language = "eng"),
        )
        val target = CastTrackManager.targetIds(
            textDesired = Desired.Disabled,
            audioDesired = Desired.Unspecified,
            tracks = tracks,
            current = setOf(1L, 2L),
        )
        assertEquals(setOf(1L), target)
    }

    @Test
    fun `explicit text track replaces currently active text only`() {
        val tracks = listOf(
            track(1, type = MediaTrack.TYPE_AUDIO, language = "eng"),
            track(2, type = MediaTrack.TYPE_TEXT, language = "eng"),
            track(3, type = MediaTrack.TYPE_TEXT, language = "spa"),
        )
        val target = CastTrackManager.targetIds(
            textDesired = Desired.Track("es", null, null, null),
            audioDesired = Desired.Unspecified,
            tracks = tracks,
            current = setOf(1L, 2L),
        )
        // English sub swapped for Spanish, audio untouched.
        assertEquals(setOf(1L, 3L), target)
    }

    @Test
    fun `unwanted language falls back to the currently active one`() {
        val tracks = listOf(
            track(1, type = MediaTrack.TYPE_TEXT, language = "eng"),
            track(2, type = MediaTrack.TYPE_TEXT, language = "ita"),
        )
        val target = CastTrackManager.targetIds(
            textDesired = Desired.Track("fre", null, null, null),
            audioDesired = Desired.Unspecified,
            tracks = tracks,
            current = setOf(2L),
        )
        assertEquals(setOf(2L), target)
    }

    @Test
    fun `stale active ids no longer in the track list are dropped`() {
        val tracks = listOf(track(1, type = MediaTrack.TYPE_TEXT, language = "eng"))
        val target = CastTrackManager.targetIds(
            textDesired = Desired.Unspecified,
            audioDesired = Desired.Unspecified,
            tracks = tracks,
            current = setOf(1L, 99L),
        )
        assertEquals(setOf(1L), target)
    }

    // -- desiredFromParameters ---------------------------------------------------

    private fun textGroup(id: String, language: String): TrackGroup = TrackGroup(
        id,
        Format.Builder()
            .setId("f$id")
            .setSampleMimeType(MimeTypes.TEXT_VTT)
            .setLanguage(language)
            .build(),
    )

    @Test
    fun `disabled flag maps to Disabled desired`() {
        val params = TrackSelectionParameters.Builder()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
        val desired = CastTrackManager.desiredFromParameters(params, C.TRACK_TYPE_TEXT) { null }
        assertEquals(Desired.Disabled, desired)
    }

    @Test
    fun `override resolves group index to cast track id with language fallback`() {
        val params = TrackSelectionParameters.Builder()
            .setOverrideForType(TrackSelectionOverride(textGroup("1", "es"), 0))
            .build()
        val desired = CastTrackManager.desiredFromParameters(params, C.TRACK_TYPE_TEXT) { idx ->
            if (idx == 1) 42L else null
        }
        assertEquals(
            Desired.Track(language = "es", name = null, mimeType = MimeTypes.TEXT_VTT, castTrackId = 42L),
            desired,
        )
    }

    @Test
    fun `stale override group still yields language fallback`() {
        val params = TrackSelectionParameters.Builder()
            .setOverrideForType(TrackSelectionOverride(textGroup("7", "pt"), 0))
            .build()
        val desired = CastTrackManager.desiredFromParameters(params, C.TRACK_TYPE_TEXT) { null }
        assertEquals(
            Desired.Track(language = "pt", name = null, mimeType = MimeTypes.TEXT_VTT, castTrackId = null),
            desired,
        )
    }

    @Test
    fun `unmentioned type returns null so prior desire is kept`() {
        val params = TrackSelectionParameters.Builder()
            .setOverrideForType(TrackSelectionOverride(textGroup("0", "es"), 0))
            .build()
        assertNull(CastTrackManager.desiredFromParameters(params, C.TRACK_TYPE_AUDIO) { null })
    }

    @Test
    fun `preferred language is used when no override exists`() {
        val params = TrackSelectionParameters.Builder()
            .setPreferredTextLanguage("fr")
            .build()
        assertEquals(
            Desired.Track("fr", null, null, null),
            CastTrackManager.desiredFromParameters(params, C.TRACK_TYPE_TEXT) { null },
        )
    }
}
