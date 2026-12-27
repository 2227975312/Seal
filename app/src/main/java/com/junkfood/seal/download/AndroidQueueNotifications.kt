package com.junkfood.seal.download

import android.app.PendingIntent
import android.content.Context
import com.junkfood.seal.R
import com.junkfood.seal.util.FileUtil
import com.junkfood.seal.util.NotificationUtil

internal val DownloadFailure.messageId: Int
    get() =
        when (this) {
            DownloadFailure.STORAGE -> R.string.failure_storage
            DownloadFailure.PERMISSION -> R.string.failure_permission
            DownloadFailure.LOGIN -> R.string.failure_login
            DownloadFailure.FORMAT -> R.string.failure_format
            DownloadFailure.RATE_LIMIT -> R.string.failure_rate_limit
            DownloadFailure.ACCESS -> R.string.failure_access
            DownloadFailure.UNAVAILABLE -> R.string.failure_unavailable
            DownloadFailure.NETWORK -> R.string.failure_network
            DownloadFailure.PROCESSING -> R.string.failure_processing
            DownloadFailure.UNKNOWN -> R.string.failure_unknown
        }

internal class AndroidQueueNotifications(private val appContext: Context) {
    fun send(id: Int, notice: QueueNotice) {
        when (notice) {
            QueueNotice.Cancel -> NotificationUtil.cancelNotification(id)
            is QueueNotice.Finished -> finish(id, notice.title, notice.path)
            is QueueNotice.Failure ->
                NotificationUtil.notifyError(notice.title, notice.failure.messageId, id, notice.report)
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
