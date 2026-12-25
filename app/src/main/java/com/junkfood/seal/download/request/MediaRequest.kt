package com.junkfood.seal.download.request

import com.junkfood.seal.R
import com.junkfood.seal.download.media.VideoInfo
import com.junkfood.seal.util.DownloadPreferences
import com.junkfood.seal.util.isNumberInRange
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.util.Locale

const val BASENAME = "%(title).200B"

const val EXTENSION = ".%(ext)s"

private const val ID = "[%(id)s]"

private const val CLIP_TIMESTAMP = "%(section_start)d-%(section_end)d"

const val OUTPUT_TEMPLATE_DEFAULT = BASENAME + EXTENSION

const val OUTPUT_TEMPLATE_ID = "$BASENAME $ID$EXTENSION"

private const val OUTPUT_TEMPLATE_CLIPS = "$BASENAME [$CLIP_TIMESTAMP]$EXTENSION"

private const val OUTPUT_TEMPLATE_CHAPTERS =
    "chapter:$BASENAME/%(section_number)d - %(section_title).200B$EXTENSION"

private const val OUTPUT_TEMPLATE_SPLIT = "$BASENAME/$OUTPUT_TEMPLATE_DEFAULT"

private const val PLAYLIST_TITLE_SUBDIRECTORY_PREFIX = "%(playlist)s/"

internal fun Sequence<String>.containsArchiveEntry(entry: String): Boolean =
    any { it.trim() == entry }

internal data class MediaRequest(val request: YoutubeDLRequest, val directory: String)

internal fun buildMediaRequest(
    videoInfo: VideoInfo,
    playlistUrl: String,
    playlistItem: Int,
    downloadPreferences: DownloadPreferences,
    files: DownloadFiles,
    message: (Int) -> String,
): MediaRequest = with(downloadPreferences) {
    val url =
        playlistUrl.ifEmpty {
            videoInfo.originalUrl
                ?: videoInfo.webpageUrl
                ?: throw YoutubeDLException(message(R.string.fetch_info_error_msg))
        }
    val request = YoutubeDLRequest(url)
    val pathBuilder = StringBuilder()
    val outputBuilder = StringBuilder()

    request.apply {
        addOption("--no-mtime")
        applySourceOptions(downloadPreferences, files)
        if (debug) {
            addOption("-v")
        }
        if (useDownloadArchive) {
            val archiveFile = files.archive
            val entry = "${videoInfo.extractor} ${videoInfo.id}"
            if (archiveFile.useLines { lines -> lines.containsArchiveEntry(entry) }) {
                throw YoutubeDLException(message(R.string.download_archive_error))
            } else {
                useDownloadArchive(files)
            }
        }

        if (rateLimit && maxDownloadRate.isNumberInRange(1, 1000000)) {
            addOption("-r", "${maxDownloadRate}K")
        }

        if (playlistItem != 0 && downloadPlaylist) {
            addOption("--playlist-items", playlistItem)
            if (subdirectoryPlaylistTitle && !videoInfo.playlist.isNullOrEmpty()) {
                outputBuilder.append(PLAYLIST_TITLE_SUBDIRECTORY_PREFIX)
            }
        } else {
            addOption("--no-playlist")
        }

        if (aria2c) {
            enableAria2c()
        } else if (concurrentFragments > 1) {
            addOption("--concurrent-fragments", concurrentFragments)
        }

        val audio = extractAudio || (formatIdString.isEmpty() && videoInfo.vcodec == "none")
        pathBuilder.append(files.directory(audio, privateDirectory))
        if (audio) {
            addOptionsForAudioDownloads(
                id = videoInfo.id,
                preferences = downloadPreferences,
                playlistUrl = playlistUrl,
                files = files,
            )
        } else {
            addOptionsForVideoDownloads(downloadPreferences)
        }
        if (sponsorBlock) {
            addOption("--sponsorblock-remove", sponsorBlockCategory)
        }

        if (createThumbnail) {
            addOption("--write-thumbnail")
            addOption("--convert-thumbnails", "png")
        }
        if (subdirectoryExtractor) {
            pathBuilder.append("/${videoInfo.extractorKey}")
        }

        if (sdcard) {
            addOption("-P", files.sdcardTemp(videoInfo.id).absolutePath)
        } else {
            addOption("-P", pathBuilder.toString())
        }

        videoClips.forEach {
            addOption(
                "--download-sections",
                "*%d-%d".format(locale = Locale.US, it.start, it.end),
            )
        }
        if (newTitle.isNotEmpty()) {
            addCommands(listOf("--replace-in-metadata", "title", ".+", newTitle))
        }
        if (!sdcard) {
            val root = files.temp
            val temp = if (outputContainer == null) root else
                root.resolve("task-" + (url to downloadPreferences).hashCode().toUInt().toString(16))
            addOption("-P", "temp:$temp")
        }

        if (splitByChapter) {
            addOption("-o", OUTPUT_TEMPLATE_CHAPTERS)
            addOption("--split-chapters")
        }

        val output =
            if (splitByChapter) {
                OUTPUT_TEMPLATE_SPLIT
            } else if (videoClips.isEmpty()) {
                outputTemplate
            } else {
                OUTPUT_TEMPLATE_CLIPS
            }

        addOption("-o", outputBuilder.append(output).toString())
    }
    MediaRequest(request, pathBuilder.toString())
}
