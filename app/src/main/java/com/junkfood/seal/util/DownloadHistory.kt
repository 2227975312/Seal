package com.junkfood.seal.util

import com.junkfood.seal.App.Companion.context
import com.junkfood.seal.database.objects.DownloadedVideoInfo
import com.junkfood.seal.util.FileUtil.getFileName
import com.junkfood.seal.util.FileUtil.getSdcardTempDir
import com.junkfood.seal.util.FileUtil.moveFilesToSdcard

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

internal fun onFinishDownloading(
    preferences: DownloadPreferences,
    videoInfo: VideoInfo,
    downloadPath: String,
    sdcardUri: String,
    output: java.io.File? = null,
): Result<List<String>> {
    val files = if (preferences.sdcard) {
        moveFilesToSdcard(
            sdcardUri = sdcardUri,
            tempPath = context.getSdcardTempDir(videoInfo.id),
        )
    } else if (output != null) {
        val path = output.absolutePath
        android.media.MediaScannerConnection.scanFile(context, arrayOf(path), null, null)
        Result.success(listOf(path))
    } else {
        val title = preferences.newTitle.ifEmpty {
            videoInfo.filename ?: videoInfo.requestedDownloads?.firstOrNull()?.filename ?: videoInfo.title
        }
        Result.success(FileUtil.scanFileToMediaLibraryPostDownload(title = title, downloadDir = downloadPath))
    }
    return files.map { paths ->
        if (preferences.privateMode) return@map emptyList()
        paths.onEach { path ->
            val entry = videoInfo.toDownloadedVideoInfo(videoPath = path)
            DatabaseUtil.insertInfo(
                if (preferences.splitByChapter) entry.copy(videoTitle = path.getFileName()) else entry
            )
        }
    }
}
