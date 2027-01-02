package com.junkfood.seal

import com.junkfood.seal.database.objects.CommandTemplate
import com.junkfood.seal.download.CommandSpec
import com.junkfood.seal.download.Task
import com.junkfood.seal.download.Task.DownloadState.*
import com.junkfood.seal.download.Task.RestartableAction.*
import com.junkfood.seal.download.Task.TypeInfo
import com.junkfood.seal.download.TaskFactory
import com.junkfood.seal.download.UpdateInterval
import com.junkfood.seal.download.media.VideoInfo
import com.junkfood.seal.download.ownedBy
import com.junkfood.seal.download.request.containsArchiveEntry
import com.junkfood.seal.download.restartState
import com.junkfood.seal.ui.page.downloadv2.Filter
import com.junkfood.seal.ui.page.downloadv2.transferDetails
import com.junkfood.seal.util.DownloadPreferences
import com.junkfood.seal.util.EngineGate
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class DownloadQueueTest {
    @Test fun commandUsesExistingIdentityAndKeepsLogsOutOfBackup() {
        val urls = "https://example.test/a?x=1#q\nhttps://example.test/b"
        val template = CommandTemplate(1, "测试 / %", "--version")
        val task = TaskFactory.createCommand(urls, template, DownloadPreferences.EMPTY)
        assertEquals("${urls}_1_测试 / %_778147723", task.id)
        assertEquals(TypeInfo.CustomCommand(CommandSpec(1, "测试 / %", "--version")), task.type)
        val encoded = Json.encodeToString(task)
        assertEquals(task, Json.decodeFromString<Task>(encoded))
        assertEquals(Json.encodeToString(template), Json.encodeToString((task.type as TypeInfo.CustomCommand).template))
        val state = Task.State(Idle, null, Task.ViewState(url = urls), commandLog = "private-output")
        val backup = Json.encodeToString(state)
        assertFalse(backup.contains("private-output"))
        assertEquals("", Json.decodeFromString<Task.State>(backup).commandLog)
    }

    @Test fun updateWaitsForAllReadersAndReleasesOnFailure() = runBlocking {
        val gate = EngineGate()
        assertTrue(gate.tryEnter())
        assertTrue(gate.tryEnter())
        val update = async(start = CoroutineStart.UNDISPATCHED) {
            runCatching { gate.update { error("failed") } }
        }
        gate.leave()
        assertFalse(update.isCompleted)
        gate.leave()
        assertTrue(update.await().isFailure)
        gate.read { assertTrue(gate.tryEnter()) }
        gate.leave()
    }

    @Test fun canceledUpdateResumesWaitingReaders() = runBlocking {
        val gate = EngineGate()
        val update = launch(start = CoroutineStart.UNDISPATCHED) {
            gate.update { awaitCancellation() }
        }
        assertFalse(gate.tryEnter())
        val reader = async(start = CoroutineStart.UNDISPATCHED) { gate.read { 42 } }
        assertFalse(reader.isCompleted)
        update.cancelAndJoin()
        assertEquals(42, reader.await())
        assertEquals(1, gate.update { 1 })
    }

    @Test fun completedFilesAreNotDuplicatedInQueueFilters() {
        for (filter in Filter.entries) assertFalse(filter.matches(Completed("/video.mp4")))
        assertTrue(Filter.All.matches(Idle))
        assertTrue(Filter.Downloading.matches(ReadyWithInfo))
        assertTrue(Filter.Canceled.matches(Canceled(Download)))
    }

    @Test fun activeQueueExcludesFailuresAndCancellations() {
        val active =
            listOf(
                Idle,
                ReadyWithInfo,
                FetchingInfo(taskId = "fetch"),
                Running(taskId = "download"),
                FetchingInfo(taskId = "fetch", waitingForRetry = true),
                Running(taskId = "download", waitingForRetry = true),
            )
        val failed = Task.DownloadState.Error(action = Download)
        val canceled = Canceled(Download)
        val states = active + listOf(failed, canceled, Completed(null))
        assertEquals(active, states.filter(Filter.Downloading::matches))
        assertEquals(listOf(failed), states.filter(Filter.Failed::matches))
        assertEquals(listOf(canceled), states.filter(Filter.Canceled::matches))
    }

    @Test fun missingUploaderDoesNotProduceNullText() {
        val info = VideoInfo(title = "Local")
        assertEquals("", Task.ViewState.fromVideoInfo(info).uploader)
        assertEquals("Channel", Task.ViewState.fromVideoInfo(info.copy(channel = "Channel")).uploader)
    }

    @Test fun progressOnlyShowsAvailableTransferDetails() {
        assertEquals(
            "2.30MiB/s" to "01:02:03",
            transferDetails("[download] 42.1% of 1GiB at 2.30MiB/s ETA 01:02:03"),
        )
        assertEquals("921KiB/s" to null, transferDetails("at 921KiB/s ETA Unknown"))
        assertEquals(null to null, transferDetails("[Merger] Merging formats"))
    }

    @Test fun retryCommandAlwaysStartsFromIdle() {
        val command = TypeInfo.CustomCommand(CommandSpec(1, "test", "--version"))
        assertSame(Idle, restartState(Download, command, false))
        assertSame(Idle, restartState(Download, command, true))
    }

    @Test fun retryNeedsUsableMetadata() {
        assertSame(Idle, restartState(Download, TypeInfo.URL, false))
        assertSame(Idle, restartState(FetchInfo, TypeInfo.URL, true))
        assertSame(ReadyWithInfo, restartState(Download, TypeInfo.Playlist(2), true))
    }

    @Test fun lateCallbacksCannotUpdateRemovedCanceledOrRestartedTasks() {
        val old = Job()
        assertTrue(Running(old, "id").ownedBy(old))
        assertFalse(null.ownedBy(old))
        assertFalse(Canceled(Download).ownedBy(old))
        assertFalse(Running(Job(), "id").ownedBy(old))
        assertFalse(FetchingInfo(Job(), "id").ownedBy(old))
    }

    @Test fun frequentProgressDoesNotPostponeNextCheckpoint() {
        val interval = UpdateInterval(4000)
        assertTrue(interval.due(100))
        for (i in 101L..4099L) assertFalse(interval.due(i))
        assertTrue(interval.due(4100))
    }

    @Test fun archiveMatchesOnlyCompleteEntries() {
        val lines = sequenceOf("youtube abcd", "other abc", "  youtube XyZ  ")
        assertFalse(lines.containsArchiveEntry("youtube abc"))
        assertFalse(lines.containsArchiveEntry("youtube xyz"))
        assertTrue(lines.containsArchiveEntry("youtube XyZ"))
    }
}
