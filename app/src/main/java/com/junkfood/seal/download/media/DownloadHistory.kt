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
            videoAuthor = uploader ?: channel ?: uploaderId.orEmpty(),
            videoUrl = webpageUrl ?: originalUrl.toString(),
            thumbnailUrl = thumbnail.toHttpsUrl(),
            videoPath = videoPath,
            extractor = extractorKey,
            downloadedAtMillis = System.currentTimeMillis(),
        )
    }

internal suspend fun Context.onFinishDownloading(
    storage: DownloadFiles,
    insert: suspend (List<DownloadedVideoInfo>) -> Unit,
    preferences: DownloadPreferences,
    videoInfo: VideoInfo,
    downloadPath: String,
    output: java.io.File? = null,
): Result<List<String>> {
    val files = if (preferences.sdcard) {
        moveFilesToSdcard(
            sdcardUri = preferences.sdcardUri,
            tempPath = storage.sdcardTemp(videoInfo.id),
        )
    } else if (output != null) {
        val path = output.absolutePath
        android.media.MediaScannerConnection.scanFile(this, arrayOf(path), null, null)
        Result.success(listOf(path))
    } else {
        val title = preferences.newTitle.ifEmpty {
            videoInfo.filename ?: videoInfo.requestedDownloads?.firstOrNull()?.filename ?: videoInfo.title
        }
        Result.success(scanFileToMediaLibraryPostDownload(title = title, downloadDir = downloadPath))
    }
    return files.map { paths ->
        if (preferences.privateMode) return@map emptyList()
        val entries = paths.map { path ->
            val entry = videoInfo.toDownloadedVideoInfo(videoPath = path)
            if (preferences.splitByChapter) entry.copy(videoTitle = path.getFileName()) else entry
        }
        // Commit every output before the queue reports completion.
        insert(entries)
        paths
    }
}
