package com.junkfood.seal.download

import android.content.Context
import android.os.SystemClock
import com.junkfood.seal.App
import com.junkfood.seal.download.Task.DownloadState
import com.junkfood.seal.download.Task.DownloadState.Canceled
import com.junkfood.seal.download.Task.DownloadState.Completed
import com.junkfood.seal.download.Task.DownloadState.Error
import com.junkfood.seal.download.Task.DownloadState.FetchingInfo
import com.junkfood.seal.download.Task.DownloadState.Idle
import com.junkfood.seal.download.Task.DownloadState.ReadyWithInfo
import com.junkfood.seal.download.Task.DownloadState.Running
import com.junkfood.seal.download.Task.RestartableAction.Download
import com.junkfood.seal.download.Task.RestartableAction.FetchInfo
import com.junkfood.seal.download.Task.TypeInfo
import com.junkfood.seal.util.DownloadEngine
import com.junkfood.seal.util.PreferenceUtil
import com.junkfood.seal.util.PreferenceUtil.getBoolean
import com.junkfood.seal.util.PreferenceUtil.getInt
import com.junkfood.seal.util.QUEUE_LIMIT
import com.junkfood.seal.util.QUEUE_RETRY
import com.junkfood.seal.util.engineGate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent

interface DownloaderV2 {
    val taskStates: StateFlow<Map<Task, Task.State>>

    fun cancel(task: Task): Boolean

    fun cancelRun(runId: String): Boolean = false

    fun restart(task: Task)

    fun refreshLimit() {}

    /** Enqueue a [Task] with an empty [Task.State] */
    fun enqueue(task: Task)

    fun enqueue(task: Task, state: Task.State)

    fun enqueue(taskWithState: TaskFactory.TaskWithState) {
        val (task, state) = taskWithState
        enqueue(task, state)
    }

    fun remove(task: Task): Boolean
}

internal object FakeDownloaderV2 : DownloaderV2 {
    override val taskStates = MutableStateFlow(emptyMap<Task, Task.State>()).asStateFlow()

    override fun cancel(task: Task): Boolean {
        return false
    }

    override fun restart(task: Task) {}

    override fun enqueue(task: Task) {}

    override fun enqueue(task: Task, state: Task.State) {}

    override fun remove(task: Task): Boolean {
        return true
    }
}

internal fun restartState(
    action: Task.RestartableAction,
    type: TypeInfo,
    hasInfo: Boolean,
): DownloadState =
    if (type is TypeInfo.CustomCommand || action == FetchInfo || !hasInfo) Idle else ReadyWithInfo

internal fun DownloadState?.ownedBy(job: Job) =
    this is DownloadState.Cancelable && this.job === job

internal class UpdateInterval(private val millis: Long) {
    private var next = 0L

    fun due(now: Long): Boolean {
        if (now < next) return false
        next = now + millis
        return true
    }
}

/** Mutations and publication are serialized by the downloader lock. */
internal class QueueState {
    val tasks = mutableMapOf<Task, Task.State>()
    private val current = MutableStateFlow(emptyMap<Task, Task.State>())
    val states = current.asStateFlow()

    fun publish() {
        current.value = buildMap(tasks.size) { putAll(tasks) }
    }
}

class DownloaderV2Impl(appContext: Context) : DownloaderV2, KoinComponent {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = QueueState()
    private val taskStateMap = queue.tasks
    override val taskStates = queue.states
    private val notifications = QueueNotifications(AndroidQueueNotifications(appContext)::send)
    private val scheduler = QueueScheduler(scope, engineGate, ::refreshLimit, ::runTask)
    private val retry =
        DownloadRetry({ QUEUE_RETRY.getBoolean() }, { PreferenceUtil.isNetworkAvailableForDownload() })
    private val snapshots =
        QueueSnapshots(PreferenceUtil::decodeTaskListBackup) { PreferenceUtil.encodeTaskListBackup(it) }

    init {
        scope.launch {
            snapshots.run(::restore) { taskStates.value }
        }
    }

    @Synchronized
    private fun restore(tasks: Map<Task, Task.State>) {
        tasks.forEach { (task, state) ->
            if (findExisting(task) == null) taskStateMap[task] = state
        }
        queue.publish()
    }

    override fun enqueue(task: Task) =
        enqueue(task, Task.State(Idle, null, Task.ViewState(url = task.url, title = task.url)))

    private fun findExisting(task: Task): Task? =
        if (task.type is TypeInfo.CustomCommand) {
            taskStateMap.keys.firstOrNull { it.type is TypeInfo.CustomCommand && it.id == task.id }
        } else task.takeIf { it in taskStateMap }

    @Synchronized
    override fun enqueue(task: Task, state: Task.State) {
        val existing = findExisting(task)
        if (existing != null) {
            when (taskStateMap[existing]?.downloadState) {
                is DownloadState.Cancelable, Idle, ReadyWithInfo -> return
                else -> taskStateMap.remove(existing)
            }
        }
        taskStateMap[task] = state
        schedule()
    }

