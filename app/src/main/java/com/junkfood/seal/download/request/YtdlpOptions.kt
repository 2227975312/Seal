package com.junkfood.seal.download.request

import com.junkfood.seal.download.format.selectedSorter
import com.junkfood.seal.util.CONVERT_ASS
import com.junkfood.seal.util.CONVERT_LRC
import com.junkfood.seal.util.CONVERT_M4A
import com.junkfood.seal.util.CONVERT_MP3
import com.junkfood.seal.util.CONVERT_SRT
import com.junkfood.seal.util.CONVERT_VTT
import com.junkfood.seal.util.DownloadPreferences
import com.yausername.youtubedl_android.YoutubeDLRequest

private const val CROP_ARTWORK_COMMAND =
    """--ppa "ffmpeg: -c:v mjpeg -vf crop=\"'if(gt(ih,iw),iw,ih)':'if(gt(iw,ih),ih,iw)'\"""""

internal fun YoutubeDLRequest.enableCookies(userAgentString: String, files: DownloadFiles): YoutubeDLRequest =
    this.addOption("--cookies", files.cookies.absolutePath).apply {
        if (userAgentString.isNotEmpty()) {
            addOption("--add-header", "User-Agent:$userAgentString")
        }
    }

private fun YoutubeDLRequest.enableProxy(proxyUrl: String): YoutubeDLRequest =
    this.addOption("--proxy", proxyUrl)

internal fun YoutubeDLRequest.useDownloadArchive(files: DownloadFiles): YoutubeDLRequest =
    this.addOption("--download-archive", files.archive.absolutePath)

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
            addOption("--add-metadata")
            addOption("--no-embed-info-json")
            if (formatIdString.isNotEmpty()) {
                addOption("-f", formatIdString)
                if (mergeAudioStream) {
                    addOption("--audio-multistreams")
                }
            } else {
                applyFormatSorter(selectedSorter())
            }
            addSubtitleOptions(downloadPreferences, video = true)
            if (mergeToMkv) {
                addOption("--remux-video", "mkv")
                addOption("--merge-output-format", "mkv")
            }
            if (embedThumbnail) {
                addOption("--embed-thumbnail")
            }
            if (videoClips.isEmpty()) addOption("--embed-chapters")
        }
    }

internal fun YoutubeDLRequest.addOptionsForAudioDownloads(
    id: String,
    preferences: DownloadPreferences,
    playlistUrl: String,
    files: DownloadFiles,
): YoutubeDLRequest =
    this.apply {
        with(preferences) {
            addOption("-x")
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
                applyFormatSorter(selectedSorter(audioOnly = true))
            }

            if (embedMetadata) {
                addOption("--embed-metadata")
                addOption("--embed-thumbnail")
                addOption("--convert-thumbnails", "jpg")

                if (cropArtwork) {
                    val configFile = files.config(id)
                    configFile.writeText(CROP_ARTWORK_COMMAND)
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

internal fun YoutubeDLRequest.applySourceOptions(preferences: DownloadPreferences, files: DownloadFiles) {
    with(preferences) {
        if (cookies) enableCookies(userAgentString, files)
        if (restrictFilenames) addOption("--restrict-filenames")
        if (proxy) enableProxy(proxyUrl)
        if (forceIpv4) addOption("-4")
    }
}

private fun metadataRequest(
    url: String,
    preferences: DownloadPreferences,
    files: DownloadFiles,
): YoutubeDLRequest =
    YoutubeDLRequest(url).apply {
        applySourceOptions(preferences, files)
        addOption("-o", BASENAME)
        if (preferences.extractAudio) addOption("-x")
        applyFormatSorter(preferences.selectedSorter())
        addOption("-R", "1")
        addOption("--socket-timeout", "5")
    }

internal fun playlistRequest(
    url: String,
    preferences: DownloadPreferences,
    files: DownloadFiles,
): YoutubeDLRequest =
    metadataRequest(url, preferences, files).apply {
        addOption("--flat-playlist")
        addOption("--dump-single-json")
    }

internal fun videoInfoRequest(
    url: String,
    preferences: DownloadPreferences,
    playlistIndex: Int?,
    files: DownloadFiles,
): YoutubeDLRequest =
    metadataRequest(url, preferences, files).apply {
        addAutoSubtitleOptions(preferences)
        if (playlistIndex != null) {
            addOption("--playlist-items", playlistIndex)
            addOption("--dump-json")
        } else {
            addOption("--dump-single-json")
        }
        addOption("--no-playlist")
    }

internal fun commandRequest(
    urlString: String,
    preferences: DownloadPreferences,
    configPath: String,
    files: DownloadFiles,
): YoutubeDLRequest = with(preferences) {
    val urls = urlString.split(Regex("[\n ]")).filter { it.isNotBlank() }
    YoutubeDLRequest(urls).apply {
        if (commandDirectory.isNotEmpty()) addOption("-P", commandDirectory)
        addOption("--newline")
        if (aria2c) enableAria2c()
        if (useDownloadArchive) useDownloadArchive(files)
        if (restrictFilenames) addOption("--restrict-filenames")
        addOption("--config-locations", configPath)
        if (cookies) enableCookies(userAgentString, files)
    }
}

private fun YoutubeDLRequest.applyFormatSorter(sorter: String) {
    if (sorter.isNotEmpty()) addOption("-S", sorter)
}
