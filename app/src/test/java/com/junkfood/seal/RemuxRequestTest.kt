package com.junkfood.seal

import com.junkfood.seal.download.request.addOptionsForAudioDownloads
import com.junkfood.seal.util.DownloadPreferences
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.junit.Assert.*
import org.junit.Test

class RemuxRequestTest {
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
