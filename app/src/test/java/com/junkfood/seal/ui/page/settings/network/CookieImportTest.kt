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

    @Test fun loginUrlRequiresHttpAndRejectsCredentials() {
        assertEquals("https://example.com/", normalizeLoginUrl(" example.com "))
        assertEquals("http://example.com/path", normalizeLoginUrl("http://example.com/path"))
        for (url in listOf("", "https://", "file:///tmp", "javascript:alert(1)", "https://u:p@example.org"))
            assertNull(normalizeLoginUrl(url))
    }

    @Test fun expiryConversionAndPrecedence() {
        assertEquals(0L, chromiumExpirySeconds(0))
        assertEquals(1893456000L, chromiumExpirySeconds(13537929600000000L))
        val web = Cookie("example.org", "a", "session", false)
        val expired = web.copy(value = "old", expiry = 1)
        assertEquals(listOf(web), mergeCookies(listOf(expired), listOf(web)))
        assertFalse(web.expired())
        assertTrue(expired.expired(1))
    }

    @Test fun deletionTargetsExactScopeWithoutSendingStoredValue() {
        val cookie = Cookie("example.org", "sid", "dummy", false, "/media", httpOnly = true)
        assertEquals("sid=; Max-Age=0; Path=/media; Secure; HttpOnly", cookie.expirationHeader())
        assertTrue(cookie.copy(domain = ".example.org", includeSubdomains = true)
            .expirationHeader().contains("; Domain=.example.org;"))
        assertTrue(runCatching { cookie.copy(path = "/; Domain=other").expirationHeader() }.isFailure)
    }

    @Test fun inventoryRetainsShadowedAndDuplicateRows() {
        val data = CookieImport("demo", "example.org", "a=one; a=two")
        val rows = data.parseForTest()
        val profile = data.profile(4, rows)
        val inventory = inventory(listOf(profile), listOf(rows.first()))
        assertEquals(listOf(0, 1, 0), inventory.map { it.index })
        assertEquals(listOf(4, 4, null), inventory.map { it.profile?.id })
        val updated = requireNotNull(profile.withoutRows(setOf(0)))
        assertEquals(4, updated.id)
        assertEquals(rows.drop(1), updated.imported()?.parse())
        assertNull(updated.withoutRows(setOf(0)))
    }
}
