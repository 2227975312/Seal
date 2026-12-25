package com.junkfood.seal.util

import com.junkfood.seal.App
import com.junkfood.seal.App.Companion.audioDownloadDir
import com.junkfood.seal.App.Companion.context
import com.junkfood.seal.App.Companion.videoDownloadDir
import com.junkfood.seal.R
import com.junkfood.seal.util.FileUtil.getArchiveFile
import com.junkfood.seal.util.FileUtil.getExternalTempDir
import com.junkfood.seal.util.FileUtil.getSdcardTempDir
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
): MediaRequest = with(downloadPreferences) {
    val url =
        playlistUrl.ifEmpty {
            videoInfo.originalUrl
                ?: videoInfo.webpageUrl
                ?: throw YoutubeDLException(context.getString(R.string.fetch_info_error_msg))
        }
    val request = YoutubeDLRequest(url)
    val pathBuilder = StringBuilder()
    val outputBuilder = StringBuilder()

    request.apply {
        addOption("--no-mtime")
        applySourceOptions(downloadPreferences)
        if (debug) {
            addOption("-v")
        }
        if (useDownloadArchive) {
            val archiveFile = context.getArchiveFile()
            val entry = "${videoInfo.extractor} ${videoInfo.id}"
            if (archiveFile.useLines { lines -> lines.containsArchiveEntry(entry) }) {
                throw YoutubeDLException(context.getString(R.string.download_archive_error))
            } else {
                useDownloadArchive()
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

        if (extractAudio || (formatIdString.isEmpty() && videoInfo.vcodec == "none")) {
            if (privateDirectory) pathBuilder.append(App.privateDownloadDir)
            else pathBuilder.append(audioDownloadDir)
            addOptionsForAudioDownloads(
                id = videoInfo.id,
                preferences = downloadPreferences,
                playlistUrl = playlistUrl,
            )
        } else {
            if (privateDirectory) pathBuilder.append(App.privateDownloadDir)
            else pathBuilder.append(videoDownloadDir)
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
            addOption("-P", context.getSdcardTempDir(videoInfo.id).absolutePath)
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
            val root = getExternalTempDir()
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
