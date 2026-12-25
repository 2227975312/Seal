package com.junkfood.seal

import com.junkfood.seal.download.format.planContainer
import com.junkfood.seal.download.media.Format
import com.junkfood.seal.download.request.addOptionsForAudioDownloads
import com.junkfood.seal.util.DownloadPreferences
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.junit.Assert.*
import org.junit.Test

class ContainerPlanTest {
    private fun audio(codec: String, ext: String = "m4a") =
        Format(ext = ext, acodec = codec, vcodec = "none")

    @Test
    fun missingCodecMetadataDoesNotTurnVideoIntoAudio() {
        val stream = Format(ext = "mp4")
        assertFalse(stream.isAudioOnly())
        val plan = planContainer(listOf(stream), stream.isAudioOnly(), false, false, false)
        assertEquals("mkv", plan.recommended)
        assertTrue(audio("aac").isAudioOnly())
    }

    @Test fun audioStreamCopy() {
        for ((codec, target) in mapOf(
            "fLaC" to "flac", "mp4a.40.2" to "m4a", "alac" to "m4a",
            "opus" to "opus", "vorbis" to "ogg", "mp3" to "mp3",
            "pcm_s24le" to "wav", "dts" to "mka"
        )) {
            val plan = planContainer(listOf(audio(codec)), true, false, false, false)
            assertEquals(codec, target, plan.recommended)
            if (target != "m4a") assertFalse("m4a" in plan.choices)
        }
        val tracks = listOf(audio("aac"), audio("flac"))
        assertEquals(listOf("mka"), planContainer(tracks, true, true, false, false).choices)
    }

    @Test fun videoUsesBothCodecsAndAttachmentRequirements() {
        fun output(v: String, a: String, cover: Boolean = false, subs: Boolean = false) =
            planContainer(listOf(Format(vcodec = v, acodec = "none"), audio(a)),
                false, cover, subs, false).recommended
        assertEquals("mp4", output("avc1.640028", "mp4a.40.2"))
        assertEquals("mp4", output("hvc1", "aac"))
        assertEquals("mkv", output("av01.0.08M.08", "flac"))
        assertEquals("webm", output("vp09", "opus"))
        assertEquals("mkv", output("vp9", "opus", cover = true))
        assertEquals("mkv", output("h264", "aac", subs = true))
        val original = Format(ext = "mkv", acodec = "aac", vcodec = "h264")
        assertEquals("mkv", planContainer(listOf(original), false, false, false, false).recommended)
    }

    @Test fun remuxPrecedesIndependentMetadataAndArtworkProcessing() {
        for (cover in listOf(true, false)) {
            val options = DownloadPreferences.EMPTY.copy(
                outputContainer = "flac", formatIdString = "30251", embedMetadata = !cover,
                embedThumbnail = cover, cropArtwork = false,
            )
            val request = YoutubeDLRequest("https://example.org")
                .addOptionsForAudioDownloads("id", options, "", TestDownloadFiles)
            assertEquals("flac", request.getOption("--remux-video"))
            assertFalse(request.hasOption("-x"))
            assertEquals(cover, request.hasOption("--embed-thumbnail"))
            assertEquals(!cover, request.hasOption("--embed-metadata"))
        }
    }
}
