package com.junkfood.seal

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil3.SingletonImageLoader
import coil3.decode.DataSource
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.junkfood.seal.download.CommandSpec
import com.junkfood.seal.download.DownloadEngine
import com.junkfood.seal.download.DownloaderV2
import com.junkfood.seal.download.Task
import com.junkfood.seal.download.media.VideoInfo
import com.junkfood.seal.download.request.DownloadFiles
import com.junkfood.seal.download.request.addOptionsForAudioDownloads
import com.junkfood.seal.download.request.addOptionsForVideoDownloads
import com.junkfood.seal.download.request.executeMediaRequest
import com.junkfood.seal.util.DownloadPreferences
import com.junkfood.seal.util.NotificationUtil
import com.junkfood.seal.util.PreferenceUtil.getInt
import com.junkfood.seal.util.PreferenceUtil.updateInt
import com.junkfood.seal.util.QUEUE_LIMIT
import com.junkfood.seal.util.createFromPreferences
import com.tencent.mmkv.MMKV
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.nio.file.Files
import kotlin.concurrent.thread
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

@RunWith(AndroidJUnit4::class)
class ExampleInstrumentedTest : KoinComponent {
    private val appContext = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun debugPackageAndSdk() {
        assertEquals("com.junkfood.seal.debug", appContext.packageName)
        assertEquals(37, appContext.applicationInfo.minSdkVersion)
        assertEquals(37, appContext.applicationInfo.targetSdkVersion)
    }

    @Test
    fun extractedDownloadExecutables() {
        val dir = appContext.applicationInfo.nativeLibraryDir
        for (name in listOf("python", "aria2c", "ffmpeg", "ffprobe")) {
            val binary = File(dir, "lib$name.so")
            assertTrue(binary.path, binary.canExecute())
        }
    }

    private fun awaitTools() = runBlocking { App.awaitInitialization() }

    @Test
    fun retryFailedCustomCommand() = runBlocking {
        awaitTools()
        val queue = get<DownloaderV2>()
        val task = Task(
            url = "http://127.0.0.1:1/",
            type = Task.TypeInfo.CustomCommand(CommandSpec(-1, "retry-test", "--invalid-seal-option")),
            preferences = DownloadPreferences.createFromPreferences().copy(cookies = false),
        )
        suspend fun awaitFailure(): Task.DownloadState.Error = withTimeout(30000) {
            val failed = queue.taskStates.first { it[task]?.downloadState is Task.DownloadState.Error }
            failed.getValue(task).downloadState as Task.DownloadState.Error
        }
        try {
            queue.enqueue(task)
            val first = awaitFailure()
            assertTrue(first.throwable.toString(), first.throwable.toString().contains("invalid-seal-option"))
            queue.restart(task)
            val second = awaitFailure()
            assertNotSame(first.throwable, second.throwable)
            assertTrue(second.throwable.toString(), second.throwable.toString().contains("invalid-seal-option"))
        } finally {
            queue.remove(task)
            NotificationUtil.cancelNotification(task.id.hashCode())
        }
        assertFalse(queue.taskStates.value.containsKey(task))
    }

    @Test
    fun changeLimitAndCancelBackoff() = runBlocking {
        awaitTools()
        val queue = get<DownloaderV2>()
        val previous = QUEUE_LIMIT.getInt()
        val preferences = DownloadPreferences.createFromPreferences().copy(cookies = false)
        val waiting = Task("http://127.0.0.1:1/waiting", preferences = preferences)
        val pending = Task(
            "http://127.0.0.1:1/pending",
            Task.TypeInfo.CustomCommand(CommandSpec(-2, "limit-test", "--invalid-seal-option")),
            preferences,
        )
        val job = Job()
        val states = queue.taskStates
        try {
            QUEUE_LIMIT.updateInt(1)
            queue.enqueue(waiting, Task.State(
                Task.DownloadState.FetchingInfo(job, waiting.id, waitingForRetry = true),
                null, Task.ViewState(url = waiting.url),
            ))
            queue.enqueue(pending)
            assertSame(Task.DownloadState.Idle, states.value.getValue(pending).downloadState)
            QUEUE_LIMIT.updateInt(2)
            queue.refreshLimit()
            assertNotSame(Task.DownloadState.Idle, states.value.getValue(pending).downloadState)
            QUEUE_LIMIT.updateInt(1)
            queue.refreshLimit()
            assertTrue(job.isActive)
            assertTrue(queue.cancel(waiting))
            assertTrue(job.isCancelled)
            assertTrue(states.value.getValue(waiting).downloadState is Task.DownloadState.Canceled)
            withTimeout(30000) {
                states.first { it[pending]?.downloadState is Task.DownloadState.Error }
            }
        } finally {
            QUEUE_LIMIT.updateInt(previous)
            queue.remove(waiting)
            queue.remove(pending)
            NotificationUtil.cancelNotification(pending.id.hashCode())
            job.cancel()
        }
        Unit
    }

