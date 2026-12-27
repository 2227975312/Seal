package com.junkfood.seal.download

import com.junkfood.seal.download.Task.TypeInfo
import com.junkfood.seal.download.Task.ViewState
import com.junkfood.seal.download.media.Format
import com.junkfood.seal.download.media.VideoInfo
import com.junkfood.seal.util.DownloadPreferences
import com.junkfood.seal.util.toHttpsUrl
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
data class CommandSpec(val id: Int, val name: String, val template: String)

data class TaskWithState(val task: Task, val state: Task.State)

private val TypeInfo.id: String
    get() =
        when (this) {
            is TypeInfo.CustomCommand -> "${template.id}_${template.name}"
            is TypeInfo.Playlist -> "$index"
            TypeInfo.URL -> ""
        }

// Task IDs persisted before remux options used these fields in declaration order.
private fun DownloadPreferences.taskHash(): Int {
    val legacy =
        listOf(
            extractAudio, createThumbnail, downloadPlaylist, subdirectoryExtractor,
            subdirectoryPlaylistTitle, commandDirectory, downloadSubtitle, embedSubtitle,
            keepSubtitle, subtitleLanguage, autoSubtitle, autoTranslatedSubtitles, convertSubtitle,
            concurrentFragments, sponsorBlock, sponsorBlockCategory, cookies, aria2c,
            useCustomAudioPreset, audioFormat, audioQuality, convertAudio, formatSorting,
            sortingFields, audioConvertFormat, videoFormat, formatIdString, videoResolution,
            privateMode, rateLimit, maxDownloadRate, privateDirectory, cropArtwork, sdcard,
            sdcardUri, embedThumbnail, videoClips, splitByChapter, debug, proxy, proxyUrl, newTitle,
            userAgentString, outputTemplate, useDownloadArchive, embedMetadata, restrictFilenames,
            supportAv1HardwareDecoding, forceIpv4, mergeAudioStream, mergeToMkv,
        ).fold(0) { hash, field -> 31 * hash + field.hashCode() }
    if (outputContainer == null && embedChapters) return legacy
    return 31 * (31 * legacy + outputContainer.hashCode()) + embedChapters.hashCode()
}

private fun makeId(
    url: String,
    type: TypeInfo,
    preferences: DownloadPreferences,
): String = "${url}_${type.id}_${preferences.taskHash()}"

@Serializable
data class Task(
    val url: String,
    val type: TypeInfo = TypeInfo.URL,
    val preferences: DownloadPreferences,
    val id: String = makeId(url, type, preferences),
) : Comparable<Task> {

    val timeCreated: Long = System.currentTimeMillis()

    override fun compareTo(other: Task): Int {
        return timeCreated.compareTo(other.timeCreated)
    }

    @Serializable
    sealed interface TypeInfo {

        @Serializable data class Playlist(val index: Int = 0) : TypeInfo

        @Serializable data class CustomCommand(val template: CommandSpec) : TypeInfo

        @Serializable data object URL : TypeInfo
    }

    @Serializable
    data class State(
        val downloadState: DownloadState,
        val videoInfo: VideoInfo?,
        val viewState: ViewState,
        @Transient val commandLog: String = "",
    )

    @Serializable
    sealed interface DownloadState : Comparable<DownloadState> {

        interface Cancelable {
            val waitingForRetry: Boolean
            val job: Job
            val taskId: String
            val runId: String
            val action: RestartableAction
        }

        interface Restartable {
            val action: RestartableAction
        }

        @Serializable data object Idle : DownloadState

        @Serializable
        data class FetchingInfo(
            @Transient override val job: Job = Job(),
            override val taskId: String,
            @Transient override val waitingForRetry: Boolean = false,
            @Transient override val runId: String = "",
        ) : DownloadState, Cancelable {
            override val action: RestartableAction = RestartableAction.FetchInfo
        }

        @Serializable data object ReadyWithInfo : DownloadState

        @Serializable
        data class Running(
            @Transient override val job: Job = Job(),
            override val taskId: String,
            val progress: Float = PROGRESS_INDETERMINATE,
            val progressText: String = "",
            @Transient override val waitingForRetry: Boolean = false,
            @Transient override val runId: String = "",
        ) : DownloadState, Cancelable {
            override val action: RestartableAction = RestartableAction.Download
        }

        @Serializable
        data class Canceled(override val action: RestartableAction, val progress: Float? = null) :
            DownloadState, Restartable

        @Serializable
        data class Error(
            @Transient val throwable: Throwable = Throwable(),
            override val action: RestartableAction,
        ) : DownloadState, Restartable

        @Serializable data class Completed(val filePath: String?) : DownloadState

        override fun compareTo(other: DownloadState): Int {
            return ordinal - other.ordinal
        }

        private val ordinal: Int
            get() =
                when (this) {
                    is Canceled -> 4
                    is Error -> 5
                    is Completed -> 6
                    Idle -> 3
                    is FetchingInfo -> 2
                    ReadyWithInfo -> 1
                    is Running -> 0
                }
    }

    @Serializable
    sealed interface RestartableAction {
        @Serializable data object FetchInfo : RestartableAction

        @Serializable data object Download : RestartableAction
    }

    @Serializable
    data class ViewState(
        val url: String = "https://www.example.com",
        val title: String = "",
        val uploader: String = "",
        val extractorKey: String = "",
        val duration: Int = 0,
        val fileSizeApprox: Double = .0,
        val thumbnailUrl: String? = null,
        val videoFormats: List<Format>? = null,
        val audioOnlyFormats: List<Format>? = null,
    ) {
        companion object {
            fun fromVideoInfo(info: VideoInfo): ViewState {
                val formats =
                    info.requestedFormats
                        ?: info.requestedDownloads?.map { it.toFormat() }
                        ?: emptyList()

                val (audioOnlyFormats, videoFormats) = formats.partition { it.isAudioOnly() }

                return ViewState(
                    url = info.originalUrl.toString(),
                    title = info.title,
                    uploader = info.uploader ?: info.channel ?: info.uploaderId.toString(),
                    extractorKey = info.extractorKey,
                    duration = info.duration?.roundToInt() ?: 0,
                    thumbnailUrl = info.thumbnail.toHttpsUrl(),
                    fileSizeApprox = info.fileSize ?: info.fileSizeApprox ?: .0,
                    videoFormats = videoFormats,
                    audioOnlyFormats = audioOnlyFormats,
                )
            }
        }
    }

    companion object {
        private const val PROGRESS_INDETERMINATE = -1f
    }
}
