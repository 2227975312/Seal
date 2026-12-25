package com.junkfood.seal.download.media

import android.content.Context
import com.junkfood.seal.database.objects.DownloadedVideoInfo
import com.junkfood.seal.download.request.DownloadFiles
import com.junkfood.seal.util.DownloadPreferences
import com.junkfood.seal.util.FileUtil.getFileName
import com.junkfood.seal.util.toHttpsUrl

private fun VideoInfo.toDownloadedVideoInfo(
    id: Int = 0,
    videoPath: String,
): DownloadedVideoInfo =
    this.run {
        DownloadedVideoInfo(
            id = id,
            videoTitle = title,
            videoAuthor = uploader ?: channel ?: uploaderId.toString(),
            videoUrl = webpageUrl ?: originalUrl.toString(),
            thumbnailUrl = thumbnail.toHttpsUrl(),
            videoPath = videoPath,
            extractor = extractorKey,
        )
    }

internal fun Context.onFinishDownloading(
    storage: DownloadFiles,
    insert: (DownloadedVideoInfo) -> Unit,
    preferences: DownloadPreferences,
    videoInfo: VideoInfo,
    downloadPath: String,
): Result<List<String>> {
    val files = if (preferences.sdcard) {
        moveFilesToSdcard(
            sdcardUri = preferences.sdcardUri,
            tempPath = storage.sdcardTemp(videoInfo.id),
        )
    } else {
        val title = preferences.newTitle.ifEmpty {
            videoInfo.filename ?: videoInfo.requestedDownloads?.firstOrNull()?.filename ?: videoInfo.title
        }
        Result.success(scanFileToMediaLibraryPostDownload(title = title, downloadDir = downloadPath))
    }
    return files.map { paths ->
        if (preferences.privateMode) return@map emptyList()
        paths.onEach { path ->
            val entry = videoInfo.toDownloadedVideoInfo(videoPath = path)
            insert(
                if (preferences.splitByChapter) entry.copy(videoTitle = path.getFileName()) else entry
            )
        }
    }
}