    @Test
    fun nativeToolsRunOnDevice() {
        awaitTools()
        assertTrue(appContext.runTool("python", "--version").contains("Python"))
        assertTrue(appContext.runTool("aria2c", "--version").contains("aria2"))
        assertTrue(appContext.runTool("ffprobe", "-version").contains("ffprobe"))
        assertTrue(appContext.runTool("ffmpeg", "-version").contains("ffmpeg"))
    }

    @Test
    fun subtitleOptionsPreserveAudioAndVideoDifferences() {
        val preferences = DownloadPreferences.EMPTY.copy(
            downloadSubtitle = true, autoSubtitle = true, embedSubtitle = true,
            keepSubtitle = false, subtitleLanguage = "zh,en", formatIdString = "140",
        )
        val url = "https://example.org/test"
        val video = YoutubeDLRequest(url).addOptionsForVideoDownloads(preferences).buildCommand()
        val audio = YoutubeDLRequest(url).addOptionsForAudioDownloads("test", preferences, url, get<DownloadFiles>()).buildCommand()
        for (command in listOf(video, audio)) {
            assertTrue(command.containsAll(listOf("--write-auto-subs", "--sub-langs", "zh,en", "-f", "140")))
        }
        assertTrue("--embed-subs" in video)
        assertFalse("--write-subs" in video)
        assertTrue("--write-subs" in audio)
        assertFalse("--embed-subs" in audio)
    }

