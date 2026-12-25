package com.junkfood.seal.ui.page.settings.network

import android.webkit.CookieManager
import com.junkfood.seal.database.objects.CookieProfile
import com.junkfood.seal.util.DatabaseUtil
import com.junkfood.seal.util.DownloadCookies
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

internal data class CookieRow(
    val cookie: Cookie,
    val profile: CookieProfile?,
    val index: Int,
    val sourceLabel: String? = null,
)

internal fun inventory(profiles: List<CookieProfile>, web: List<Cookie>): List<CookieRow> =
    profiles.sortedByDescending { it.id }.flatMap { profile ->
        val source = profile.imported() ?: return@flatMap emptyList()
        val label = source.label.ifBlank { profile.url }
        source.parse().mapIndexed { i, cookie -> CookieRow(cookie, profile, i, label) }
    } + web.mapIndexed { i, cookie -> CookieRow(cookie, null, i) }

internal fun Cookie.expirationHeader(): String {
    require(path.none { it == ';' || it.isISOControl() })
    require(name.none { it == ';' || it == '=' || it.isISOControl() })
    return buildString {
        append("$name=; Max-Age=0; Path=$path")
        if (includeSubdomains) append("; Domain=$domain")
        if (secure) append("; Secure")
        if (httpOnly) append("; HttpOnly")
    }
}

private suspend fun expireWebCookie(cookie: Cookie) = withContext(Dispatchers.Main) {
    val header = cookie.expirationHeader()
    val origin = "https://" + cookie.domain.removePrefix(".") + "/"
    suspendCancellableCoroutine { continuation ->
        CookieManager.getInstance().setCookie(origin, header) { continuation.resume(it) }
    }
}

internal suspend fun removeCookieRows(rows: List<CookieRow>) {
    for ((profile, group) in rows.groupBy { it.profile }) {
        if (profile == null) {
            for (row in group) check(expireWebCookie(row.cookie))
            val remaining = DownloadCookies.webCookies().getOrThrow().toSet()
            check(group.none { it.cookie in remaining })
            continue
        }
        check(DatabaseUtil.getCookieById(profile.id) == profile)
        val updated = profile.withoutRows(group.mapTo(mutableSetOf()) { it.index })
        if (updated == null) DatabaseUtil.deleteCookieProfile(profile)
        else DatabaseUtil.updateCookieProfile(updated)
    }
}

internal fun CookieProfile.withoutRows(removed: Set<Int>): CookieProfile? {
    val source = requireNotNull(imported())
    val kept = source.parse().filterIndexed { index, _ -> index !in removed }
    if (kept.isEmpty()) return null
    val updated = source.copy(
        format = CookieFormat.Netscape,
        raw = kept.joinToString("\n") { it.toNetscapeCookieString() },
    )
    check(updated.parse() == kept)
    return updated.profile(id, kept)
}
