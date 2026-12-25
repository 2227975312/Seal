package com.junkfood.seal.download.format

import androidx.annotation.CheckResult
import com.junkfood.seal.util.DownloadPreferences
import com.junkfood.seal.util.FORMAT_COMPATIBILITY
import com.junkfood.seal.util.FORMAT_QUALITY
import com.junkfood.seal.util.HIGH
import com.junkfood.seal.util.LOW
import com.junkfood.seal.util.M4A
import com.junkfood.seal.util.MEDIUM
import com.junkfood.seal.util.OPUS
import com.junkfood.seal.util.connectWithDelimiter

@CheckResult
internal fun DownloadPreferences.toAudioFormatSorter(): String =
    this.run {
        if (!useCustomAudioPreset) return@run ""
        val format =
            when (audioFormat) {
                M4A -> "acodec:aac"
                OPUS -> "acodec:opus"
                else -> ""
            }
        val quality =
            when (audioQuality) {
                HIGH -> "abr~192"
                MEDIUM -> "abr~128"
                LOW -> "abr~64"
                else -> ""
            }
        return@run connectWithDelimiter(format, quality, delimiter = ",")
    }

@CheckResult
private fun DownloadPreferences.toVideoFormatSorter(): String =
    this.run {
        val format =
            when (videoFormat) {
                FORMAT_COMPATIBILITY -> "proto,vcodec:h264,ext"
                FORMAT_QUALITY ->
                    if (supportAv1HardwareDecoding) {
                        "vcodec:av01"
                    } else {
                        "vcodec:vp9.2"
                    }

                else -> ""
            }
        val res =
            when (videoResolution) {
                1 -> "res:2160"
                2 -> "res:1440"
                3 -> "res:1080"
                4 -> "res:720"
                5 -> "res:480"
                6 -> "res:360"
                7 -> "+res"
                else -> ""
            }
        val sorter =
            if (videoFormat == FORMAT_COMPATIBILITY) {
                connectWithDelimiter(format, res, delimiter = ",")
            } else {
                connectWithDelimiter(res, format, delimiter = ",")
            }
        return@run sorter
    }

@CheckResult
fun DownloadPreferences.toFormatSorter(): String =
    connectWithDelimiter(
        this.toVideoFormatSorter(),
        this.toAudioFormatSorter(),
        delimiter = ",",
    )

internal fun DownloadPreferences.selectedSorter(audioOnly: Boolean = false): String =
    when {
        formatSorting && sortingFields.isNotEmpty() -> sortingFields
        audioOnly -> toAudioFormatSorter()
        else -> toFormatSorter()
    }