    @Test(timeout = 90000)
    fun downloadAndMuxLocalMedia() {
        awaitTools()
        val dir = Files.createTempDirectory(appContext.cacheDir.toPath(), "seal-test").toFile()
        try {
            val video = File(dir, "sample.mp4")
            val audio = File(dir, "tone.m4a")
            val downloaded = File(dir, "download.mp4")
            val result = File(dir, "merged.mp4")
            appContext.runTool("ffmpeg", "-f", "lavfi", "-i", "color=s=64x64:d=1", "-c:v", "mpeg4", video.path)
            appContext.runTool("ffmpeg", "-f", "lavfi", "-i", "sine=duration=1", "-c:a", "aac", audio.path)
            serveMedia(video.readBytes(), "video/mp4", "sample.mp4") { url ->
                val info = runBlocking {
                    get<DownloadEngine>().fetchVideoInfoFromUrl(
                        url, taskKey = "local-probe", preferences = DownloadPreferences.EMPTY
                    ).getOrThrow()
                }
                assertEquals(url, info.webpageUrl)
                val request = YoutubeDLRequest(url).apply {
                    addOption("--no-playlist")
                    addOption("--retries", 0)
                    addOption("--socket-timeout", 5)
                    addOption("-o", downloaded.path)
                }
                YoutubeDL.execute(request)
            }
            assertArrayEquals(video.readBytes(), downloaded.readBytes())
            appContext.runTool("ffmpeg", "-i", downloaded.path, "-i", audio.path, "-c", "copy", result.path)
            val streams = appContext.runTool("ffprobe", "-show_entries", "stream=codec_type", result.path)
            assertTrue(streams.contains("codec_type=video"))
            assertTrue(streams.contains("codec_type=audio"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test(timeout = 30000)
    fun thumbnailFetchAndOfflineCache() {
        val loader = SingletonImageLoader.get(appContext)
        val png = ByteArrayOutputStream()
        Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
            .compress(Bitmap.CompressFormat.PNG, 100, png)
        lateinit var request: ImageRequest
        serveMedia(png.toByteArray(), "image/png", "cover.png") { url ->
            request = ImageRequest.Builder(appContext).data(url).size(8, 8).build()
            val image = runBlocking { loader.execute(request) }
            if (image is ErrorResult) throw image.throwable
            assertTrue(image is SuccessResult)
        }
        val offline = runBlocking { loader.execute(request) } as SuccessResult
        assertEquals(DataSource.MEMORY_CACHE, offline.dataSource)
        val missing = request.newBuilder().data(File(appContext.cacheDir, "missing-cover.png")).build()
        assertTrue(runBlocking { loader.execute(missing) } is ErrorResult)
    }

    @Test(timeout = 90000)
    fun embeddedCoverSurvivesTemporaryFileConflict() {
        awaitTools()
        val dir = Files.createTempDirectory(appContext.cacheDir.toPath(), "artwork").toFile()
        val files = object : DownloadFiles by get<DownloadFiles>() {
            override val temp = dir.resolve("shared")
            override fun directory(audio: Boolean, privateDirectory: Boolean) = dir.absolutePath
        }
        try {
            val audio = dir.resolve("source.m4a")
            appContext.runTool("ffmpeg", "-f", "lavfi", "-i", "sine=duration=1",
                "-c:a", "flac", "-strict", "-2", "-f", "mp4", audio.path)
            val jpg = ByteArrayOutputStream()
            Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, jpg)
            serveMedia(jpg.toByteArray(), "image/jpeg", "cover.jpg") { cover ->
                serveMedia(audio.readBytes(), "audio/mp4", "source.m4a") { url ->
                    val json = dir.resolve("sample.info.json")
                    json.writeText(
                        """{"id":"sample","title":"sample","extractor":"generic","extractor_key":"Generic",
                           "webpage_url":"$url","thumbnail":"$cover","thumbnails":[{"url":"$cover"}],
                           "formats":[{"url":"$url","format_id":"30251","acodec":"flac","vcodec":"none","ext":"m4a"}]}"""
                    )
                    val prefs = DownloadPreferences.EMPTY.copy(
                        extractAudio = true, formatIdString = "30251", outputContainer = "flac",
                        embedThumbnail = true, embedMetadata = true, outputTemplate = "%(title)s.%(ext)s",
                    )
                    var attempts = 0
                    runBlocking {
                        executeMediaRequest(VideoInfo(originalUrl = url), prefs, files, appContext::getString) { request ->
                            val temp = request.buildCommand().single { it.startsWith("temp:") }.removePrefix("temp:")
                            if (++attempts == 1) {
                                throw YoutubeDLException("ERROR: [Errno 17] File exists: '$temp/sample.jpg'")
                            }
                            assertEquals(files.privateTemp, File(temp).parentFile)
                            request.addOption("--load-info-json", json.path)
                            YoutubeDL.execute(request)
                        }
                    }
                    assertEquals(2, attempts)
                    val result = dir.resolve("sample.flac")
                    val streams = appContext.runTool("ffprobe", "-show_streams", result.path)
                    assertTrue(streams.contains("codec_name=flac"))
                    assertTrue(streams.contains("DISPOSITION:attached_pic=1"))
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun serveMedia(bytes: ByteArray, type: String, path: String, download: (String) -> Unit) {
        val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val worker = thread(isDaemon = true) {
            while (!server.isClosed) {
                try {
                    server.accept().use { socket ->
                        socket.soTimeout = 5000
                        val reader = socket.getInputStream().bufferedReader()
                        val head = reader.readLine()?.startsWith("HEAD ") == true
                        while (!reader.readLine().isNullOrEmpty()) {}
                        val header = "HTTP/1.1 200 OK\r\nContent-Type: $type\r\n" +
                            "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                        val out = socket.getOutputStream()
                        out.write(header.toByteArray())
                        if (!head) out.write(bytes)
                    }
                } catch (_: SocketException) {
                    // The downloader can close a probe request before consuming the body.
                }
            }
        }
        try {
            download("http://127.0.0.1:${server.localPort}/$path")
        } finally {
            server.close()
            worker.join(6000)
        }
    }

    @Test
    fun isolatedPreferenceRoundTrip() {
        val store = MMKV.mmkvWithID("seal-instrumentation-test")
        try {
            assertTrue(store.encode("test", "Android 17"))
            store.sync()
            store.clearMemoryCache()
            assertEquals("Android 17", store.decodeString("test"))
        } finally {
            store.removeValueForKey("test")
        }
    }
}

internal fun android.content.Context.runTool(name: String, vararg args: String): String {
    val packages = File(noBackupFilesDir, "youtubedl-android/packages")
    val libraries = listOf("python", "ffmpeg", "aria2c").joinToString(":") {
        File(packages, "$it/usr/lib").absolutePath
    }
    val executable = File(applicationInfo.nativeLibraryDir, "lib$name.so")
    val builder = ProcessBuilder(executable.absolutePath, *args).redirectErrorStream(true)
    builder.environment()["LD_LIBRARY_PATH"] = libraries
    val process = builder.start()
    val output = process.inputStream.bufferedReader().use { it.readText() }
    assertEquals(output, 0, process.waitFor())
    return output
}
