package com.junkfood.seal.download

import com.junkfood.seal.download.Task.DownloadState.Canceled
import com.junkfood.seal.download.Task.DownloadState.Completed
import com.junkfood.seal.download.Task.DownloadState.FetchingInfo
import com.junkfood.seal.download.Task.DownloadState.Idle
import com.junkfood.seal.download.Task.DownloadState.ReadyWithInfo
import com.junkfood.seal.download.Task.DownloadState.Running
import com.junkfood.seal.download.Task.RestartableAction.Download
import com.junkfood.seal.download.Task.RestartableAction.FetchInfo
import kotlinx.coroutines.channels.Channel

internal class QueueSnapshots(
    private val read: () -> Map<Task, Task.State>,
    private val write: (Map<Task, Task.State>) -> Unit,
) {
    private val checkpoints = Channel<Unit>(Channel.CONFLATED)
    private val progressBackup = UpdateInterval(4000)

    fun request() {
        checkpoints.trySend(Unit)
    }

    fun progress(now: Long) {
        if (progressBackup.due(now)) request()
    }

    // Restore before consuming pending writes so startup cannot overwrite the previous queue.
    suspend fun run(restore: (Map<Task, Task.State>) -> Unit, snapshot: () -> Map<Task, Task.State>) {
        restore(
            read().filterValues { it.downloadState !is Completed }.mapValues { (_, state) ->
                val canceled =
                    when (val previous = state.downloadState) {
                        is FetchingInfo, Idle -> Canceled(FetchInfo)
                        is Running -> Canceled(Download, previous.progress)
                        ReadyWithInfo -> Canceled(Download)
                        else -> previous
                    }
                state.copy(downloadState = canceled)
            }
        )
        for (signal in checkpoints) {
            write(snapshot().filterValues { it.downloadState !is Completed })
        }
    }
}
