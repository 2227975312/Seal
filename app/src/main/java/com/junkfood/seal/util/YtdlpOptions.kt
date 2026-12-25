package com.junkfood.seal.util

import com.junkfood.seal.App.Companion.context
import com.junkfood.seal.util.FileUtil.getArchiveFile
import com.junkfood.seal.util.FileUtil.getConfigFile
import com.junkfood.seal.util.FileUtil.getCookiesFile
import com.yausername.youtubedl_android.YoutubeDLRequest

private const val CROP_ARTWORK_COMMAND =
    """--ppa "ffmpeg: -c:v mjpeg -vf crop=\"'if(gt(ih,iw),iw,ih)':'if(gt(iw,ih),ih,iw)'\"""""

internal fun YoutubeDLRequest.enableCookies(userAgentString: String): YoutubeDLRequest =
    this.addOption("--cookies", context.getCookiesFile().absolutePath).apply {
        if (userAgentString.isNotEmpty()) {
            addOption("--add-header", "User-Agent:$userAgentString")
        }
    }

private fun YoutubeDLRequest.enableProxy(proxyUrl: String): YoutubeDLRequest =
    this.addOption("--proxy", proxyUrl)

internal fun YoutubeDLRequest.useDownloadArchive(): YoutubeDLRequest =
    this.addOption("--download-archive", context.getArchiveFile().absolutePath)

internal fun YoutubeDLRequest.enableAria2c(): YoutubeDLRequest =
    this.addOption("--downloader", "libaria2c.so")

internal fun YoutubeDLRequest.addAutoSubtitleOptions(preferences: DownloadPreferences) {
    if (!preferences.autoSubtitle) return
    addOption("--write-auto-subs")
    if (!preferences.autoTranslatedSubtitles) {
        addOption("--extractor-args", "youtube:skip=translated_subs")
    }
}

private fun YoutubeDLRequest.addSubtitleOptions(preferences: DownloadPreferences, video: Boolean) {
    with(preferences) {
        if (!downloadSubtitle) return
        addAutoSubtitleOptions(preferences)
        if (subtitleLanguage.isNotEmpty()) addOption("--sub-langs", subtitleLanguage)
        val embed = video && embedSubtitle
        if (embed) addOption("--embed-subs")
        if (!embed || keepSubtitle) addOption("--write-subs")
        val format = when (convertSubtitle) {
            CONVERT_ASS -> "ass"
            CONVERT_SRT -> "srt"
            CONVERT_VTT -> "vtt"
            CONVERT_LRC -> "lrc"
            else -> return
        }
        addOption("--convert-subs", format)
    }
}

internal fun YoutubeDLRequest.addOptionsForVideoDownloads(
    downloadPreferences: DownloadPreferences
): YoutubeDLRequest =
    this.apply {
        downloadPreferences.run {
            if (outputContainer == null || embedMetadata) addOption("--add-metadata")
            addOption("--no-embed-info-json")
            if (formatIdString.isNotEmpty()) {
                addOption("-f", formatIdString)
                if (mergeAudioStream) {
                    addOption("--audio-multistreams")
                }
            } else {
                applyFormatSorter(this, toFormatSorter())
            }
            addSubtitleOptions(downloadPreferences, video = true)
            (outputContainer ?: "mkv".takeIf { mergeToMkv })?.let {
                addOption("--remux-video", it)
                addOption("--merge-output-format", it)
            }
            if (embedThumbnail) {
                addOption("--embed-thumbnail")
            }
            if (videoClips.isEmpty() || outputContainer != null) {
                addOption(if (embedChapters) "--embed-chapters" else "--no-embed-chapters")
            }
        }
    }

internal fun YoutubeDLRequest.addOptionsForAudioDownloads(
    id: String,
    preferences: DownloadPreferences,
    playlistUrl: String,
): YoutubeDLRequest =
    this.apply {
        with(preferences) {
            // ExtractAudio skips common extensions (including M4A with a FLAC stream).
            // Selected audio-only streams need a stream copy before metadata processing.
            if (outputContainer != null) {
                addOption("--remux-video", outputContainer)
                if (mergeAudioStream) addOption("--merge-output-format", "mkv")
                addOption("--postprocessor-args", "VideoRemuxer+ffmpeg_o:-vn -sn")
                addOption(if (embedChapters) "--embed-chapters" else "--no-embed-chapters")
                addOption("--no-embed-info-json")
            } else {
                addOption("-x")
            }
            addSubtitleOptions(preferences, video = false)
            if (formatIdString.isNotEmpty()) {
                addOption("-f", formatIdString)
                if (mergeAudioStream) {
                    addOption("--audio-multistreams")
                }
            } else if (convertAudio) {
                when (audioConvertFormat) {
                    CONVERT_MP3 -> {
                        addOption("--audio-format", "mp3")
                    }

                    CONVERT_M4A -> {
                        addOption("--audio-format", "m4a")
                    }
                }
            } else {
                applyFormatSorter(preferences, toAudioFormatSorter())
            }

            if (embedMetadata) addOption("--embed-metadata")
            val artwork = if (outputContainer == null) embedMetadata else embedThumbnail
            if (artwork) {
                addOption("--embed-thumbnail")
                if (!createThumbnail) addOption("--convert-thumbnails", "jpg")

                if (cropArtwork) {
                    val configFile = context.getConfigFile(id)
                    FileUtil.writeContentToFile(CROP_ARTWORK_COMMAND, configFile)
                    addOption("--config", configFile.absolutePath)
                }
            }
            addOption("--parse-metadata", "%(release_year,upload_date)s:%(meta_date)s")

            if (playlistUrl.isNotEmpty()) {
                addOption("--parse-metadata", "%(album,playlist,title)s:%(meta_album)s")
                addOption("--parse-metadata", "%(track_number,playlist_index)d:%(meta_track)s")
            } else {
                addOption("--parse-metadata", "%(album,title)s:%(meta_album)s")
            }
        }
    }

internal fun YoutubeDLRequest.applySourceOptions(preferences: DownloadPreferences) {
    with(preferences) {
        if (cookies) enableCookies(userAgentString)
        if (restrictFilenames) addOption("--restrict-filenames")
        if (proxy) enableProxy(proxyUrl)
        if (forceIpv4) addOption("-4")
    }
}

internal fun metadataRequest(url: String, preferences: DownloadPreferences): YoutubeDLRequest =
    YoutubeDLRequest(url).apply {
        applySourceOptions(preferences)
        addOption("-o", BASENAME)
        if (preferences.extractAudio) addOption("-x")
        applyFormatSorter(preferences, preferences.toFormatSorter())
        addOption("-R", "1")
        addOption("--socket-timeout", "5")
    }
