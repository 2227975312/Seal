package com.junkfood.seal

import com.junkfood.seal.download.media.VideoInfo
import com.junkfood.seal.download.request.DownloadFiles
import com.junkfood.seal.download.request.executeMediaRequest
import com.junkfood.seal.util.DownloadPreferences
import com.yausername.youtubedl_android.YoutubeDLException
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ThumbnailConflictTest {
    @get:Rule val root = TemporaryFolder()

    private val files = object : DownloadFiles by TestDownloadFiles {
        override val temp get() = root.root.resolve("public")
        override val privateTemp get() = root.root.resolve("private")
    }
    private val info = VideoInfo(originalUrl = "https://example.org/sample")
    private val prefs = DownloadPreferences.EMPTY.copy(
        extractAudio = true,
        embedThumbnail = true,
        embedMetadata = true,
        outputContainer = "flac",
        formatIdString = "30251",
    )

    private fun runRequest(
        options: DownloadPreferences = prefs,
        attempt: (File, List<String>) -> Unit,
    ) = runBlocking {
        executeMediaRequest(info, options, files, { error("Unexpected message $it") }) { request ->
            val args = request.buildCommand()
            val temp = args.single { it.startsWith("temp:") }.removePrefix("temp:")
            attempt(File(temp), args)
        }
    }

    @Test
    fun switchesOnlyTemporaryPathAndResumesPrivatePartial() {
        val attempts = mutableListOf<File>()
        val commands = mutableListOf<List<String>>()
        val filename = "示例 [sample].jpg"
        val directory = runRequest { temp, args ->
            attempts.add(temp)
            commands.add(args.filterNot { it.startsWith("temp:") })
            temp.mkdirs()
            if (attempts.size == 1) {
                val old = temp.resolve(filename)
                old.writeText("keep")
                throw YoutubeDLException("ERROR: [Errno 17] File exists: '$old'")
            }
            temp.resolve("sample.part").writeText("partial")
        }
        assertEquals("audio", directory)
        assertEquals(2, attempts.size)
        assertEquals(files.temp, attempts.first().parentFile)
        assertEquals(files.privateTemp, attempts.last().parentFile)
        assertEquals("keep", attempts.first().resolve(filename).readText())
        assertEquals(commands.first(), commands.last())
        runRequest { temp, _ -> assertEquals(attempts.last(), temp) }
    }

    @Test
    fun unrelatedErrorsAndSecondConflictAreNotRetried() {
        fun checkFailure(expected: Int, report: (File) -> String) {
            var attempts = 0
            val result = runCatching {
                runRequest { temp, _ ->
                    attempts++
                    throw YoutubeDLException(report(temp))
                }
            }
            assertTrue(result.exceptionOrNull() is YoutubeDLException)
            assertEquals(expected, attempts)
        }
        checkFailure(1) { "ERROR: [Errno 17] File exists: '$it/sample.flac'" }
        checkFailure(1) { "ERROR: [Errno 17] File exists: '$it-other/sample.jpg'" }
        checkFailure(1) { "ERROR: [Errno 13] Permission denied: '$it/sample.jpg'" }
        checkFailure(2) { "FileExistsError: [Errno 17] File exists: '$it/sample.jpg'" }
    }
}
