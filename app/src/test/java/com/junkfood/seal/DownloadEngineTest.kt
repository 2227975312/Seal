package com.junkfood.seal

import com.junkfood.seal.download.Task
import com.junkfood.seal.download.decodePlaylistOrVideo
import com.junkfood.seal.download.format.toFormatSorter
import com.junkfood.seal.download.media.PlaylistResult
import com.junkfood.seal.download.media.VideoInfo
import com.junkfood.seal.util.DownloadPreferences
import com.junkfood.seal.util.FORMAT_COMPATIBILITY
import com.junkfood.seal.util.FORMAT_QUALITY
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class DownloadEngineTest {
    @Test fun playlistAndSingleVideoUseDifferentModels() {
        val playlist = decodePlaylistOrVideo(
            """{"_type":"playlist","entries":[{"id":"first"},{"id":"second"}],"extra":1}"""
        ) as PlaylistResult
        assertEquals(listOf("first", "second"), playlist.entries?.map { it.id })
        val video = decodePlaylistOrVideo(
            """{"id":"sample","title":"Sample","formats":[],"extra":1}"""
        ) as VideoInfo
        assertEquals("sample", video.id)
    }

    @Test fun preserveSorterPriority() {
        val prefs = DownloadPreferences.EMPTY.copy(videoResolution = 3, videoFormat = FORMAT_QUALITY)
        assertEquals("res:1080,vcodec:vp9.2", prefs.toFormatSorter())
        assertEquals("res:1080,vcodec:av01", prefs.copy(supportAv1HardwareDecoding = true).toFormatSorter())
        assertEquals("proto,vcodec:h264,ext,res:1080", prefs.copy(videoFormat = FORMAT_COMPATIBILITY).toFormatSorter())
    }

    @Test
    fun taskIdsMatchAlpha8() {
        val original = DownloadPreferences.EMPTY
        fun id(options: DownloadPreferences) = Task("sample", preferences = options).id
        assertEquals("sample__778147723", id(original))
        assertEquals("sample__-1726028539", id(original.copy(extractAudio = true)))
        assertEquals("sample__479007234", id(original.copy(outputContainer = "mkv")))
    }

    @Test fun preserveQueueSerialization() {
        val json = Json { allowStructuredMapKeys = true }
        val task = Task("https://example.org/watch", preferences = DownloadPreferences.EMPTY)
        val state = Task.State(Task.DownloadState.Idle, null, Task.ViewState(url = task.url))
        val queue = mapOf(task to state)
        val restored = json.decodeFromString<Map<Task, Task.State>>(json.encodeToString(queue))
        assertEquals(queue, restored)
        assertEquals("com.junkfood.seal.util.DownloadUtil.DownloadPreferences",
            DownloadPreferences.serializer().descriptor.serialName)
    }
}
