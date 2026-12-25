package com.junkfood.seal.util

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabase.OPEN_READONLY
import android.webkit.CookieManager
import androidx.annotation.CheckResult
import com.junkfood.seal.App.Companion.context
import com.junkfood.seal.R
import com.junkfood.seal.ui.page.settings.network.Cookie
import com.junkfood.seal.ui.page.settings.network.chromiumExpirySeconds
import com.junkfood.seal.ui.page.settings.network.imported
import com.junkfood.seal.ui.page.settings.network.mergeCookies
import com.junkfood.seal.ui.page.settings.network.parse
import com.junkfood.seal.util.FileUtil.getCookiesFile
import com.junkfood.seal.util.PreferenceUtil.COOKIE_HEADER
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal object DownloadCookies {
    private object CookieScheme {
        const val NAME = "name"
        const val VALUE = "value"
        const val SECURE = "is_secure"
        const val EXPIRY = "expires_utc"
        const val HOST = "host_key"
        const val PATH = "path"
        const val HTTP_ONLY = "is_httponly"
    }

    @CheckResult
    fun webCookies(): Result<List<Cookie>> = runCatching {
        CookieManager.getInstance().run {
            if (!hasCookies()) return@runCatching emptyList()
            flush()
        }
        SQLiteDatabase.openDatabase(
                context.dataDir.resolve("app_webview/Default/Cookies").absolutePath,
                null,
                OPEN_READONLY,
            )
            .use { database ->
                val projection =
                    arrayOf(
                        CookieScheme.HOST,
                        CookieScheme.EXPIRY,
                        CookieScheme.PATH,
                        CookieScheme.NAME,
                        CookieScheme.VALUE,
                        CookieScheme.SECURE,
                        CookieScheme.HTTP_ONLY,
                    )
                val cookieList = mutableListOf<Cookie>()
                database.query("cookies", projection, null, null, null, null, null).use { cursor ->
                    while (cursor.moveToNext()) {
                        val expiry = cursor.getLong(cursor.getColumnIndexOrThrow(CookieScheme.EXPIRY))
                        val name = cursor.getString(cursor.getColumnIndexOrThrow(CookieScheme.NAME))
                        val value = cursor.getString(cursor.getColumnIndexOrThrow(CookieScheme.VALUE))
                        val path = cursor.getString(cursor.getColumnIndexOrThrow(CookieScheme.PATH))
                        val secure = cursor.getLong(cursor.getColumnIndexOrThrow(CookieScheme.SECURE)) == 1L
                        val hostKey = cursor.getString(cursor.getColumnIndexOrThrow(CookieScheme.HOST))

                        cookieList.add(
                            Cookie(
                                domain = hostKey,
                                includeSubdomains = hostKey.startsWith('.'),
                                httpOnly = cursor.getInt(cursor.getColumnIndexOrThrow(CookieScheme.HTTP_ONLY)) == 1,
                                name = name,
                                value = value,
                                path = path,
                                secure = secure,
                                expiry = chromiumExpirySeconds(expiry),
                            )
                        )
                    }
                }
                cookieList
            }
    }

    fun List<Cookie>.toCookiesFileContent(): String =
        this.fold(StringBuilder(COOKIE_HEADER)) { acc, cookie ->
                acc.append(cookie.toNetscapeCookieString()).append("\n")
            }
            .toString()

    private val cookieLock = Mutex()

    suspend fun refreshCookies(): List<Cookie> =
        try {
            cookieLock.withLock { writeCookies() }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            withContext(Dispatchers.Main) {
                context.makeToast(R.string.cookie_sync_error)
            }
            emptyList()
        }

    private suspend fun writeCookies(): List<Cookie> {
        val manual = DatabaseUtil.getCookiesFlow().first().sortedByDescending { it.id }
            .flatMap { it.imported()?.parse().orEmpty() }
        val cookies = mergeCookies(manual, webCookies().getOrDefault(emptyList()))
        val file = android.util.AtomicFile(context.getCookiesFile())
        val stream = file.startWrite()
        try {
            stream.write(cookies.toCookiesFileContent().toByteArray())
            file.finishWrite(stream)
        } catch (e: Throwable) {
            file.failWrite(stream)
            throw e
        }
        return cookies
    }
}
