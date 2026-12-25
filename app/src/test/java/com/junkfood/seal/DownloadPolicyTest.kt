package com.junkfood.seal

import com.junkfood.seal.download.DownloadFailure
import com.junkfood.seal.download.classifyFailure
import com.junkfood.seal.download.queueLimit
import com.junkfood.seal.download.retryDelayMillis
import org.junit.Assert.*
import org.junit.Test

class DownloadPolicyTest {
    @Test fun clampStoredLimits() {
        assertEquals(1, queueLimit(-1))
        assertEquals(3, queueLimit(3))
        assertEquals(5, queueLimit(20))
    }

    @Test fun transientFailuresHaveBoundedBackoff() {
        for (report in listOf("Read timed out", "HTTP Error 503", "Connection reset by peer")) {
            assertEquals(3000L, retryDelayMillis(report, 0))
            assertEquals(9000L, retryDelayMillis(report, 1))
            assertNull(retryDelayMillis(report, 2))
        }
    }

    @Test fun noAdditionalRetryAfterNativeRetries() {
        assertNull(retryDelayMillis("Retrying (1/3)... ERROR: timed out", 0))
        assertNull(retryDelayMillis("HTTP Error 502. Giving up", 0))
    }

    @Test fun specificFailuresRequireUserAction() {
        val reports = mapOf(
            "HTTP Error 429" to DownloadFailure.RATE_LIMIT,
            "HTTP Error 403" to DownloadFailure.ACCESS,
            "Please sign in" to DownloadFailure.LOGIN,
            "Requested format is not available" to DownloadFailure.FORMAT,
            "No space left on device" to DownloadFailure.STORAGE,
            "Permission denied" to DownloadFailure.PERMISSION,
            "video unavailable" to DownloadFailure.UNAVAILABLE,
            "Postprocessing: Conversion failed!" to DownloadFailure.PROCESSING,
            "unrecognized" to DownloadFailure.UNKNOWN,
        )
        for ((report, expected) in reports) {
            val log = "WARNING: connection reset\nERROR: $report"
            assertEquals(expected, classifyFailure(log))
            assertNull(retryDelayMillis(log, 0))
        }
    }
}
