package com.junkfood.seal.repository

import com.junkfood.seal.download.Task
import com.junkfood.seal.util.TASK_LIST
import kotlinx.serialization.json.Json

internal interface QueueRepository {
    fun read(): Map<Task, Task.State>

    fun write(tasks: Map<Task, Task.State>): Result<String>
}

internal class JsonQueueRepository(private val store: StringPreferences) : QueueRepository {
    private val json = Json {
        ignoreUnknownKeys = true
        allowStructuredMapKeys = true
    }

    private var unpreserved: String? = null

    @Synchronized
    override fun read(): Map<Task, Task.State> {
        val raw = store.readString(TASK_LIST) ?: return emptyMap()
        return try {
            json.decodeFromString<Map<Task, Task.State>>(raw)
        } catch (_: IllegalArgumentException) {
            // Keep the original payload for recovery without logging URLs or command text.
            unpreserved = raw
            preserveUnreadable()
            emptyMap()
        }
    }

    private fun preserveUnreadable() {
        val raw = unpreserved ?: return
        if (store.put("${TASK_LIST}_unreadable", raw)) unpreserved = null
    }

    @Synchronized
    override fun write(tasks: Map<Task, Task.State>): Result<String> = runCatching {
        preserveUnreadable()
        check(unpreserved == null) { "Cannot preserve unreadable queue" }
        val raw = json.encodeToString(tasks)
        check(store.put(TASK_LIST, raw)) { "Queue checkpoint write failed" }
        raw
    }
}
