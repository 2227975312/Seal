package com.junkfood.seal.download

import com.junkfood.seal.util.DownloadEngine
import com.junkfood.seal.util.engineGate
import java.util.UUID
import android.app.PendingIntent
import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshots.SnapshotStateMap
import com.junkfood.seal.App
import com.junkfood.seal.R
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
import com.junkfood.seal.util.FileUtil
import com.junkfood.seal.util.NotificationUtil
import com.junkfood.seal.util.PreferenceUtil
import com.yausername.youtubedl_android.YoutubeDL
import kotlin.collections.component1
import kotlin.collections.component2
import kotlin.collections.set
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import com.junkfood.seal.util.PreferenceUtil.getBoolean
import com.junkfood.seal.util.PreferenceUtil.getInt
import com.junkfood.seal.util.QUEUE_LIMIT
import com.junkfood.seal.util.QUEUE_RETRY
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent


internal fun queueLimit(value: Int) = value.coerceIn(1, 5)

interface DownloaderV2 {
    fun getTaskStateMap(): SnapshotStateMap<Task, Task.State>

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
    override fun getTaskStateMap(): SnapshotStateMap<Task, Task.State> {
        return mutableStateMapOf()
    }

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

class DownloaderV2Impl(private val appContext: Context) : DownloaderV2, KoinComponent {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val taskStateMap = mutableStateMapOf<Task, Task.State>()
    private val checkpoints = Channel<Unit>(Channel.CONFLATED)
    private val progressBackup = UpdateInterval(4000)

    init {
        scope.launch {
            enqueueFromBackup()
            for (signal in checkpoints) {
                val snapshot = synchronized(this@DownloaderV2Impl) { taskStateMap.toMap() }
                PreferenceUtil.encodeTaskListBackup(snapshot.filterValues { it.downloadState !is Completed })
            }
        }
    }

    private fun enqueueFromBackup() {
        val taskList =
            PreferenceUtil.decodeTaskListBackup()
                .filter { it.value.downloadState !is Completed }
                .mapValues { (_, state) ->
                    val preState = state.downloadState
                    val downloadState =
                        when (preState) {
                            is FetchingInfo,
                            Idle -> {
                                Canceled(action = FetchInfo)
                            }
                            is Running -> {
                                Canceled(action = Download, progress = preState.progress)
                            }

                            ReadyWithInfo -> {
                                Canceled(action = Download, progress = null)
                            }
                            else -> {
                                preState
                            }
                        }
                    state.copy(downloadState = downloadState)
                }
        synchronized(this) {
            taskList.forEach { (task, state) ->
                if (findExisting(task) == null) taskStateMap[task] = state
            }
        }
    }

    override fun getTaskStateMap() = taskStateMap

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
        NotificationUtil.cancelNotification(task.notificationId)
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

    private val Task.notificationId: Int get() = id.hashCode()

    @Synchronized
    override fun refreshLimit() = schedule()

    private var waitingForUpdate = false

    // Called under the queue lock only on lifecycle transitions, never on progress.
    private fun schedule() {
        var active = taskStateMap.values.count { it.downloadState is DownloadState.Cancelable }
        val limit = queueLimit(QUEUE_LIMIT.getInt())
        while (active < limit) {
            val (task, state) = taskStateMap.entries
                .filter { it.value.downloadState == ReadyWithInfo || it.value.downloadState == Idle }
                .minWithOrNull(compareBy({ it.value.downloadState }, { it.key.timeCreated })) ?: break
            // Reserve the engine through retries, including the gap between fetch and download.
            if (!engineGate.tryEnter()) {
                if (!waitingForUpdate) {
                    waitingForUpdate = true
                    scope.launch {
                        engineGate.awaitAvailable()
                        synchronized(this@DownloaderV2Impl) {
                            waitingForUpdate = false
                            schedule()
                        }
                    }
                }
                break
            }
            val runId = UUID.randomUUID().toString()
            val fetch = task.type !is TypeInfo.CustomCommand &&
                (state.downloadState == Idle || state.videoInfo == null)
            val job = scope.launch(start = CoroutineStart.LAZY) {
                runTask(task, state, fetch, coroutineContext.job, runId)
            }
            job.invokeOnCompletion { engineGate.leave() }
            val running =
                if (fetch) FetchingInfo(job, task.id, runId = runId)
                else Running(job, task.id, runId = runId)
            taskStateMap[task] = state.copy(downloadState = running)
            active++
            job.start()
        }
        if (active > 0) App.startService(this) else App.stopService(this)
        checkpoints.trySend(Unit)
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
        val notification = UpdateInterval(750)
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
                    if (progressBackup.due(now)) checkpoints.trySend(Unit)
                    if (notification.due(now)) {
                        if (custom == null) {
                            NotificationUtil.notifyProgress(
                                notificationId = task.notificationId, progress = percent.toInt(),
                                text = text, title = state.viewState.title, taskId = runId,
                            )
                        } else {
                            NotificationUtil.makeNotificationForCustomCommand(
                                notificationId = task.notificationId, taskId = runId,
                                progress = percent.toInt(), templateName = custom.template.name,
                                taskUrl = task.url, text = text,
                            )
                        }
                    }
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

        suspend fun runWithRetry(): Task.State {
            val action = if (fetch) FetchInfo else Download
            var retries = 0
            while (true) {
                try {
                    return attempt()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: YoutubeDL.CanceledException) {
                    return state.copy(downloadState = Canceled(action))
                } catch (e: Exception) {
                    val wait = if (custom == null && QUEUE_RETRY.getBoolean()) {
                        retryDelayMillis(e.message, retries)
                    } else null
                    if (wait == null) return state.copy(downloadState = Error(e, action))
                    retries++
                    setRetryWait(task, job, true)
                    delay(wait)
                    if (!QUEUE_RETRY.getBoolean() || !PreferenceUtil.isNetworkAvailableForDownload()) {
                        return state.copy(downloadState = Error(e, action))
                    }
                    setRetryWait(task, job, false)
                }
            }
        }

        val result = runWithRetry()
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
            when (val end = result.downloadState) {
                is Error -> NotificationUtil.notifyError(
                    title = state.viewState.title,
                    textId = classifyFailure(end.throwable.message).messageId,
                    notificationId = task.notificationId,
                    report = end.throwable.stackTraceToString(),
                )
                is Completed -> task.finish(state.viewState, end.filePath)
                else -> Unit
            }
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
    }

    private fun Task.finish(viewState: Task.ViewState, path: String?) {
        val text =
            appContext.getString(
                if (path == null) R.string.status_completed
                else R.string.download_finish_notification
            )
        FileUtil.createIntentForOpeningFile(path).run {
            NotificationUtil.finishNotification(
                notificationId,
                title = viewState.title,
                text = text,
                intent =
                    if (this != null)
                        PendingIntent.getActivity(
                            appContext,
                            0,
                            this,
                            PendingIntent.FLAG_IMMUTABLE,
                        )
                    else null,
            )
        }
    }
}
