package com.junkfood.seal.util

import com.junkfood.seal.App.Companion.context
import java.io.File
import java.util.concurrent.TimeUnit

// Check the actual media stream, ignoring attached pictures in audio files.
internal fun probeOutput(file: File, audio: Boolean) {
    val executable = File(context.applicationInfo.nativeLibraryDir, "libffprobe.so")
    val packages = File(context.noBackupFilesDir, "youtubedl-android/packages")
    val builder = ProcessBuilder(
        executable.absolutePath, "-v", "error", "-protocol_whitelist", "file",
        "-select_streams", if (audio) "a:0" else "V:0",
        "-show_entries", "stream=codec_name", "-of", "csv=p=0", file.absolutePath,
    )
    builder.environment()["LD_LIBRARY_PATH"] = listOf("python", "ffmpeg", "aria2c")
        .joinToString(":") { File(packages, "$it/usr/lib").absolutePath }
    val process = builder.redirectError(File("/dev/null")).start()
    try {
        check(process.waitFor(20, TimeUnit.SECONDS)) { "ffprobe timed out" }
        val codec = process.inputStream.bufferedReader().use { it.readLine() }
        check(process.exitValue() == 0 && !codec.isNullOrBlank() && codec != "unknown") {
            "ffprobe: missing or unreadable media stream in ${file.name}"
        }
    } finally {
        process.destroyForcibly()
    }
}
