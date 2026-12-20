package com.junkfood.seal.download

import android.app.PendingIntent
import android.content.Context
import com.junkfood.seal.R
import com.junkfood.seal.download.Task.DownloadState
import com.junkfood.seal.util.FileUtil
import com.junkfood.seal.util.NotificationUtil

internal sealed interface QueueNotice {
    data class Progress(
        val runId: String,
        val percent: Int,
        val text: String,
        val title: String,
        val commandUrl: String?,
    ) : QueueNotice

    data class Failure(val title: String, val messageId: Int, val report: String) : QueueNotice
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
                        classifyFailure(end.throwable.message).messageId,
                        end.throwable.stackTraceToString(),
                    )
                is DownloadState.Completed -> QueueNotice.Finished(title, end.filePath)
                else -> return
            }
        send(task.id.hashCode(), notice)
    }
}

internal class AndroidQueueNotifications(private val appContext: Context) {
    fun send(id: Int, notice: QueueNotice) {
        when (notice) {
            QueueNotice.Cancel -> NotificationUtil.cancelNotification(id)
            is QueueNotice.Finished -> finish(id, notice.title, notice.path)
            is QueueNotice.Failure ->
                NotificationUtil.notifyError(notice.title, notice.messageId, id, notice.report)
            is QueueNotice.Progress ->
                if (notice.commandUrl == null) {
                    NotificationUtil.notifyProgress(
                        notice.title, id, notice.percent, notice.runId, notice.text
                    )
                } else {
                    NotificationUtil.makeNotificationForCustomCommand(
                        id, notice.runId, notice.percent, notice.text, notice.title, notice.commandUrl
                    )
                }
        }
    }

    private fun finish(notificationId: Int, title: String, path: String?) {
        val text =
            appContext.getString(
                if (path == null) R.string.status_completed
                else R.string.download_finish_notification
            )
        FileUtil.createIntentForOpeningFile(path).run {
            NotificationUtil.finishNotification(
                notificationId,
                title = title,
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
