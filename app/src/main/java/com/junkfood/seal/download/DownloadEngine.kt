package com.junkfood.seal.download

import com.junkfood.seal.R
import com.junkfood.seal.database.objects.CommandTemplate
import com.junkfood.seal.download.media.PlaylistResult
import com.junkfood.seal.download.media.VideoInfo
import com.junkfood.seal.download.media.YoutubeDLInfo
import com.junkfood.seal.download.request.DownloadFiles
import com.junkfood.seal.download.request.commandRequest
import com.junkfood.seal.download.request.executeMediaRequest
import com.junkfood.seal.download.request.playlistRequest
import com.junkfood.seal.download.request.videoInfoRequest
import com.junkfood.seal.util.DownloadPreferences
import com.junkfood.seal.util.EngineGate
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.serialization.json.Json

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
        template: CommandTemplate,
        progressCallback: DownloadProgress,
    ): Result<String>
}

private val jsonFormat = Json { ignoreUnknownKeys = true }

internal fun decodePlaylistOrVideo(output: String): YoutubeDLInfo {
    val playlist = jsonFormat.decodeFromString<PlaylistResult>(output)
    return if (playlist.type == "playlist") playlist else jsonFormat.decodeFromString<VideoInfo>(output)
}

internal class YtdlpEngine(
    private val files: DownloadFiles,
    private val gate: EngineGate,
    private val awaitInitialization: suspend () -> Unit,
    private val cancel: (String, Job) -> Boolean,
    private val message: (Int) -> String,
    private val probeOutput: (File, Boolean) -> Unit,
    private val finish: suspend (DownloadPreferences, VideoInfo, String, File?) -> Result<List<String>>,
) : DownloadEngine {
    override fun cancelProcess(id: String, job: Job) = cancel(id, job)

    private suspend fun <T> execute(block: suspend () -> T): Result<T> =
        gate.runAfterInitialization(awaitInitialization, block)

    override suspend fun getPlaylistOrVideoInfo(
        playlistURL: String,
        taskKey: String,
        downloadPreferences: DownloadPreferences,
    ): Result<YoutubeDLInfo> =
        execute {
            val request = playlistRequest(playlistURL, downloadPreferences, files)
            decodePlaylistOrVideo(YoutubeDL.execute(request, taskKey).out)
        }

    override suspend fun fetchVideoInfoFromUrl(
        url: String,
        playlistIndex: Int?,
        taskKey: String,
        preferences: DownloadPreferences,
    ): Result<VideoInfo> =
        execute {
            val request = videoInfoRequest(url, preferences, playlistIndex, files)
            jsonFormat.decodeFromString<VideoInfo>(YoutubeDL.execute(request, taskKey).out)
        }

    override suspend fun downloadVideo(
        task: Task,
        taskId: String,
        videoInfo: VideoInfo?,
        progressCallback: DownloadProgress,
    ): Result<List<String>> {
        if (videoInfo == null) return Result.failure(Throwable(message(R.string.fetch_info_error_msg)))
        val downloadPreferences = task.preferences
        return execute {
            val resultFile =
                if (downloadPreferences.outputContainer != null && !downloadPreferences.splitByChapter)
                    File.createTempFile("media-", ".txt", files.cache)
                else null
            try {
                val directory = executeMediaRequest(videoInfo, downloadPreferences, files, message) { request ->
                    if (resultFile != null) {
                        request.addCommands(
                            listOf("--print-to-file", "after_move:filepath", resultFile.absolutePath)
                        )
                    }
                    try {
                        YoutubeDL.getInstance().execute(request, taskId, progressCallback)
                    } catch (e: YoutubeDLException) {
                        // SponsorBlock can fail after yt-dlp has already written the media.
                        if (!downloadPreferences.sponsorBlock ||
                            e.message?.contains("Unable to communicate with SponsorBlock API") != true
                        ) throw e
                    }
                }
                val output = resultFile?.readText()?.trimEnd('\r', '\n')?.takeIf { it.isNotEmpty() }
                    ?.let { File(it) }?.takeIf { it.isFile }?.also {
                        probeOutput(it, downloadPreferences.extractAudio)
                    }
                finish(downloadPreferences, videoInfo, directory, output).getOrThrow()
            } finally {
                resultFile?.delete()
            }
        }
    }

    override suspend fun executeCommand(
        task: Task,
        taskId: String,
        template: CommandTemplate,
        progressCallback: DownloadProgress,
    ): Result<String> =
        execute {
            val config = File.createTempFile("command-", ".txt", files.cache)
            try {
                config.writeText(template.template)
                val request = commandRequest(task.url, task.preferences, config.absolutePath, files)
                val response = YoutubeDL.getInstance().execute(request, taskId, progressCallback)
                response.out + "\n" + response.err
            } finally {
                config.delete()
            }
        }
}
