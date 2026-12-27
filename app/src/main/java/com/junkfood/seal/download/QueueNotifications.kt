package com.junkfood.seal.download

import com.junkfood.seal.download.Task.DownloadState

internal sealed interface QueueNotice {
    data class Progress(
        val runId: String,
        val percent: Int,
        val text: String,
        val title: String,
        val commandUrl: String?,
    ) : QueueNotice

    data class Failure(val title: String, val failure: DownloadFailure, val report: String) : QueueNotice
    data class Finished(val title: String, val path: String?) : QueueNotice
    data object Cancel : QueueNotice
}

internal class QueueNotifications(private val send: (Int, QueueNotice) -> Unit) {
    fun cancel(task: Task) = send(task.id.hashCode(), QueueNotice.Cancel)

    fun progress(task: Task, title: String, runId: String): (Long, Float, String) -> Unit {
        val interval = UpdateInterval(750)
        val command = task.type as? Task.TypeInfo.CustomCommand
        return { now, percent, text ->
            if (interval.due(now)) {
                send(
                    task.id.hashCode(),
                    QueueNotice.Progress(
                        runId,
                        percent.toInt(),
                        text,
                        command?.template?.name ?: title,
                        task.url.takeIf { command != null },
                    ),
                )
            }
        }
    }

    fun finish(task: Task, title: String, end: DownloadState) {
        val notice =
            when (end) {
                is DownloadState.Error ->
                    QueueNotice.Failure(
                        title,
                        classifyFailure(end.throwable.message),
                        end.throwable.stackTraceToString(),
                    )
                is DownloadState.Completed -> QueueNotice.Finished(title, end.filePath)
                else -> return
            }
        send(task.id.hashCode(), notice)
    }
}
