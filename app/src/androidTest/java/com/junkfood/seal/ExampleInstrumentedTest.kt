package com.junkfood.seal

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil3.SingletonImageLoader
import coil3.decode.DataSource
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.junkfood.seal.database.objects.CommandTemplate
import com.junkfood.seal.download.DownloaderV2
import com.junkfood.seal.download.Task
import com.junkfood.seal.util.DownloadUtil
import com.junkfood.seal.util.NotificationUtil
import com.tencent.mmkv.MMKV
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.nio.file.Files
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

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
            type = Task.TypeInfo.CustomCommand(CommandTemplate(-1, "retry-test", "--invalid-seal-option")),
            preferences = DownloadUtil.DownloadPreferences.createFromPreferences().copy(cookies = false),
        )
        suspend fun awaitFailure(): Task.DownloadState.Error = withTimeout(30000) {
            while (queue.getTaskStateMap()[task]?.downloadState !is Task.DownloadState.Error) delay(50)
            queue.getTaskStateMap().getValue(task).downloadState as Task.DownloadState.Error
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
        assertFalse(queue.getTaskStateMap().containsKey(task))
    }

    private fun runTool(name: String, vararg args: String): String {
        val packages = File(appContext.noBackupFilesDir, "youtubedl-android/packages")
        val libraries = listOf("python", "ffmpeg", "aria2c").joinToString(":") {
            File(packages, "$it/usr/lib").absolutePath
        }
        val executable = File(appContext.applicationInfo.nativeLibraryDir, "lib$name.so")
        val builder = ProcessBuilder(executable.absolutePath, *args).redirectErrorStream(true)
        builder.environment()["LD_LIBRARY_PATH"] = libraries
        val process = builder.start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        assertEquals(output, 0, process.waitFor())
        return output
    }

    @Test
    fun nativeToolsRunOnDevice() {
        awaitTools()
        assertTrue(runTool("python", "--version").contains("Python"))
        assertTrue(runTool("aria2c", "--version").contains("aria2"))
        assertTrue(runTool("ffprobe", "-version").contains("ffprobe"))
        assertTrue(runTool("ffmpeg", "-version").contains("ffmpeg"))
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
            runTool("ffmpeg", "-f", "lavfi", "-i", "color=s=64x64:d=1", "-c:v", "mpeg4", video.path)
            runTool("ffmpeg", "-f", "lavfi", "-i", "sine=duration=1", "-c:a", "aac", audio.path)
            serveMedia(video.readBytes(), "video/mp4", "sample.mp4") { url ->
                val request = YoutubeDLRequest(url).apply {
                    addOption("--no-playlist")
                    addOption("--retries", 0)
                    addOption("--socket-timeout", 5)
                    addOption("-o", downloaded.path)
                }
                YoutubeDL.execute(request)
            }
            assertArrayEquals(video.readBytes(), downloaded.readBytes())
            runTool("ffmpeg", "-i", downloaded.path, "-i", audio.path, "-c", "copy", result.path)
            val streams = runTool("ffprobe", "-show_entries", "stream=codec_type", result.path)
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
