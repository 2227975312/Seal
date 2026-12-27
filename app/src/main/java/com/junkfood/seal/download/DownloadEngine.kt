package com.junkfood.seal.download

import com.junkfood.seal.download.media.VideoInfo
import com.junkfood.seal.download.media.YoutubeDLInfo
import com.junkfood.seal.util.DownloadPreferences
import kotlinx.coroutines.Job

internal typealias DownloadProgress = (Float, Long, String) -> Unit

internal interface DownloadEngine {
    fun cancelProcess(id: String, job: Job): Boolean

    suspend fun getPlaylistOrVideoInfo(
        playlistURL: String,
        taskKey: String,
        downloadPreferences: DownloadPreferences,
    ): Result<YoutubeDLInfo>

    suspend fun fetchVideoInfoFromUrl(
        url: String,
        playlistIndex: Int? = null,
        taskKey: String,
        preferences: DownloadPreferences,
    ): Result<VideoInfo>

    suspend fun downloadVideo(
        task: Task,
        taskId: String,
        videoInfo: VideoInfo?,
        progressCallback: DownloadProgress,
    ): Result<List<String>>

    suspend fun executeCommand(
        task: Task,
        taskId: String,
        template: CommandSpec,
        progressCallback: DownloadProgress,
    ): Result<String>
}

internal class EngineCanceled(cause: Throwable) : Exception(cause)
