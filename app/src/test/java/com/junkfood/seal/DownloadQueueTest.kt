package com.junkfood.seal

import com.junkfood.seal.ui.page.downloadv2.Filter
import com.junkfood.seal.database.objects.CommandTemplate
import com.junkfood.seal.download.Task.DownloadState.*
import com.junkfood.seal.download.Task.RestartableAction.*
import com.junkfood.seal.download.Task.TypeInfo
import com.junkfood.seal.download.UpdateInterval
import com.junkfood.seal.download.ownedBy
import com.junkfood.seal.download.restartState
import com.junkfood.seal.util.containsArchiveEntry
import kotlinx.coroutines.Job
import org.junit.Assert.*
import org.junit.Test

class DownloadQueueTest {
    @Test fun completedFilesAreNotDuplicatedInQueueFilters() {
        for (filter in Filter.entries) assertFalse(filter.matches(Completed("/video.mp4")))
        assertTrue(Filter.All.matches(Idle))
        assertTrue(Filter.Downloading.matches(ReadyWithInfo))
        assertTrue(Filter.Canceled.matches(Canceled(Download)))
    }

    @Test fun retryCommandAlwaysStartsFromIdle() {
        val command = TypeInfo.CustomCommand(CommandTemplate(1, "test", "--version"))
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
