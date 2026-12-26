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
import com.junkfood.seal.download.Task.DownloadState.Canceled
import com.junkfood.seal.download.Task.DownloadState.Completed
import com.junkfood.seal.download.Task.DownloadState.Error
import com.junkfood.seal.download.Task.DownloadState.FetchingInfo
import com.junkfood.seal.download.Task.DownloadState.Idle
import com.junkfood.seal.download.Task.DownloadState.ReadyWithInfo
import com.junkfood.seal.download.Task.DownloadState.Running
import com.junkfood.seal.download.Task.RestartableAction.Download
import com.junkfood.seal.download.Task.RestartableAction.FetchInfo
import com.junkfood.seal.download.media.VideoInfo
import com.junkfood.seal.util.DownloadPreferences
import com.junkfood.seal.util.EngineGate
import java.io.IOException
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class QueueLifecycleTest {
    private val prefs = DownloadPreferences.EMPTY
    private val task = Task("https://example.org/one", preferences = prefs)
    private val other = Task("https://example.org/two", preferences = prefs)
    private val info = VideoInfo(id = "one", title = "One", originalUrl = task.url)
    private val ready = Task.State(ReadyWithInfo, info, Task.ViewState.fromVideoInfo(info))

    private class Transfer(val task: Task, val id: String, val progress: DownloadProgress) {
        val result = CompletableDeferred<Result<List<String>>>()
    }

    private class Harness(scope: CoroutineScope, restored: Map<Task, Task.State>) : DownloadEngine {
        val requests = Channel<CompletableDeferred<Result<VideoInfo>>>(Channel.UNLIMITED)
        val transfers = Channel<Transfer>(Channel.UNLIMITED)
        val waits = Channel<Long>(Channel.UNLIMITED)
        val canceled = mutableListOf<String>()
        val notices = mutableListOf<QueueNotice>()
        var allowCancellation = true
        var limit = 1
        val queue =
            DownloaderV2Impl(
                scope = scope,
                gate = EngineGate(),
                engine = this,
                notifications = QueueNotifications { _, notice -> notices.add(notice) },
                retry =
                    DownloadRetry({ true }, { true }) { millis ->
                        waits.send(millis)
                        awaitCancellation()
                    },
                snapshots = QueueSnapshots({ restored }) {},
                limit = { limit },
                setServiceActive = {},
                nowMillis = { 1000L },
            )

        fun state(task: Task) = queue.taskStates.value.getValue(task).downloadState

        suspend fun awaitState(task: Task, expected: Task.DownloadState) {
            queue.taskStates.first { it[task]?.downloadState == expected }
        }

        override fun cancelProcess(id: String, job: Job): Boolean {
            if (!allowCancellation) return false
            canceled.add(id)
            job.cancel()
            return true
        }

        override suspend fun fetchVideoInfoFromUrl(
            url: String,
            playlistIndex: Int?,
            taskKey: String,
            preferences: DownloadPreferences,
        ): Result<VideoInfo> {
            val response = CompletableDeferred<Result<VideoInfo>>()
            requests.send(response)
            return response.await()
        }

        override suspend fun downloadVideo(
            task: Task,
            taskId: String,
            videoInfo: VideoInfo?,
            progressCallback: DownloadProgress,
        ): Result<List<String>> {
            checkNotNull(videoInfo)
            val transfer = Transfer(task, taskId, progressCallback)
            transfers.send(transfer)
            return try {
                transfer.result.await()
            } catch (_: CancellationException) {
                // Simulate a native process reporting success after it was canceled.
                Result.success(listOf("late.mp4"))
            }
        }

        override suspend fun getPlaylistOrVideoInfo(
            playlistURL: String,
            taskKey: String,
            downloadPreferences: DownloadPreferences,
        ): Nothing = error("Unexpected playlist request")

        override suspend fun executeCommand(
            task: Task,
            taskId: String,
            template: CommandTemplate,
            progressCallback: DownloadProgress,
        ): Nothing = error("Unexpected custom command")
    }

    private fun exercise(
        restored: Map<Task, Task.State> = emptyMap(),
        block: suspend Harness.() -> Unit,
    ) = runBlocking {
        withTimeout(5000) {
            val scope = CoroutineScope(coroutineContext + Job(coroutineContext.job))
            try {
                Harness(scope, restored).block()
            } finally {
                scope.cancel()
            }
        }
    }

    @Test
    fun parseFailureRestartsFromMetadataAndFormatFailureReusesIt() = exercise {
        queue.enqueue(task)
        assertTrue(state(task) is FetchingInfo)
        requests.receive().complete(Result.failure(IOException("HTTP Error 404")))
        queue.taskStates.first { it[task]?.downloadState is Error }
        assertEquals(FetchInfo, (state(task) as Error).action)

        queue.restart(task)
        requests.receive().complete(Result.success(info))
        val first = transfers.receive()
        assertEquals(first.id, (state(task) as Running).runId)
        first.result.complete(Result.failure(IOException("Requested format is not available")))
        queue.taskStates.first { it[task]?.downloadState is Error }
        assertEquals(Download, (state(task) as Error).action)

        val replacement = Task(task.url, preferences = prefs.copy(outputContainer = "mkv"))
        queue.restart(task, replacement)
        assertFalse(task in queue.taskStates.value)
        val second = transfers.receive()
        assertEquals(replacement, second.task)
        assertSame(info, queue.taskStates.value.getValue(replacement).videoInfo)
        assertFalse(queue.cancelRun(first.id))
        second.result.complete(Result.success(listOf("one.mkv")))
        awaitState(replacement, Completed("one.mkv"))
        assertEquals(2, notices.filterIsInstance<QueueNotice.Failure>().size)
        assertEquals("one.mkv", notices.filterIsInstance<QueueNotice.Finished>().single().path)
    }

    @Test
    fun concurrentRunAndTaskCancellationReleaseOnlyOneSlot() = exercise {
        limit = 2
        val pending = Task("https://example.org/three", preferences = prefs)
        queue.enqueue(task, ready)
        val first = transfers.receive()
        queue.enqueue(other, ready)
        val second = transfers.receive()
        queue.enqueue(pending)
        assertSame(Idle, state(pending))
        first.progress(25f, 0, "partial")
        val active = state(task) as Running
        val barrier = CyclicBarrier(2)
        val results = coroutineScope {
            listOf(
                async(Dispatchers.IO) {
                    barrier.await(3, TimeUnit.SECONDS)
                    queue.cancel(task)
                },
                async(Dispatchers.IO) {
                    barrier.await(3, TimeUnit.SECONDS)
                    queue.cancelRun(first.id)
                },
            ).awaitAll()
        }
        active.job.join()
        assertEquals(1, results.count { it })
        assertEquals(listOf(first.id), canceled)
        assertEquals(Canceled(Download, 0.25f), state(task))
        assertEquals(second.id, (state(other) as Running).runId)
        assertTrue(state(pending) is FetchingInfo)
        assertEquals(1, notices.count { it == QueueNotice.Cancel })
        assertTrue(notices.none { it is QueueNotice.Finished })
        second.result.complete(Result.success(listOf("two.mp4")))
        awaitState(other, Completed("two.mp4"))
    }

    @Test
    fun removeAndReenqueueRejectsOldResultAndProgress() = exercise {
        queue.enqueue(task, ready)
        val old = transfers.receive()
        val oldJob = (state(task) as Running).job
        assertTrue(queue.remove(task))
        // Reuse the same key before the canceled coroutine can return its late success.
        queue.enqueue(task, ready)
        val current = transfers.receive()
        oldJob.join()
        old.progress(99f, 0, "old")
        current.progress(10f, 0, "current")
        val running = state(task) as Running
        assertEquals(current.id, running.runId)
        assertEquals("current", running.progressText)
        assertFalse(queue.cancelRun(old.id))
        current.result.complete(Result.success(listOf("current.mp4")))
        awaitState(task, Completed("current.mp4"))
        assertEquals("current.mp4", notices.filterIsInstance<QueueNotice.Finished>().single().path)
    }

    @Test
    fun canceledMetadataRetryStartsANewProbeOnlyAfterRestart() = exercise {
        queue.enqueue(task)
        requests.receive().complete(Result.failure(IOException("connection reset")))
        assertEquals(3000L, waits.receive())
        val waiting = state(task) as FetchingInfo
        assertTrue(waiting.waitingForRetry)
        assertTrue(queue.cancel(task))
        waiting.job.join()
        assertEquals(Canceled(FetchInfo), state(task))
        assertTrue(requests.tryReceive().isFailure)
        assertTrue(canceled.isEmpty())
        queue.restart(task)
        val probe = requests.receive()
        assertFalse(queue.cancelRun(waiting.runId))
        probe.complete(Result.success(info))
        val transfer = transfers.receive()
        transfer.result.complete(Result.success(listOf("one.mp4")))
        awaitState(task, Completed("one.mp4"))
    }

    @Test
    fun refusedCancellationKeepsOwnershipAndBlocksPendingWork() = exercise {
        queue.enqueue(task, ready)
        val transfer = transfers.receive()
        queue.enqueue(other)
        allowCancellation = false
        assertFalse(queue.cancelRun(transfer.id))
        assertFalse(queue.remove(task))
        assertSame(Idle, state(other))
        assertEquals(transfer.id, (state(task) as Running).runId)
        transfer.result.complete(Result.success(listOf("one.mp4")))
        awaitState(task, Completed("one.mp4"))
        assertTrue(state(other) is FetchingInfo)
        assertTrue(notices.none { it == QueueNotice.Cancel })
    }

    @Test
    fun cancelDuringBackoffBypassesNativeCancelAndResumesNextTask() = exercise {
        queue.enqueue(task, ready)
        val transfer = transfers.receive()
        queue.enqueue(other)
        transfer.result.complete(Result.failure(IOException("HTTP Error 503")))
        assertEquals(3000L, waits.receive())
        val waiting = state(task) as Running
        assertTrue(waiting.waitingForRetry)
        assertSame(Idle, state(other))
        assertTrue(queue.cancelRun(transfer.id))
        waiting.job.join()
        assertTrue(canceled.isEmpty())
        assertEquals(Download, (state(task) as Canceled).action)
        assertTrue(state(other) is FetchingInfo)
        assertTrue(transfers.tryReceive().isFailure)
    }

    @Test
    fun recoveryPreservesInterruptedStageAndSkipsFinishedTasks() {
        val finished = Task("https://example.org/finished", preferences = prefs)
        val restored = mapOf(
            task to ready.copy(downloadState = Running(taskId = task.id, progress = 0.6f)),
            other to Task.State(FetchingInfo(taskId = other.id), null, Task.ViewState(url = other.url)),
            finished to ready.copy(downloadState = Completed("done.mp4")),
        )
        exercise(restored) {
            awaitState(task, Canceled(Download, 0.6f))
            assertEquals(Canceled(FetchInfo), state(other))
            assertFalse(finished in queue.taskStates.value)
            assertTrue(requests.tryReceive().isFailure)
            assertTrue(transfers.tryReceive().isFailure)
            queue.restart(task)
            val resumed = transfers.receive()
            assertEquals(task, resumed.task)
            queue.restart(other)
            assertSame(Idle, state(other))
            resumed.result.complete(Result.success(listOf("one.mp4")))
            awaitState(task, Completed("one.mp4"))
            assertTrue(state(other) is FetchingInfo)
        }
    }
}
