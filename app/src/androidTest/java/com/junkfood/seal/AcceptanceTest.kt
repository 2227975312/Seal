package com.junkfood.seal

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.junkfood.seal.database.objects.CommandTemplate
import com.junkfood.seal.database.objects.DownloadedVideoInfo
import com.junkfood.seal.download.CommandSpec
import com.junkfood.seal.download.DownloaderV2
import com.junkfood.seal.download.Task
import com.junkfood.seal.download.Task.DownloadState.*
import com.junkfood.seal.repository.HistoryRepository
import com.junkfood.seal.repository.PreferenceRepository
import com.junkfood.seal.util.CONCURRENT
import com.junkfood.seal.util.DatabaseUtil
import com.junkfood.seal.util.DownloadPreferences
import com.junkfood.seal.util.PreferenceUtil
import com.junkfood.seal.util.QUEUE_LIMIT
import com.junkfood.seal.util.TASK_LIST
import com.tencent.mmkv.MMKV
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import kotlin.concurrent.thread
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

/** Only run individual phases on a disposable emulator. Each phase starts a fresh process. */
@RunWith(AndroidJUnit4::class)
class AcceptanceTest : KoinComponent {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val marker = File(context.filesDir, "acceptance-alpha6")
    private val url = "http://127.0.0.1:38493/"
    private val store get() = MMKV.defaultMMKV()

