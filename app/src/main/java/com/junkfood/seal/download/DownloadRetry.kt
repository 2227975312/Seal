package com.junkfood.seal.download

import com.junkfood.seal.download.Task.DownloadState.Canceled
import com.junkfood.seal.download.Task.DownloadState.Error
import com.junkfood.seal.download.Task.RestartableAction.Download
import com.junkfood.seal.download.Task.RestartableAction.FetchInfo
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

internal class DownloadRetry(
    private val enabled: () -> Boolean,
    private val online: () -> Boolean,
    private val pause: suspend (Long) -> Unit = { delay(it) },
) {
    suspend fun run(
        state: Task.State,
        fetch: Boolean,
        command: Boolean,
        waiting: (Boolean) -> Unit,
        attempt: suspend () -> Task.State,
    ): Task.State {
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
                val wait = if (!command && enabled()) retryDelayMillis(e.message, retries) else null
                if (wait == null) return state.copy(downloadState = Error(e, action))
                retries++
                waiting(true)
                pause(wait)
                if (!enabled() || !online()) return state.copy(downloadState = Error(e, action))
                waiting(false)
            }
        }
    }
}