    @Synchronized
    override fun remove(task: Task): Boolean {
        val state = taskStateMap[task] ?: return false
        if (state.downloadState is DownloadState.Cancelable && !cancelRunning(task, state.downloadState)) {
            return false
        }
        taskStateMap.remove(task)
        schedule()
        return true
    }

    private fun cancelRunning(task: Task, active: DownloadState.Cancelable): Boolean {
        if (active.waitingForRetry) active.job.cancel()
        else if (!App.cancelProcess(active.runId, active.job)) return false
        notifications.cancel(task)
        return true
    }

    @Synchronized
    override fun cancelRun(runId: String): Boolean {
        val entry = taskStateMap.entries.singleOrNull {
            (it.value.downloadState as? DownloadState.Cancelable)?.runId == runId
        }
        return entry != null && cancel(entry.key)
    }

    @Synchronized
    override fun cancel(task: Task): Boolean {
        val state = taskStateMap[task] ?: return false
        val canceled = when (val active = state.downloadState) {
            is DownloadState.Cancelable -> {
                if (!cancelRunning(task, active)) return false
                Canceled(active.action, (active as? Running)?.progress)
            }
            Idle -> Canceled(FetchInfo)
            ReadyWithInfo -> Canceled(Download)
            else -> return false
        }
        taskStateMap[task] = state.copy(downloadState = canceled)
        schedule()
        return true
    }

    @Synchronized
    override fun restart(task: Task) {
        val state = taskStateMap[task] ?: return
        val previous = state.downloadState as? DownloadState.Restartable ?: return
        taskStateMap[task] = state.copy(
            downloadState = restartState(previous.action, task.type, state.videoInfo != null),
            commandLog = "",
        )
        schedule()
    }

    @Synchronized
    override fun refreshLimit() = schedule()

    private fun schedule() {
        val active = scheduler.schedule(taskStateMap, QUEUE_LIMIT.getInt())
        queue.publish()
        if (active) App.startService(this)
        else App.stopService(this)
        snapshots.request()
    }

    private suspend fun runTask(
        task: Task,
        state: Task.State,
        fetch: Boolean,
        job: Job,
        runId: String,
    ) {
        val custom = task.type as? TypeInfo.CustomCommand
        val output = if (custom != null) StringBuilder() else null
        val ui = UpdateInterval(150)
        val notifyProgress = notifications.progress(task, state.viewState.title, runId)
        val progress: (Float, Long, String) -> Unit = { percent, _, text ->
            synchronized(this) {
                val current = taskStateMap[task]
                val running = current?.downloadState as? Running
                val now = SystemClock.elapsedRealtime()
                if (running != null && running.ownedBy(job)) {
                    output?.appendLine(text)
                    if (!ui.due(now)) return@synchronized
                    taskStateMap[task] = current.copy(
                        commandLog = output?.toString().orEmpty(),
                        downloadState = running.copy(progress = percent / 100f, progressText = text)
                    )
                    queue.publish()
                    snapshots.progress(now)
                    notifyProgress(now, percent, text)
                }
            }
        }

        suspend fun attempt(): Task.State {
            return when {
                fetch -> {
                    val info = DownloadEngine.fetchVideoInfoFromUrl(
                        url = task.url, playlistIndex = (task.type as? TypeInfo.Playlist)?.index,
                        preferences = task.preferences, taskKey = runId,
                    ).getOrThrow()
                    Task.State(ReadyWithInfo, info, Task.ViewState.fromVideoInfo(info))
                }
                custom != null -> {
                    val response = DownloadEngine.executeCustomCommandTask(
                        task.url, runId, custom.template, task.preferences, progress
                    ).getOrThrow()
                    state.copy(
                        downloadState = Completed(null),
                        commandLog = response.out + "\n" + response.err,
                    )
                }
                else -> {
                    val paths = DownloadEngine.downloadVideo(
                        videoInfo = state.videoInfo, taskId = runId,
                        downloadPreferences = task.preferences, progressCallback = progress,
                    ).getOrThrow()
                    state.copy(downloadState = Completed(paths.firstOrNull()))
                }
            }
        }

        val result =
            retry.run(state, fetch, custom != null, { setRetryWait(task, job, it) }, ::attempt)
        synchronized(this) {
            if (!taskStateMap[task]?.downloadState.ownedBy(job)) return
            val error = result.downloadState as? Error
            taskStateMap[task] = if (output != null && error != null) {
                val cause = error.throwable
                state.copy(
                    downloadState = error,
                    commandLog = output.append(cause.message?.takeIf(String::isNotBlank) ?: cause.toString()).toString(),
                )
            } else result
            schedule()
            notifications.finish(task, state.viewState.title, result.downloadState)
        }
    }

    @Synchronized
    private fun setRetryWait(task: Task, job: Job, waiting: Boolean) {
        val current = taskStateMap[task] ?: throw CancellationException()
        val active = current.downloadState
        if (!active.ownedBy(job)) throw CancellationException()
        val updated = when (active) {
            is FetchingInfo -> active.copy(waitingForRetry = waiting)
            is Running -> active.copy(waitingForRetry = waiting)
            else -> throw CancellationException()
        }
        taskStateMap[task] = current.copy(downloadState = updated)
        queue.publish()
    }
}
