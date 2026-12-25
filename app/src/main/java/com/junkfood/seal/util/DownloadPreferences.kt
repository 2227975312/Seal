package com.junkfood.seal.util

import android.media.MediaCodecList
import com.junkfood.seal.download.media.VideoClip
import com.junkfood.seal.util.PreferenceUtil.getBoolean
import com.junkfood.seal.util.PreferenceUtil.getInt
import com.junkfood.seal.util.PreferenceUtil.getString
import com.junkfood.seal.util.PreferenceUtil.updateBoolean
import kotlinx.serialization.Serializable

@Serializable
@kotlinx.serialization.SerialName("com.junkfood.seal.util.DownloadUtil.DownloadPreferences")
data class DownloadPreferences(
    val extractAudio: Boolean,
    val createThumbnail: Boolean,
    val downloadPlaylist: Boolean,
    val subdirectoryExtractor: Boolean,
    val subdirectoryPlaylistTitle: Boolean,
    val commandDirectory: String,
    val downloadSubtitle: Boolean,
    val embedSubtitle: Boolean,
    val keepSubtitle: Boolean,
    val subtitleLanguage: String,
    val autoSubtitle: Boolean,
    val autoTranslatedSubtitles: Boolean,
    val convertSubtitle: Int,
    val concurrentFragments: Int,
    val sponsorBlock: Boolean,
    val sponsorBlockCategory: String,
    val cookies: Boolean,
    val aria2c: Boolean,
    val useCustomAudioPreset: Boolean,
    val audioFormat: Int,
    val audioQuality: Int,
    val convertAudio: Boolean,
    val formatSorting: Boolean,
    val sortingFields: String,
    val audioConvertFormat: Int,
    val videoFormat: Int,
    val formatIdString: String,
    val videoResolution: Int,
    val privateMode: Boolean,
    val rateLimit: Boolean,
    val maxDownloadRate: String,
    val privateDirectory: Boolean,
    val cropArtwork: Boolean,
    val sdcard: Boolean,
    val sdcardUri: String,
    val embedThumbnail: Boolean,
    val videoClips: List<VideoClip>,
    val splitByChapter: Boolean,
    val debug: Boolean,
    val proxy: Boolean,
    val proxyUrl: String,
    val newTitle: String,
    val userAgentString: String,
    val outputTemplate: String,
    val useDownloadArchive: Boolean,
    val embedMetadata: Boolean,
    val restrictFilenames: Boolean,
    val supportAv1HardwareDecoding: Boolean,
    val forceIpv4: Boolean,
    val mergeAudioStream: Boolean,
    val mergeToMkv: Boolean,
    val outputContainer: String? = null,
    val embedChapters: Boolean = true,
) {
    companion object {
        val EMPTY =
            DownloadPreferences(
                extractAudio = false,
                createThumbnail = false,
                downloadPlaylist = false,
                subdirectoryExtractor = false,
                subdirectoryPlaylistTitle = false,
                commandDirectory = "",
                downloadSubtitle = false,
                embedSubtitle = false,
                keepSubtitle = false,
                subtitleLanguage = "",
                autoSubtitle = false,
                autoTranslatedSubtitles = false,
                convertSubtitle = 0,
                concurrentFragments = 0,
                sponsorBlock = false,
                sponsorBlockCategory = "",
                cookies = false,
                aria2c = false,
                audioFormat = 0,
                audioQuality = 0,
                convertAudio = false,
                formatSorting = false,
                sortingFields = "",
                audioConvertFormat = 0,
                videoFormat = 0,
                formatIdString = "",
                videoResolution = 0,
                privateMode = false,
                rateLimit = false,
                maxDownloadRate = "",
                privateDirectory = false,
                cropArtwork = false,
                sdcard = false,
                sdcardUri = "",
                embedThumbnail = false,
                videoClips = emptyList(),
                splitByChapter = false,
                debug = false,
                proxy = false,
                proxyUrl = "",
                newTitle = "",
                userAgentString = "",
                outputTemplate = "",
                useDownloadArchive = false,
                embedMetadata = false,
                restrictFilenames = false,
                supportAv1HardwareDecoding = false,
                forceIpv4 = false,
                mergeAudioStream = false,
                mergeToMkv = false,
                useCustomAudioPreset = false,
            )

        fun createFromPreferences(): DownloadPreferences {
            val downloadSubtitle = SUBTITLE.getBoolean()
            val embedSubtitle = EMBED_SUBTITLE.getBoolean()
            return DownloadPreferences(
                extractAudio = EXTRACT_AUDIO.getBoolean(),
                createThumbnail = THUMBNAIL.getBoolean(),
                downloadPlaylist = PLAYLIST.getBoolean(),
                subdirectoryExtractor = SUBDIRECTORY_EXTRACTOR.getBoolean(),
                subdirectoryPlaylistTitle = SUBDIRECTORY_PLAYLIST_TITLE.getBoolean(),
                commandDirectory = COMMAND_DIRECTORY.getString(),
                downloadSubtitle = downloadSubtitle,
                embedSubtitle = embedSubtitle,
                keepSubtitle = KEEP_SUBTITLE_FILES.getBoolean(),
                subtitleLanguage = SUBTITLE_LANGUAGE.getString(),
                autoSubtitle = AUTO_SUBTITLE.getBoolean(),
                autoTranslatedSubtitles = AUTO_TRANSLATED_SUBTITLES.getBoolean(),
                convertSubtitle = CONVERT_SUBTITLE.getInt(),
                concurrentFragments = CONCURRENT.getInt(),
                sponsorBlock = SPONSORBLOCK.getBoolean(),
                sponsorBlockCategory = PreferenceUtil.getSponsorBlockCategories(),
                cookies = COOKIES.getBoolean(),
                aria2c = ARIA2C.getBoolean(),
                useCustomAudioPreset = USE_CUSTOM_AUDIO_PRESET.getBoolean(),
                audioFormat = AUDIO_FORMAT.getInt(),
                audioQuality = AUDIO_QUALITY.getInt(),
                convertAudio = AUDIO_CONVERT.getBoolean(),
                formatSorting = FORMAT_SORTING.getBoolean(),
                sortingFields = SORTING_FIELDS.getString(),
                audioConvertFormat = PreferenceUtil.getAudioConvertFormat(),
                videoFormat = PreferenceUtil.getVideoFormat(),
                formatIdString = "",
                videoResolution = PreferenceUtil.getVideoResolution(),
                privateMode = PRIVATE_MODE.getBoolean(),
                rateLimit = RATE_LIMIT.getBoolean(),
                maxDownloadRate = PreferenceUtil.getMaxDownloadRate(),
                privateDirectory = PRIVATE_DIRECTORY.getBoolean(),
                cropArtwork = CROP_ARTWORK.getBoolean(),
                sdcard = SDCARD_DOWNLOAD.getBoolean(),
                sdcardUri = SDCARD_URI.getString(),
                embedThumbnail = EMBED_THUMBNAIL.getBoolean(),
                videoClips = emptyList(),
                splitByChapter = false,
                debug = DEBUG.getBoolean(),
                proxy = PROXY.getBoolean(),
                proxyUrl = PROXY_URL.getString(),
                newTitle = "",
                userAgentString =
                    USER_AGENT_STRING.run { if (USER_AGENT.getBoolean()) getString() else "" },
                outputTemplate = OUTPUT_TEMPLATE.getString(),
                useDownloadArchive = DOWNLOAD_ARCHIVE.getBoolean(),
                embedMetadata = EMBED_METADATA.getBoolean(),
                restrictFilenames = RESTRICT_FILENAMES.getBoolean(),
                supportAv1HardwareDecoding = checkIfAv1HardwareAccelerated(),
                forceIpv4 = FORCE_IPV4.getBoolean(),
                mergeAudioStream = false,
                mergeToMkv =
                    (downloadSubtitle && embedSubtitle) || MERGE_OUTPUT_MKV.getBoolean(),
            )
        }
    }
}

private fun checkIfAv1HardwareAccelerated(): Boolean {
    if (PreferenceUtil.containsKey(AV1_HARDWARE_ACCELERATED)) {
        return AV1_HARDWARE_ACCELERATED.getBoolean()
    } else {
        val res =
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
                info.supportedTypes.any { it.equals("video/av01", ignoreCase = true) } &&
                    info.isHardwareAccelerated
            }
        AV1_HARDWARE_ACCELERATED.updateBoolean(res)
        return res
    }
}
