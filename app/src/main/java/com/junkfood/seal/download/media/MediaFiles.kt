package com.junkfood.seal.download.media

import android.content.Context
import android.media.MediaScannerConnection
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import androidx.annotation.CheckResult
import androidx.core.net.toUri
import java.io.File
import okhttp3.internal.closeQuietly

private const val THUMBNAIL_REGEX = "\\.(jpg|png)$"
private const val SUBTITLE_REGEX = "\\.(lrc|vtt|srt|ass|json3|srv.|ttml)$"

@CheckResult
internal fun Context.scanFileToMediaLibraryPostDownload(title: String, downloadDir: String): List<String> =
    File(downloadDir)
        .walkTopDown()
        .filter { it.isFile && it.absolutePath.contains(title) }
        .map { it.absolutePath }
        .toMutableList()
        .apply {
            MediaScannerConnection.scanFile(this@scanFileToMediaLibraryPostDownload, this.toList().toTypedArray(), null, null)
            removeAll {
                it.contains(Regex(THUMBNAIL_REGEX)) || it.contains(Regex(SUBTITLE_REGEX))
            }
        }

@CheckResult
internal fun Context.moveFilesToSdcard(tempPath: File, sdcardUri: String): Result<List<String>> {
    val uriList = mutableListOf<String>()
    val destDir =
        sdcardUri.toUri().run {
            DocumentsContract.buildDocumentUriUsingTree(
                this,
                DocumentsContract.getTreeDocumentId(this),
            )
        }
    val res =
        tempPath.runCatching {
            walkTopDown().forEach {
                if (it.isDirectory) return@forEach
                val mimeType =
                    MimeTypeMap.getSingleton().getMimeTypeFromExtension(it.extension) ?: "*/*"

                val destUri =
                    DocumentsContract.createDocument(
                        contentResolver,
                        destDir,
                        mimeType,
                        it.name,
                    ) ?: return@forEach

                val inputStream = it.inputStream()
                val outputStream =
                    contentResolver.openOutputStream(destUri) ?: return@forEach
                inputStream.copyTo(outputStream)
                inputStream.closeQuietly()
                outputStream.closeQuietly()
                uriList.add(destUri.toString())
            }
            uriList
        }
    tempPath.deleteRecursively()
    return res
}
