package com.junkfood.seal.download.format

import com.junkfood.seal.download.media.Format

internal data class ContainerPlan(val recommended: String, val choices: List<String>)

private fun String.codec() = lowercase().substringBefore('.').let {
    when (it) {
        "mp4a", "aac" -> "aac"
        "avc1", "avc3" -> "h264"
        "hvc1", "hev1", "h265" -> "hevc"
        "av01" -> "av1"
        "vp09" -> "vp9"
        "vp08" -> "vp8"
        else -> it
    }
}

// Only offer containers supported by yt-dlp's stream-copy remuxer.
internal fun planContainer(
    formats: List<Format>,
    audioOnly: Boolean,
    artwork: Boolean,
    subtitles: Boolean,
    preferMkv: Boolean,
): ContainerPlan {
    val audio = formats.filter { it.containsAudio() }.mapNotNull { it.acodec?.codec() }
    val video = formats.filter { it.containsVideo() }.mapNotNull { it.vcodec?.codec() }
    val source = formats.singleOrNull()?.ext?.lowercase()
    val choices = mutableListOf<String>()
    if (audioOnly) {
        when (val codec = audio.singleOrNull()) {
            "aac", "alac" -> choices.add("m4a")
            "mp3", "flac" -> choices.add(codec)
            "opus" -> choices.add("opus")
            "vorbis" -> choices.add("ogg")
            else -> if (!artwork && codec?.startsWith("pcm_") == true) choices.add("wav")
        }
        choices.add("mka")
    } else {
        if (!subtitles && video.isNotEmpty()) {
            if (video.all { it in listOf("av1", "h264", "hevc", "mpeg4") } &&
                audio.all { it in listOf("aac", "alac", "mp3", "ac3", "eac3") }
            ) choices.add("mp4")
            if (!artwork && video.all { it in listOf("vp8", "vp9", "av1") } &&
                audio.all { it in listOf("opus", "vorbis") }
            ) choices.add("webm")
        }
        choices.add("mkv")
    }
    val recommended = when {
        !audioOnly && preferMkv -> "mkv"
        source != null && source in choices -> source
        else -> choices.first()
    }
    return ContainerPlan(recommended, choices)
}
