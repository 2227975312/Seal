package com.junkfood.seal.ui.page.settings.network

import com.junkfood.seal.database.objects.CookieProfile
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrl

data class Cookie(
    val domain: String,
    val name: String,
    val value: String,
    val includeSubdomains: Boolean = true,
    val path: String = "/",
    val secure: Boolean = true,
    val expiry: Long = 0L,
    val httpOnly: Boolean = false,
) {
    fun toNetscapeCookieString() =
        listOf(
            (if (httpOnly) "#HttpOnly_" else "") + domain,
            includeSubdomains.toString().uppercase(),
            path,
            secure.toString().uppercase(),
            expiry.toString(),
            name,
            value,
        ).joinToString("\t")
}

// Keep legacy WebView profiles distinct without changing the Room schema.
private const val PREFIX = "seal-cookie-v1:"

@Serializable
data class CookieImport(
    val label: String,
    val site: String,
    val raw: String,
    val format: CookieFormat = CookieFormat.Auto,
) {
    fun resolvedFormat() = if (format == CookieFormat.Auto) detectFormat(raw) else format

    fun profile(id: Int, cookies: List<Cookie>) = CookieProfile(
        id, "https://" + cookies.first().domain.removePrefix("."), PREFIX + Json.encodeToString(this)
    )
}

fun CookieProfile.imported(): CookieImport? =
    if (content.startsWith(PREFIX)) Json.decodeFromString<CookieImport>(content.removePrefix(PREFIX))
    else null

fun CookieProfile.displayName() = imported()?.label?.takeIf { it.isNotBlank() } ?: url

enum class CookieFormat { Auto, Header, Netscape, JSON }

fun detectFormat(raw: String) = when {
    raw.trimStart().startsWith("[") || raw.trimStart().startsWith("{") -> CookieFormat.JSON
    raw.trimStart().startsWith("#") || raw.count { it == '\t' } >= 6 -> CookieFormat.Netscape
    else -> CookieFormat.Header
}

private val cookieParser = CookieParser { it.topPrivateDomain() != null }

fun CookieImport.parse(): List<Cookie> = cookieParser.parse(this)

internal class CookieParser(private val canIncludeSubdomains: (okhttp3.HttpUrl) -> Boolean) {
    private fun domain(input: String, subdomains: Boolean): String {
        val host = input.trim().removePrefix(".")
        require(host.isNotEmpty() && host.none { it in "/\\?#@:" || it.isWhitespace() })
        val url = "https://$host".toHttpUrl()
        require(!url.host.endsWith("."))
        if (subdomains) require(canIncludeSubdomains(url))
        return (if (subdomains) "." else "") + url.host
    }

    private fun String.flag() = lowercase().toBooleanStrict()

    private fun parseRow(line: String): Cookie {
        val fields = line.removePrefix("#HttpOnly_").split('\t')
        require(fields.size == 7)
        val sub = fields[1].flag()
        return Cookie(domain(fields[0], sub), fields[5], fields[6], sub, fields[2],
            fields[3].flag(), fields[4].toLong(), line.startsWith("#HttpOnly_"))
    }

    private fun parseObject(obj: JsonObject): Cookie {
        fun field(key: String) = obj[key]?.jsonPrimitive?.contentOrNull
        val host = field("domain") ?: error("domain")
        val sub = field("hostOnly")?.flag()?.not() ?: host.startsWith(".")
        val expires = field("expirationDate") ?: field("expires")
        return Cookie(
            domain(host, sub), field("name") ?: error("name"), field("value") ?: error("value"),
            sub, field("path") ?: "/", field("secure")?.flag() ?: true,
            expires?.toDouble()?.also { require(it.isFinite() && it >= -1) }?.toLong()?.coerceAtLeast(0) ?: 0,
            field("httpOnly")?.flag() ?: false,
        )
    }

    fun parse(input: CookieImport): List<Cookie> = with(input) {
        val mode = resolvedFormat()
        val cookies = when (mode) {
            CookieFormat.JSON -> {
                val root = Json.parseToJsonElement(raw)
                val rows = if (root is JsonObject) root["cookies"]?.jsonArray ?: listOf(root) else root.jsonArray
                rows.map { parseObject(it.jsonObject) }
            }
            CookieFormat.Netscape -> raw.lineSequence()
                .filter { it.isNotBlank() && (!it.startsWith("#") || it.startsWith("#HttpOnly_")) }
                .map(::parseRow).toList()
            CookieFormat.Header -> {
                val sub = site.trim().startsWith(".")
                val host = if ("://" in site) site.trim().toHttpUrl().host else site
                val target = domain(host, sub)
                val header = raw.trim().replaceFirst(Regex("^Cookie:", RegexOption.IGNORE_CASE), "")
                require('\n' !in header && '\r' !in header)
                header.split(';').filter { it.isNotBlank() }.map {
                    val pair = it.trim().split('=', limit = 2)
                    require(pair.size == 2)
                    Cookie(target, pair[0].trim(), pair[1].trim(), sub)
                }
            }
            CookieFormat.Auto -> error("format")
        }
        require(cookies.isNotEmpty())
        cookies.forEach {
            require(it.path.startsWith("/") && it.expiry >= 0)
            require(it.name.isNotBlank() && it.name.none { c -> c.isWhitespace() || c in "=;:" })
            require(listOf(it.name, it.value, it.path).none { field -> field.any(Char::isISOControl) })
        }
        cookies
    }
}

internal fun mergeCookies(manual: List<Cookie>, web: List<Cookie>) =
    (manual + web).filterNot { it.expired() }.distinctBy { Triple(it.domain, it.path, it.name) }

// Chromium stores microseconds since 1601. Netscape files use Unix seconds, 0 for session.
internal fun chromiumExpirySeconds(raw: Long): Long =
    if (raw == 0L) 0L else (raw / 1_000_000 - 11_644_473_600).coerceAtLeast(1)

internal fun Cookie.expired(now: Long = System.currentTimeMillis() / 1000) =
    expiry != 0L && expiry <= now
