package com.junkfood.seal.ui.page.settings.network

import org.junit.Assert.*
import org.junit.Test

class CookieImportTest {
    // OkHttp reads the public suffix list from Android assets, unavailable in local JVM tests.
    private val parser = CookieParser { it.host in setOf("example.com", "example.org") }

    private fun CookieImport.parseForTest() = parser.parse(this)

    @Test fun headerPreservesValuesAndScope() {
        val data = CookieImport("demo", "https://www.example.com/watch", "Cookie: a=ab==; b=;")
        val rows = data.parseForTest()
        assertEquals("ab==", rows.first().value)
        assertEquals("www.example.com\tFALSE\t/\tTRUE\t0\tb\t", rows.last().toNetscapeCookieString())
        assertEquals(data, data.profile(42, rows).imported())
        assertEquals(".example.com", data.copy(site = ".example.com").parseForTest().first().domain)
    }

    @Test fun netscapeRoundTrip() {
        val row = "#HttpOnly_.example.com\tTRUE\t/media\tTRUE\t1893456000\tsid\tabc"
        val data = CookieImport("", "", "# Netscape HTTP Cookie File\n$row\n")
        assertEquals(row, data.parseForTest().single().toNetscapeCookieString())
    }

    @Test fun jsonMultipleDomains() {
        val data = CookieImport("", "", """[
            {"domain":".example.org","name":"a","value":"x","expirationDate":1893456000.2},
            {"domain":"example.com","name":"a","value":"","secure":false}
        ]""")
        val rows = data.parseForTest()
        assertEquals(2, rows.size)
        assertEquals(1893456000L, rows.first().expiry)
        assertFalse(rows.last().secure)
        assertFalse(rows.last().includeSubdomains)
    }

    @Test fun manualOverridesOnlySameScope() {
        val manual = Cookie(".example.org", "id", "new")
        val old = manual.copy(value = "old")
        val other = old.copy(path = "/media")
        assertEquals(listOf(manual, other), mergeCookies(listOf(manual), listOf(old, other)))
    }

    @Test fun rejectInvalidInput() {
        for (raw in listOf("", "broken", "a=x\nb=y", "a=1\tbad", "[]", "[{}]", "Set-Cookie: x=y")) {
            assertTrue(runCatching { CookieImport("", "example.com", raw).parseForTest() }.isFailure)
        }
        for (site in listOf("", ".com", ".co.uk", "a b")) {
            assertTrue(runCatching { CookieImport("", site, "x=y").parseForTest() }.isFailure)
        }
    }
}
