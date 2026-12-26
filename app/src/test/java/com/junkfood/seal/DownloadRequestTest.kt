package com.junkfood.seal

import com.junkfood.seal.download.format.selectedSorter
import com.junkfood.seal.download.media.VideoInfo
import com.junkfood.seal.download.request.DownloadFiles
import com.junkfood.seal.download.request.buildMediaRequest
import com.junkfood.seal.download.request.addOptionsForAudioDownloads
import com.junkfood.seal.download.request.commandRequest
import com.junkfood.seal.download.request.playlistRequest
import com.junkfood.seal.download.request.videoInfoRequest
import com.junkfood.seal.util.CONVERT_MP3
import com.junkfood.seal.util.DownloadPreferences
import com.junkfood.seal.util.HIGH
import com.junkfood.seal.util.OPUS
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal object TestDownloadFiles : DownloadFiles {
    override val cache = File("cache")
    override val archive = File("archive.txt")
    override val cookies = File("cookies.txt")
    override val temp = File("tmp")
    override val privateTemp = File("private-tmp")
    override fun config(id: String) = cache.resolve(id)
    override fun sdcardTemp(id: String) = temp.resolve(id)
    override fun directory(audio: Boolean, privateDirectory: Boolean) =
        if (privateDirectory) "private" else if (audio) "audio" else "video"
}

class DownloadRequestTest {
    private val files = TestDownloadFiles
    private val url = "https://example.org/watch"
    private val preferences =
        DownloadPreferences.EMPTY.copy(
            videoResolution = 3,
            useCustomAudioPreset = true,
            audioFormat = OPUS,
            audioQuality = HIGH,
            formatSorting = true,
            sortingFields = "size",
        )

    @Test
    fun customSortingOverridesPresetsUntilCleared() {
        assertEquals("size", preferences.selectedSorter())
        assertEquals("size", preferences.selectedSorter(audioOnly = true))
        val presets = preferences.copy(sortingFields = "")
        assertEquals("acodec:opus,abr~192", presets.selectedSorter(audioOnly = true))
        assertEquals("res:1080,acodec:opus,abr~192", presets.selectedSorter())
    }

    @Test
    fun explicitFormatTakesPriorityOverConversionAndSorting() {
        val convert = preferences.copy(convertAudio = true, audioConvertFormat = CONVERT_MP3)
        fun command(prefs: DownloadPreferences) =
            YoutubeDLRequest(url).addOptionsForAudioDownloads("sample", prefs, "", files).buildCommand()

        val explicit = command(convert.copy(formatIdString = "140", mergeAudioStream = true))
        assertTrue(explicit.containsAll(listOf("-f", "140", "--audio-multistreams")))
        assertFalse("--audio-format" in explicit || "-S" in explicit)
        val converted = command(convert)
        assertTrue(converted.containsAll(listOf("--audio-format", "mp3")))
        assertFalse("-S" in converted)
        assertTrue(command(preferences).containsAll(listOf("-S", "size")))
    }

    @Test
    fun playlistAndItemUseDistinctJsonModes() {
        val playlist = playlistRequest(url, preferences, files).buildCommand()
        assertTrue(playlist.containsAll(listOf("--flat-playlist", "--dump-single-json")))
        val item = videoInfoRequest(url, preferences, 2, files).buildCommand()
        assertTrue(item.containsAll(listOf("--playlist-items", "2", "--dump-json", "--no-playlist")))
        assertFalse("--dump-single-json" in item)
        val single = videoInfoRequest(url, preferences, null, files).buildCommand()
        assertTrue("--dump-single-json" in single)
        assertFalse("--playlist-items" in single)
    }

    @Test
    fun customCommandKeepsMultipleUrlsWithoutPresetSorting() {
        val request = commandRequest("$url  \n$url/2", preferences, "sample.txt", files)
        val args = request.buildCommand()
        assertTrue(args.containsAll(listOf("--config-locations", "sample.txt", url, "$url/2")))
        assertFalse("-S" in args)
    }

    @Test
    fun requestUsesInjectedDirectoriesAndCookieFile() {
        val info = VideoInfo(originalUrl = url)
        fun request(prefs: DownloadPreferences) =
            buildMediaRequest(info, "", 0, prefs, files) { error("Unexpected message $it") }

        val prefs = preferences.copy(cookies = true, subdirectoryExtractor = false)
        val video = request(prefs)
        assertEquals("video", video.directory)
        assertTrue(files.cookies.absolutePath in video.request.buildCommand())
        assertEquals("audio", request(prefs.copy(extractAudio = true)).directory)
        assertEquals("private", request(prefs.copy(privateDirectory = true)).directory)
    }
}
