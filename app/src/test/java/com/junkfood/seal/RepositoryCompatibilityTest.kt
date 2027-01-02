package com.junkfood.seal

import com.junkfood.seal.database.backup.BackupUtil.decodeToBackup
import com.junkfood.seal.download.Task
import com.junkfood.seal.repository.JsonQueueRepository
import com.junkfood.seal.repository.StringPreferences
import com.junkfood.seal.util.CONCURRENT
import com.junkfood.seal.util.DownloadPreferences
import com.junkfood.seal.util.QUEUE_LIMIT
import com.junkfood.seal.util.QUEUE_RETRY
import com.junkfood.seal.util.TASK_LIST
import com.junkfood.seal.util.booleanDefault
import com.junkfood.seal.util.intDefault
import org.junit.Assert.*
import org.junit.Test

class RepositoryCompatibilityTest {
    private class Storage : StringPreferences {
        val data = mutableMapOf<String, String>()
        var writable = true

        override fun readString(key: String) = data[key]

        override fun put(key: String, value: String): Boolean {
            if (writable) data[key] = value
            return writable
        }
    }

    @Test
    fun legacyDefaultsAndTaskIdentitySurviveNewProcessingOptions() {
        assertEquals(3, QUEUE_LIMIT.intDefault())
        assertEquals(8, CONCURRENT.intDefault())
        assertTrue(QUEUE_RETRY.booleanDefault())
        fun id(prefs: DownloadPreferences) = Task("sample", preferences = prefs).id
        val original = DownloadPreferences.EMPTY
        assertEquals("sample__778147723", id(original))
        assertNotEquals(id(original), id(original.copy(embedChapters = false)))
        assertNotEquals(id(original.copy(outputContainer = "mp4")), id(original.copy(outputContainer = "mkv")))
    }

    @Test
    fun readsSnapshotWrittenByAlpha6WithoutRecreatingItsDefaults() {
        val storage = Storage()
        val raw = requireNotNull(javaClass.getResource("/queue-alpha6.json")).readText()
        storage.data[TASK_LIST] = raw
        val repository = JsonQueueRepository(storage)
        val snapshot = repository.read()
        val (task, state) = snapshot.entries.single()
        assertEquals("alpha6", task.id)
        assertEquals(task.id, (state.downloadState as Task.DownloadState.FetchingInfo).taskId)
        assertEquals(16, task.preferences.concurrentFragments)
        assertNull(task.preferences.outputContainer)
        assertTrue(task.preferences.embedChapters)
        assertEquals("", state.commandLog)
        assertTrue(repository.write(snapshot).isSuccess)
        val restored = repository.read().keys.single()
        assertEquals(task, restored)
        assertEquals(task.timeCreated, restored.timeCreated)
        assertFalse(storage.data.containsKey("task_list_unreadable"))
    }

    @Test
    fun queueReadsOldFieldsAndKeepsExplicitIdsWithoutLogs() {
        val storage = Storage()
        val queue = JsonQueueRepository(storage)
        val task = Task("sample", preferences = DownloadPreferences.EMPTY, id = "legacy")
        val state = Task.State(Task.DownloadState.Idle, null, Task.ViewState(url = task.url))
        val raw = queue.write(mapOf(task to state.copy(commandLog = "transient"))).getOrThrow()
        assertFalse(raw.contains("transient"))
        assertFalse(raw.contains("outputContainer"))
        assertFalse(raw.contains("embedChapters"))
        storage.data["task_list"] = raw.replaceFirst("{", """{"extra":true,""")
        assertEquals(mapOf(task to state), queue.read())
    }

    @Test
    fun damagedQueueSurvivesFailedBackupAndLaterCheckpoint() {
        val storage = Storage()
        val queue = JsonQueueRepository(storage)
        storage.data[TASK_LIST] = "[broken"
        storage.writable = false
        assertTrue(queue.read().isEmpty())
        assertTrue(queue.write(emptyMap()).isFailure)
        assertEquals("[broken", storage.data[TASK_LIST])
        storage.writable = true
        assertTrue(queue.write(emptyMap()).isSuccess)
        assertEquals("[broken", storage.data["task_list_unreadable"])
        assertTrue(queue.read().isEmpty())
    }

    @Test
    fun oldHistoryWithoutExtractorStillImports() {
        val raw = """{"downloadHistory":[{"id":5,"videoTitle":"sample","videoAuthor":"test",
            "videoUrl":"local","thumbnailUrl":"","videoPath":"sample.mp4","extra":1}]}"""
        val row = raw.decodeToBackup().getOrThrow().downloadHistory!!.single()
        assertEquals("Unknown", row.extractor)
        assertEquals(0L, row.downloadedAtMillis)
        assertEquals("sample.mp4", row.videoPath)
    }
}
