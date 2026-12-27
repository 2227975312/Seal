package com.junkfood.seal.download

internal enum class DownloadFailure {
    STORAGE,
    PERMISSION,
    LOGIN,
    FORMAT,
    RATE_LIMIT,
    ACCESS,
    UNAVAILABLE,
    NETWORK,
    PROCESSING,
    UNKNOWN,
}

// Earlier warnings may describe a recovered request. Only classify the final error.
internal fun classifyFailure(report: String?): DownloadFailure {
    val error = report.orEmpty().substringAfterLast("ERROR:").lowercase()
    fun matches(vararg hints: String) = hints.any { it in error }
    return when {
        matches("no space left on device", "disk full", "enospc") -> DownloadFailure.STORAGE
        matches("permission denied", "read-only file system", "eacces") -> DownloadFailure.PERMISSION
        matches("sign in", "login required", "http error 401", "cookies have expired",
            "members-only", "private video") -> DownloadFailure.LOGIN
        matches("requested format is not available", "no video formats found") -> DownloadFailure.FORMAT
        matches("http error 429", "too many requests") -> DownloadFailure.RATE_LIMIT
        matches("http error 403", "forbidden") -> DownloadFailure.ACCESS
        matches("video unavailable", "http error 404", "has been removed",
            "unsupported url") -> DownloadFailure.UNAVAILABLE
        matches("timed out", "connection reset", "temporary failure in name resolution",
            "network is unreachable", "connection aborted", "remote end closed connection",
            "http error 502", "http error 503", "http error 504") -> DownloadFailure.NETWORK
        matches("postprocessing:", "codec not currently supported in container", "ffprobe:") -> DownloadFailure.PROCESSING
        else -> DownloadFailure.UNKNOWN
    }
}

internal fun retryDelayMillis(report: String?, retries: Int): Long? {
    if (retries !in 0..1 || report == null) return null
    if (report.contains("giving up", ignoreCase = true) ||
        report.contains("retrying (", ignoreCase = true) ||
        classifyFailure(report) != DownloadFailure.NETWORK
    ) return null
    return if (retries == 0) 3000L else 9000L
}
