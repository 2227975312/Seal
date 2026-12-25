package com.junkfood.seal.util

import androidx.annotation.CheckResult
import com.junkfood.seal.App
import com.junkfood.seal.App.Companion.context
import com.junkfood.seal.R
import com.junkfood.seal.database.objects.CommandTemplate
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.YoutubeDLResponse
import kotlinx.serialization.json.Json

internal object DownloadEngine {
    private val jsonFormat = Json { ignoreUnknownKeys = true }

    @CheckResult
    suspend fun getPlaylistOrVideoInfo(
        playlistURL: String,
        taskKey: String = playlistURL,
        downloadPreferences: DownloadPreferences = DownloadPreferences.createFromPreferences(),
    ): Result<YoutubeDLInfo> =
        App.runAfterInitialization {
            val request = metadataRequest(playlistURL, downloadPreferences).apply {
                addOption("--flat-playlist")
                addOption("--dump-single-json")
            }
            decodePlaylistOrVideo(YoutubeDL.execute(request, taskKey).out)
        }

    internal fun decodePlaylistOrVideo(output: String): YoutubeDLInfo {
        val playlist = jsonFormat.decodeFromString<PlaylistResult>(output)
        return if (playlist.type == "playlist") playlist else jsonFormat.decodeFromString<VideoInfo>(output)
    }

    @CheckResult
    suspend fun fetchVideoInfoFromUrl(
        url: String,
        playlistIndex: Int? = null,
        taskKey: String? = null,
        preferences: DownloadPreferences = DownloadPreferences.createFromPreferences(),
    ): Result<VideoInfo> =
        App.runAfterInitialization {
            val request = metadataRequest(url, preferences).apply {
                addAutoSubtitleOptions(preferences)
                if (playlistIndex != null) {
                    addOption("--playlist-items", playlistIndex)
                    addOption("--dump-json")
                } else {
                    addOption("--dump-single-json")
                }
                addOption("--no-playlist")
            }
            jsonFormat.decodeFromString<VideoInfo>(YoutubeDL.execute(request, taskKey).out)
        }

    @CheckResult
    suspend fun downloadVideo(
        videoInfo: VideoInfo? = null,
        playlistUrl: String = "",
        playlistItem: Int = 0,
        taskId: String,
        downloadPreferences: DownloadPreferences,
        progressCallback: ((Float, Long, String) -> Unit)?,
    ): Result<List<String>> {
        if (videoInfo == null)
            return Result.failure(Throwable(context.getString(R.string.fetch_info_error_msg)))

        return App.runAfterInitialization {
            val media = buildMediaRequest(videoInfo, playlistUrl, playlistItem, downloadPreferences)
            val resultFile = if (downloadPreferences.outputContainer != null && !downloadPreferences.splitByChapter)
                java.io.File.createTempFile("media-", ".txt", context.cacheDir)
            else null
            val output = try {
                if (resultFile != null) {
                    media.request.addCommands(listOf("--print-to-file", "after_move:filepath", resultFile.absolutePath))
                }
                YoutubeDL.getInstance().execute(media.request, taskId, progressCallback)
                resultFile?.readText()?.trimEnd('\r', '\n')?.takeIf { it.isNotEmpty() }
                    ?.let { java.io.File(it) }?.takeIf { it.isFile }?.also {
                        probeOutput(it, downloadPreferences.extractAudio)
                    }
            } catch (e: YoutubeDLException) {
                // SponsorBlock can fail after yt-dlp has already written the media.
                if (!downloadPreferences.sponsorBlock ||
                    e.message?.contains("Unable to communicate with SponsorBlock API") != true
                ) throw e
                null
            } finally {
                resultFile?.delete()
            }
            onFinishDownloading(downloadPreferences, videoInfo, media.directory, downloadPreferences.sdcardUri, output)
                .getOrThrow()
        }
    }

    @CheckResult
    suspend fun executeCustomCommandTask(
        urlString: String,
        taskId: String,
        template: CommandTemplate,
        preferences: DownloadPreferences,
        progressCallback: ((Float, Long, String) -> Unit),
    ): Result<YoutubeDLResponse> {
        return App.runAfterInitialization {
            val config = java.io.File.createTempFile("command-", ".txt", context.cacheDir)
            try {
                val urlList = urlString.split(Regex("[\n ]")).filter { it.isNotBlank() }

                val request =
                    with(preferences) {
                        YoutubeDLRequest(urlList).apply {
                            commandDirectory.takeIf { it.isNotEmpty() }?.let { addOption("-P", it) }
                            addOption("--newline")
                            if (aria2c) {
                                enableAria2c()
                            }
                            if (useDownloadArchive) {
                                useDownloadArchive()
                            }
                            if (restrictFilenames) {
                                addOption("--restrict-filenames")
                            }
                            addOption(
                                "--config-locations",
                                FileUtil.writeContentToFile(template.template, config)
                                    .absolutePath,
                            )
                            if (cookies) {
                                enableCookies(userAgentString)
                            }
                        }
                    }

                YoutubeDL.getInstance().execute(request, taskId, progressCallback)
            } finally {
                config.delete()
            }
        }
    }
}
