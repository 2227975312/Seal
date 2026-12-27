package com.junkfood.seal

import com.junkfood.seal.download.CommandSpec
import com.junkfood.seal.download.DownloadRetry
import com.junkfood.seal.download.EngineCanceled
import com.junkfood.seal.download.QueueNotice
import com.junkfood.seal.download.QueueNotifications
import com.junkfood.seal.download.QueueScheduler
import com.junkfood.seal.download.QueueSnapshots
import com.junkfood.seal.download.QueueState
import com.junkfood.seal.download.Task
import com.junkfood.seal.download.Task.DownloadState.*
import com.junkfood.seal.download.Task.RestartableAction.Download
import com.junkfood.seal.download.Task.RestartableAction.FetchInfo
import com.junkfood.seal.util.DownloadPreferences
import com.junkfood.seal.util.EngineGate
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class QueueComponentsTest {
    private val media = Task("https://example.test/video", preferences = DownloadPreferences.EMPTY)
    private val command =
        Task(media.url, Task.TypeInfo.CustomCommand(CommandSpec(1, "test", "--version")), media.preferences)
    private val idle = Task.State(Idle, null, Task.ViewState())

    @Test
    fun nativeCancellationPreservesRestartStageWithoutRetry() = runBlocking {
        val retry = DownloadRetry({ true }, { true }) { error("Unexpected retry") }
        for (fetch in listOf(true, false)) {
            val result = retry.run(idle, fetch, false, { error("Unexpected wait") }) {
                throw EngineCanceled(Exception("connection reset"))
            }
            assertEquals(Canceled(if (fetch) FetchInfo else Download), result.downloadState)
        }
    }

    @Test
    fun publishedMapsAreReadOnlyAndIndependentOfLaterWrites() {
        val queue = QueueState()
        assertFalse(queue.states is MutableStateFlow<*>)
        queue.tasks[media] = idle
        queue.tasks[command] = idle
        assertTrue(queue.states.value.isEmpty())
        queue.publish()
        val snapshot = queue.states.value
        assertThrows(UnsupportedOperationException::class.java) {
            (snapshot as MutableMap).clear()
        }
        queue.tasks.clear()
        queue.publish()
        assertEquals(setOf(media, command), snapshot.keys)
        assertTrue(queue.states.value.isEmpty())
    }

    @Test
    fun subscriberSeesProgressAndResubscribingReadsLatestState() = runBlocking {
        val queue = QueueState()
        val running = Running(taskId = media.id)
        queue.tasks[media] = idle.copy(downloadState = running)
        queue.publish()
        val subscriber = launch(start = CoroutineStart.UNDISPATCHED) {
            val first = queue.states.first { (it[media]?.downloadState as? Running)?.progress == .5f }
            assertEquals("progress", first.getValue(media).commandLog)
        }
        queue.tasks[media] = idle.copy(downloadState = running.copy(progress = .5f), commandLog = "progress")
        queue.publish()
        withTimeout(5000) { subscriber.join() }
        queue.tasks[media] = idle.copy(downloadState = Canceled(Download, .5f))
        queue.publish()
        assertEquals(Canceled(Download, .5f), queue.states.first().getValue(media).downloadState)
    }

    @Test
    fun schedulerCountsRetryWaitAndDoesNotStopJobsWhenLimitDrops() = runBlocking {
        val waiting = Running(taskId = media.id, waitingForRetry = true)
        val tasks = mutableMapOf(media to idle.copy(downloadState = waiting), command to idle)
        val gate = EngineGate()
        var executions = 0
        val scheduler =
            QueueScheduler(this, gate, { fail() }) { task, _, fetch, job, runId ->
                val active = tasks.getValue(task).downloadState as Running
                assertSame(job, active.job)
                assertEquals(runId, active.runId)
                assertFalse(fetch)
                executions++
            }
        assertTrue(scheduler.schedule(tasks, 1))
        assertEquals(Idle, tasks.getValue(command).downloadState)
        scheduler.schedule(tasks, 2)
        scheduler.schedule(tasks, 1)
        val running = tasks.getValue(command).downloadState as Running
        assertTrue(running.job.isActive)
        running.job.join()
        gate.update { assertEquals(1, executions) }
    }

    @Test
    fun schedulerWaitsOnceForUpdateAndResumesParsing() = runBlocking {
        val gate = EngineGate()
        val tasks = mutableMapOf(media to idle)
        var resumes = 0
        val scheduler =
            QueueScheduler(this, gate, { resumes++ }) { _, _, fetch, _, _ -> assertTrue(fetch) }
        gate.update {
            repeat(3) { assertFalse(scheduler.schedule(tasks, 1)) }
            yield()
            assertEquals(Idle, tasks.getValue(media).downloadState)
        }
        yield()
        assertEquals(1, resumes)
        assertTrue(scheduler.schedule(tasks, 1))
        (tasks.getValue(media).downloadState as FetchingInfo).job.join()
    }

    @Test
    fun retriesAreLimitedPerStageAndCommandsNeverWait() = runBlocking {
        val delays = mutableListOf<Long>()
        val waiting = mutableListOf<Boolean>()
        val retry = DownloadRetry({ true }, { true }) { delays.add(it) }
        for (fetch in listOf(true, false)) {
            val result = retry.run(idle, fetch, false, { waiting.add(it) }) { error("timed out") }
            assertEquals(if (fetch) FetchInfo else Download, (result.downloadState as Error).action)
        }
        val commandResult = retry.run(idle, false, true, { fail() }) { error("timed out") }
        assertTrue(commandResult.downloadState is Error)
        assertEquals(listOf(3000L, 9000L, 3000L, 9000L), delays)
        assertEquals(List(8) { it % 2 == 0 }, waiting)
    }

    @Test
    fun offlineAfterWaitPreservesOriginalFailure() = runBlocking {
        val cause = IllegalStateException("HTTP Error 503")
        val retry = DownloadRetry({ true }, { false }) {}
        var attempts = 0
        val result =
            retry.run(idle, false, false, { assertTrue(it) }) {
                attempts++
                throw cause
            }
        assertSame(cause, (result.downloadState as Error).throwable)
        assertEquals(1, attempts)
    }

    @Test
    fun restorePrecedesQueuedWritesAndCompletedTasksAreExcluded() = runBlocking {
        val done = media.copy(id = "done")
        val saved =
            mapOf(
                media to idle.copy(downloadState = FetchingInfo(taskId = media.id)),
                command to idle.copy(downloadState = Running(taskId = command.id, progress = .4f)),
                done to idle.copy(downloadState = Completed(null)),
            )
        val writes = mutableListOf<Map<Task, Task.State>>()
        val snapshots = QueueSnapshots({ saved }) { writes.add(it) }
        val live = mutableMapOf(done to saved.getValue(done))
        repeat(3) { snapshots.request() }
        val worker = launch(start = CoroutineStart.UNDISPATCHED) {
            snapshots.run({ live.putAll(it) }) { live.toMap() }
        }
        worker.cancelAndJoin()
        val restored = writes.single()
        assertEquals(setOf(media, command), restored.keys)
        assertEquals(Canceled(FetchInfo), restored.getValue(media).downloadState)
        assertEquals(Canceled(Download, .4f), restored.getValue(command).downloadState)
    }

    @Test
    fun notificationsThrottleEachRunAndKeepTaskIdentity() {
        val events = mutableListOf<QueueNotice>()
        val notifications = QueueNotifications { id, event ->
            assertEquals(command.id.hashCode(), id)
            events.add(event)
        }
        val progress = notifications.progress(command, "", "old")
        progress(0, 10f, "a")
        progress(749, 15f, "b")
        progress(750, 20f, "c")
        notifications.cancel(command)
        notifications.progress(command, "", "new")(751, 0f, "d")
        notifications.finish(command, "title", ReadyWithInfo)
        notifications.finish(command, "title", Completed(null))
        assertEquals(
            listOf(
                QueueNotice.Progress("old", 10, "a", "test", command.url),
                QueueNotice.Progress("old", 20, "c", "test", command.url),
                QueueNotice.Cancel,
                QueueNotice.Progress("new", 0, "d", "test", command.url),
                QueueNotice.Finished("title", null),
            ),
            events,
        )
    }
}
