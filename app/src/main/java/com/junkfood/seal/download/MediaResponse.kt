package com.junkfood.seal.download

import com.junkfood.seal.download.media.PlaylistResult
import com.junkfood.seal.download.media.VideoInfo
import com.junkfood.seal.download.media.YoutubeDLInfo
import kotlinx.serialization.json.Json

internal val mediaJson = Json { ignoreUnknownKeys = true }

internal fun decodePlaylistOrVideo(output: String): YoutubeDLInfo {
    val playlist = mediaJson.decodeFromString<PlaylistResult>(output)
    return if (playlist.type == "playlist") playlist else mediaJson.decodeFromString<VideoInfo>(output)
}
