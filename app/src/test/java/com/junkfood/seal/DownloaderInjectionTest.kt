package com.junkfood.seal

import com.junkfood.seal.database.objects.CommandTemplate
import com.junkfood.seal.download.DownloadEngine
import com.junkfood.seal.download.DownloadProgress
import com.junkfood.seal.download.DownloadRetry
import com.junkfood.seal.download.DownloaderV2Impl
import com.junkfood.seal.download.QueueNotice
import com.junkfood.seal.download.QueueNotifications
import com.junkfood.seal.download.QueueSnapshots
import com.junkfood.seal.download.Task
import com.junkfood.seal.download.media.VideoInfo
import com.junkfood.seal.util.DownloadPreferences
import com.junkfood.seal.util.EngineGate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloaderInjectionTest {
    private class CommandEngine : DownloadEngine {
        val runs = Channel<Pair<String, DownloadProgress>>(Channel.UNLIMITED)
        val canceled = mutableListOf<String>()

        override fun cancelProcess(id: String, job: Job): Boolean {
            canceled.add(id)
            job.cancel()
            return true
        }

        override suspend fun executeCommand(
            task: Task,
            taskId: String,
            template: CommandTemplate,
            progressCallback: DownloadProgress,
        ): Result<String> {
            runs.send(taskId to progressCallback)
            awaitCancellation()
        }

        override suspend fun getPlaylistOrVideoInfo(
            playlistURL: String,
            taskKey: String,
            downloadPreferences: DownloadPreferences,
        ): Nothing = error("Unexpected playlist request")

        override suspend fun fetchVideoInfoFromUrl(
            url: String,
            playlistIndex: Int?,
            taskKey: String,
            preferences: DownloadPreferences,
        ): Nothing = error("Unexpected metadata request")

        override suspend fun downloadVideo(
            task: Task,
            taskId: String,
            videoInfo: VideoInfo?,
            progressCallback: DownloadProgress,
        ): Nothing = error("Unexpected media request")
    }

    @Test
    fun restartedCommandIgnoresStaleProgressAndCancellation() = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        try {
            withTimeout(5000) {
                val engine = CommandEngine()
                val service = mutableListOf<Boolean>()
                val notices = mutableListOf<QueueNotice>()
                val queue =
                    DownloaderV2Impl(
                        scope = scope,
                        gate = EngineGate(),
                        engine = engine,
                        notifications = QueueNotifications { _, notice -> notices.add(notice) },
                        retry = DownloadRetry({ false }, { true }),
                        snapshots = QueueSnapshots({ emptyMap() }) {},
                        limit = { 1 },
                        setServiceActive = { service.add(it) },
                        nowMillis = { 1000L },
                    )
                val task =
                    Task(
                        "https://example.org/test",
                        Task.TypeInfo.CustomCommand(CommandTemplate(1, "sample", "--simulate")),
                        DownloadPreferences.EMPTY,
                    )
                queue.enqueue(task)
                val (oldId, oldProgress) = engine.runs.receive()
                assertTrue(queue.cancelRun(oldId))
                queue.restart(task)
                val (newId, newProgress) = engine.runs.receive()
                assertFalse(queue.cancelRun(oldId))
                oldProgress(90f, 0, "old")
                newProgress(10f, 0, "new")
                assertEquals("new", queue.taskStates.value.getValue(task).commandLog.trim())
                assertEquals(newId, notices.filterIsInstance<QueueNotice.Progress>().single().runId)
                assertTrue(queue.remove(task))
                newProgress(100f, 0, "late")
                assertTrue(queue.taskStates.value.isEmpty())
                assertEquals(listOf(oldId, newId), engine.canceled)
                assertEquals(listOf(true, false, true, false), service)
            }
        } finally {
            scope.cancel()
        }
    }
}