    @Before fun isolated() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("acceptance") == "isolated")
        check(args.getString("class")?.startsWith(javaClass.name + "#") == true)
        check(Build.MODEL.contains("sdk_gphone") && context.packageName == "com.junkfood.seal.debug")
        if (!args.getString("class").orEmpty().endsWith("#seedAlpha6")) {
            check(marker.readText() == "retained")
        }
    }

    private suspend fun await(timeout: Long = 30000, condition: () -> Boolean) {
        withTimeout(timeout) { while (!condition()) delay(100) }
    }

    @Test fun seedAlpha6() = runBlocking {
        check(context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode == 200000160L)
        check(!store.containsKey(TASK_LIST))
        check(!marker.exists())
        marker.writeText("retained")
        store.encode(CONCURRENT, 16)
        if (DatabaseUtil.getTemplateList().none { it.name == "acceptance-alpha6" }) {
            DatabaseUtil.insertTemplate(CommandTemplate(0, "acceptance-alpha6", "--version"))
        }
        DatabaseUtil.insertInfo(DownloadedVideoInfo(0, "alpha6", "tester", url, "", marker.path))
        withTimeout(15000) {
            DatabaseUtil.getDownloadHistoryFlow().first { rows -> rows.any { it.videoPath == marker.path } }
        }
        // Use the installed alpha.6 serializer and the original nested preference class.
        val constructor = Task::class.java.constructors.single { it.parameterCount == 4 }
        val companion = constructor.parameterTypes[2].getField("Companion").get(null)
        val prefs = companion.javaClass.getMethod("createFromPreferences").invoke(companion)
        val task = constructor.newInstance(url, Task.TypeInfo.URL, prefs, "alpha6") as Task
        val fetching = FetchingInfo::class.java.constructors.single { it.parameterCount == 2 }
            .newInstance(kotlinx.coroutines.Job(), task.id) as FetchingInfo
        val state = Task.State::class.java.constructors.single { it.parameterCount == 3 }
            .newInstance(fetching, null, Task.ViewState(url = url)) as Task.State
        assertTrue(PreferenceUtil.encodeTaskListBackup(mapOf(task to state)).isSuccess)
        val raw = requireNotNull(store.decodeString(TASK_LIST))
        assertTrue(raw.contains("alpha6"))
        // Only the isolated alpha.6 seed writes this synthetic JVM compatibility fixture.
        File(context.cacheDir, "queue-alpha6.json").writeText(raw)
    }

    @Test fun verifyUpgrade() = runBlocking {
        val expected = InstrumentationRegistry.getArguments().getString("expectedVersionCode")
        val installed = context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
        assertTrue(installed > 200000160L)
        if (expected != null) assertEquals(expected.toLong(), installed)
        assertEquals("retained", marker.readText())
        assertEquals(16, store.decodeInt(CONCURRENT))
        assertTrue(DatabaseUtil.getTemplateList().any { it.name == "acceptance-alpha6" && it.template == "--version" })
        assertTrue(DatabaseUtil.getDownloadHistoryFlow().first().any { it.videoPath == marker.path && it.videoTitle == "alpha6" })
        val queue = get<DownloaderV2>()
        val states = queue.taskStates
        withTimeout(30000) { states.first { it.isNotEmpty() } }
        val task = states.value.keys.single()
        assertEquals("alpha6", task.id)
        assertEquals(16, task.preferences.concurrentFragments)
        assertEquals(Canceled(Task.RestartableAction.FetchInfo), states.value.getValue(task).downloadState)
        assertTrue(queue.remove(task))
        await { PreferenceUtil.decodeTaskListBackup().isEmpty() }
    }

    @Test fun repositories() = runBlocking {
        val preferences = get<PreferenceRepository>()
        val key = "acceptance-fragments"
        store.encode(key, 16)
        assertEquals(16, preferences.getInt(key))
        assertTrue(preferences.put(key, 8))
        assertEquals(8, store.decodeInt(key))
        store.removeValueForKey(key)

        val history = get<HistoryRepository>()
        val file = File.createTempFile("history-", ".mp4", context.cacheDir)
        val row = DownloadedVideoInfo(0, "sample", "tester", url, "", file.path)
        assertEquals(1, history.importHistory(listOf(row)))
        val saved = history.entries.first().single { it.videoPath == file.path }
        assertEquals(0, history.importHistory(listOf(saved)))
        history.delete(listOf(saved), deleteFile = false)
        assertTrue(file.exists())
        assertTrue(history.entries.first().none { it.videoPath == file.path })
        assertEquals(1, history.importHistory(listOf(saved)))
        val restored = history.entries.first().single { it.videoPath == file.path }
        history.delete(listOf(restored), deleteFile = true)
        assertFalse(file.exists())
    }

    @Test fun corruptBackup() {
        check(marker.exists() && PreferenceUtil.decodeTaskListBackup().isEmpty())
        val bad = "[{broken"
        store.encode(TASK_LIST, bad)
        assertTrue(PreferenceUtil.decodeTaskListBackup().isEmpty())
        assertEquals(bad, store.decodeString("${TASK_LIST}_unreadable"))
        assertTrue(PreferenceUtil.encodeTaskListBackup(emptyMap()).isSuccess)
        assertEquals(bad, store.decodeString("${TASK_LIST}_unreadable"))
    }

    private val directory get() = File(context.filesDir, "acceptance-downloads").apply { mkdirs() }
    @Volatile private var requestedOffset = 0
    @Volatile private var rejectRequests = false
    private var bytes = ByteArray(512 * 1024) { (it % 251).toByte() }

    private suspend fun withServer(slow: Boolean = false, block: suspend () -> Unit) {
        check(marker.exists())
        App.awaitInitialization()
        val socket = ServerSocket(38493, 16, InetAddress.getByName("127.0.0.1"))
        val worker = thread(isDaemon = true) {
            while (!socket.isClosed) {
                try {
                    socket.accept().use { client ->
                        client.soTimeout = 10000
                        val input = client.getInputStream().bufferedReader()
                        val head = input.readLine()?.startsWith("HEAD ") == true
                        var start = 0
                        while (true) {
                            val header = input.readLine() ?: break
                            if (header.isEmpty()) break
                            if (header.startsWith("Range: bytes=", ignoreCase = true)) {
                                start = header.substringAfter('=').substringBefore('-').toInt()
                            }
                        }
                        val output = client.getOutputStream()
                        if (rejectRequests) {
                            output.write("HTTP/1.1 503 Service Unavailable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                            return@use
                        }
                        val status = if (start > 0) {
                            requestedOffset = start
                            "206 Partial Content\r\nContent-Range: bytes $start-${bytes.lastIndex}/${bytes.size}"
                        } else "200 OK"
                        output.write(("HTTP/1.1 $status\r\nContent-Type: video/mp4\r\n" +
                            "Accept-Ranges: bytes\r\nContent-Length: ${bytes.size - start}\r\nConnection: close\r\n\r\n").toByteArray())
                        if (!head) {
                            for (offset in start until bytes.size step 8192) {
                                output.write(bytes, offset, minOf(8192, bytes.size - offset))
                                if (slow) Thread.sleep(2000)
                            }
                        }
                    }
                } catch (_: SocketException) {
                    // yt-dlp may close a probe without reading the response body.
                } catch (_: InterruptedException) {
                    break
                }
            }
        }
        try {
            block()
        } finally {
            socket.close()
            worker.interrupt()
            worker.join(3000)
        }
    }

    private fun command(name: String) = Task(
        url + "$name.mp4",
        Task.TypeInfo.CustomCommand(CommandSpec(0, name, "--no-playlist -o $name.mp4")),
        DownloadPreferences.EMPTY.copy(commandDirectory = directory.path),
    )

    @Test fun interruptTransfer() = runBlocking {
        withServer(slow = true) {
            val queue = get<DownloaderV2>()
            val task = command("resumable")
            queue.enqueue(task)
            await { File(directory, "resumable.mp4.part").length() > 0 &&
                PreferenceUtil.decodeTaskListBackup()[task]?.downloadState is Running }
            // The host force-stops this process after checking the persisted checkpoint.
            File(context.filesDir, "ready-to-resume").writeText(task.id)
            delay(90000)
            fail("Host did not interrupt this transfer")
        }
    }

    @Test fun recoverTransfer() = runBlocking {
        withServer {
            val queue = get<DownloaderV2>()
            val states = queue.taskStates
            withTimeout(30000) { states.first { it.isNotEmpty() } }
            val task = states.value.keys.single()
            assertEquals(File(context.filesDir, "ready-to-resume").readText(), task.id)
            val canceled = states.value.getValue(task).downloadState as Canceled
            assertEquals(Task.RestartableAction.Download, canceled.action)
            val partial = File(directory, "resumable.mp4.part").length()
            assertTrue(partial in 1 until bytes.size.toLong())
            queue.restart(task)
            withTimeout(60000) { states.first { it[task]?.downloadState is Completed } }
            assertArrayEquals(bytes, File(directory, "resumable.mp4").readBytes())
            assertEquals(partial, requestedOffset.toLong())
            assertTrue(queue.remove(task))
            await { PreferenceUtil.decodeTaskListBackup().isEmpty() }
        }
    }

    @Test fun backgroundTransfer() = runBlocking {
        withServer(slow = true) {
            val queue = get<DownloaderV2>()
            val task = command("background")
            queue.enqueue(task)
            await(200000) { queue.taskStates.value[task]?.downloadState is Completed }
            assertArrayEquals(bytes, File(directory, "background.mp4").readBytes())
            assertTrue(queue.remove(task))
            await { PreferenceUtil.decodeTaskListBackup().isEmpty() }
        }
    }

    @Test fun realMedia() = runBlocking {
        check(marker.exists())
        App.awaitInitialization()
        val source = File(directory, "source.mp4")
        context.runTool("ffmpeg", "-y", "-f", "lavfi", "-i", "color=s=64x64:d=2",
            "-f", "lavfi", "-i", "sine=duration=2", "-c:v", "mpeg4", "-c:a", "aac", source.path)
        bytes = source.readBytes()
        val videoDir = App.videoDownloadDir
        val audioDir = App.audioDownloadDir
        val output = java.nio.file.Files.createTempDirectory(directory.toPath(), "media").toFile()
        App.videoDownloadDir = output.path
        App.audioDownloadDir = output.path
        try {
            withServer {
                val prefs = DownloadPreferences.EMPTY.copy(outputTemplate = "%(title)s.%(ext)s")
                val queue = get<DownloaderV2>()
                val task = Task(url + "movie.mp4", preferences = prefs)
                rejectRequests = true
                queue.enqueue(task)
                await {
                    val active = queue.taskStates.value[task]?.downloadState
                    if (active is Task.DownloadState.Error) throw active.throwable
                    active is FetchingInfo && active.waitingForRetry
                }
                rejectRequests = false
                await(90000) {
                    val state = queue.taskStates.value[task]?.downloadState
                    if (state is Task.DownloadState.Error) throw state.throwable
                    state is Completed
                }
                val path = (queue.taskStates.value.getValue(task).downloadState as Completed).filePath
                assertNotNull(path)
                val streams = context.runTool("ffprobe", "-show_entries", "stream=codec_type", requireNotNull(path))
                assertTrue(streams.contains("codec_type=video") && streams.contains("codec_type=audio"))
                assertTrue(queue.remove(task))
                val audioTask = Task(url + "sound.mp4", preferences = prefs.copy(extractAudio = true))
                queue.enqueue(audioTask)
                await(90000) {
                    val state = queue.taskStates.value[audioTask]?.downloadState
                    if (state is Task.DownloadState.Error) throw state.throwable
                    state is Completed
                }
                assertTrue(queue.remove(audioTask))
                val rows = withTimeout(90000) {
                    DatabaseUtil.getDownloadHistoryFlow().first { list ->
                        list.any { it.videoPath == path } && list.any { it.videoPath.startsWith(output.path + "/sound.") }
                    }
                }
                val audio = rows.first { it.videoPath.startsWith(output.path + "/sound.") }
                val audioStreams = context.runTool("ffprobe", "-show_entries", "stream=codec_type", audio.videoPath)
                assertTrue(audioStreams.contains("codec_type=audio"))
                assertFalse(audioStreams.contains("codec_type=video"))

                val unavailable =
                    Task(url + "remux.mp4", preferences = prefs.copy(formatIdString = "missing-format"))
                queue.enqueue(unavailable)
                await(90000) {
                    queue.taskStates.value[unavailable]?.downloadState is Task.DownloadState.Error
                }
                val failed = queue.taskStates.value.getValue(unavailable)
                assertEquals(Task.RestartableAction.Download, (failed.downloadState as Task.DownloadState.Error).action)
                assertNotNull(failed.videoInfo)
                val remux = Task(unavailable.url, preferences = prefs.copy(outputContainer = "mkv"))
                queue.restart(unavailable, remux)
                assertFalse(queue.taskStates.value.containsKey(unavailable))
                assertEquals(failed.videoInfo, queue.taskStates.value.getValue(remux).videoInfo)
                await(90000) {
                    val state = queue.taskStates.value[remux]?.downloadState
                    if (state is Task.DownloadState.Error) throw state.throwable
                    state is Completed
                }
                val completed = queue.taskStates.value.getValue(remux).downloadState as Completed
                val result = requireNotNull(completed.filePath)
                assertTrue(result.endsWith(".mkv"))
                assertTrue(File(result).isFile)
                assertEquals(1, get<HistoryRepository>().entries.first().count { it.videoPath == result })
                assertTrue(queue.remove(remux))
            }
        } finally {
            App.videoDownloadDir = videoDir
            App.audioDownloadDir = audioDir
        }
    }

    // Host expands the system notification and taps its cancel action during this phase.
    @Test fun cancelFromShade() = runBlocking {
        withServer(slow = true) {
            val task = command("shade")
            val queue = get<DownloaderV2>()
            val states = queue.taskStates
            queue.enqueue(task)
            await { File(directory, "shade.mp4.part").length() > 0 }
            val running = states.value.getValue(task).downloadState as Running
            withTimeout(90000) { states.first { it[task]?.downloadState is Canceled } }
            withTimeout(15000) { running.job.join() }
            assertFalse(queue.cancelRun(running.runId))
            await { PreferenceUtil.decodeTaskListBackup()[task]?.downloadState is Canceled }
            assertTrue(queue.remove(task))
            await { PreferenceUtil.decodeTaskListBackup().isEmpty() }
        }
    }

    @Test fun cancelRunning() = runBlocking {
        withServer(slow = true) {
            val task = command("cancel-running")
            val queue = get<DownloaderV2>()
            val partial = File(directory, "cancel-running.mp4.part")
            await { queue.taskStates.value.isEmpty() }
            queue.enqueue(task)
            await { partial.length() > 0 }
            val running = queue.taskStates.value.getValue(task).downloadState as Running
            assertTrue(queue.cancelRun(running.runId))
            assertFalse(queue.cancelRun(running.runId))
            withTimeout(15000) { running.job.join() }
            assertTrue(queue.taskStates.value.getValue(task).downloadState is Canceled)
            queue.restart(task)
            val restarted = queue.taskStates.value.getValue(task).downloadState as Running
            assertNotEquals(running.runId, restarted.runId)
            assertFalse(queue.cancelRun(running.runId))
            assertTrue(restarted.job.isActive)
            await { requestedOffset > 0 }
            assertTrue(queue.remove(task))
            delay(2200)
            assertFalse(queue.taskStates.value.containsKey(task))
            assertFalse(File(directory, "cancel-running.mp4").exists())
            await { PreferenceUtil.decodeTaskListBackup().isEmpty() }
        }
    }

    @Test fun transientServerFailure() = runBlocking {
        withServer {
            rejectRequests = true
            val queue = get<DownloaderV2>()
            val task = Task(url + "retry.mp4", preferences = DownloadPreferences.EMPTY)
            val states = queue.taskStates
            queue.enqueue(task)
            try {
                await {
                    val active = states.value[task]?.downloadState
                    if (active is Task.DownloadState.Error) throw active.throwable
                    active is FetchingInfo && active.waitingForRetry
                }
                assertTrue(queue.cancel(task))
                delay(3500)
                assertTrue(states.value.getValue(task).downloadState is Canceled)
            } finally {
                queue.remove(task)
            }
        }
        Unit
    }

    @Test fun batch() = runBlocking {
        withServer {
            store.encode(QUEUE_LIMIT, 2)
            val queue = get<DownloaderV2>()
            val states = queue.taskStates
            val tasks = (1..5).map { command("batch-$it") }
            com.junkfood.seal.util.engineGate.update {
                tasks.forEach { queue.enqueue(it) }
                assertTrue(states.value.values.all { it.downloadState == Task.DownloadState.Idle })
            }
            withTimeout(30000) { states.first { map -> map.values.count { it.downloadState is Running } == 2 } }
            queue.enqueue(tasks.first())
            assertEquals(5, states.value.size)
            assertEquals(2, states.value.values.count { it.downloadState is Running })
            assertTrue(queue.cancel(tasks.last()))
            assertTrue(states.value[tasks.last()]?.downloadState is Canceled)
            queue.restart(tasks.last())
            withTimeout(120000) {
                while (true) {
                    val snapshot = states.value.values.map { it.downloadState }
                    assertTrue(snapshot.count { it is Running } <= 2)
                    snapshot.filterIsInstance<Task.DownloadState.Error>().firstOrNull()?.let { throw it.throwable }
                    if (snapshot.count { it is Completed } == tasks.size) break
                    delay(100)
                }
            }
            tasks.forEachIndexed { i, task ->
                val log = states.value.getValue(task).commandLog
                assertTrue(log.contains("batch-${i + 1}.mp4"))
                assertArrayEquals(bytes, File(directory, "batch-${i + 1}.mp4").readBytes())
                assertTrue(queue.remove(task))
            }
            await { PreferenceUtil.decodeTaskListBackup().isEmpty() }
            store.removeValueForKey(QUEUE_LIMIT)
        }
    }
}
