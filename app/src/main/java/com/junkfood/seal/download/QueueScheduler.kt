package com.junkfood.seal.download

import com.junkfood.seal.download.Task.DownloadState
import com.junkfood.seal.download.Task.DownloadState.FetchingInfo
import com.junkfood.seal.download.Task.DownloadState.Idle
import com.junkfood.seal.download.Task.DownloadState.ReadyWithInfo
import com.junkfood.seal.download.Task.DownloadState.Running
import com.junkfood.seal.download.Task.TypeInfo
import com.junkfood.seal.util.EngineGate
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

internal fun queueLimit(value: Int) = value.coerceIn(1, 5)

internal class QueueScheduler(
    private val scope: CoroutineScope,
    private val gate: EngineGate,
    private val resume: () -> Unit,
    private val execute: suspend (Task, Task.State, Boolean, Job, String) -> Unit,
) {
    private val waitingForUpdate = java.util.concurrent.atomic.AtomicBoolean()

    /** Called under the queue lock. Returns whether the foreground service is needed. */
    fun schedule(tasks: MutableMap<Task, Task.State>, requestedLimit: Int): Boolean {
        var active = tasks.values.count { it.downloadState is DownloadState.Cancelable }
        val limit = queueLimit(requestedLimit)
        while (active < limit) {
            val (task, state) =
                tasks.entries
                    .filter { it.value.downloadState == ReadyWithInfo || it.value.downloadState == Idle }
                    .minWithOrNull(compareBy({ it.value.downloadState }, { it.key.timeCreated })) ?: break
            if (!gate.tryEnter()) {
                if (waitingForUpdate.compareAndSet(false, true)) {
                    scope.launch {
                        gate.awaitAvailable()
                        waitingForUpdate.set(false)
                        resume()
                    }
                }
                break
            }
            val runId = UUID.randomUUID().toString()
            val fetch =
                task.type !is TypeInfo.CustomCommand &&
                    (state.downloadState == Idle || state.videoInfo == null)
            val job =
                scope.launch(start = CoroutineStart.LAZY) {
                    execute(task, state, fetch, coroutineContext.job, runId)
                }
            job.invokeOnCompletion { gate.leave() }
            val running =
                if (fetch) FetchingInfo(job, task.id, runId = runId)
                else Running(job, task.id, runId = runId)
            tasks[task] = state.copy(downloadState = running)
            active++
            job.start()
        }
        return active > 0
    }
}
