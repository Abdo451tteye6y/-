package com.example.data.news

import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class RawNewsItem(
    val title: String,
    val description: String,
    val url: String,
    val publishedLabel: String
)

/**
 * Fetches live RSS / Atom feeds or HTML news headlines from any university/institution URL,
 * and automatically searches Google News RSS when a plain institution name is given
 * or when a URL (e.g., Facebook/walled pages) yields no news items.
 */
class CampusNewsFetcher {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun fetchFromUrl(
        rawUrl: String,
        fallbackQuery: String = ""
    ): Result<List<RawNewsItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmedInput = rawUrl.trim()
            val queryFallback = fallbackQuery.trim()

            if (!looksLikeUrl(trimmedInput)) {
                val searchQuery = trimmedInput.ifBlank { queryFallback }
                if (searchQuery.isBlank()) {
                    throw IllegalStateException("أدخل اسم الجامعة أو رابط الأخبار.")
                }
                val newsItems = fetchFromGoogleNewsRss(searchQuery)
                if (newsItems.isEmpty()) {
                    throw IllegalStateException("لم يتم العثور على أخبار حديثة لـ \"$searchQuery\".")
                }
                return@runCatching newsItems.take(15)
            }

            val normalizedUrl = if (trimmedInput.startsWith("http://", ignoreCase = true) ||
                trimmedInput.startsWith("https://", ignoreCase = true)
            ) {
                trimmedInput
            } else {
                "https://$trimmedInput"
            }

            val isWalledSocial = isWalledSocialDomain(normalizedUrl)
            val directItems = if (isWalledSocial) {
                emptyList()
            } else {
                runCatching { fetchDirectUrlItems(normalizedUrl) }.getOrDefault(emptyList())
            }

            if (directItems.isNotEmpty()) {
                return@runCatching directItems.take(15)
            }

            val searchQuery = queryFallback.ifBlank { deriveReadableNameFromUrl(normalizedUrl) }
            if (searchQuery.isNotBlank()) {
                val googleNewsItems = runCatching { fetchFromGoogleNewsRss(searchQuery) }
                    .getOrDefault(emptyList())
                if (googleNewsItems.isNotEmpty()) {
                    return@runCatching googleNewsItems.take(15)
                }
            }

            throw IllegalStateException("لم يتم العثور على أخبار واضحة في هذا المصدر. جرّب كتابة اسم الجامعة مباشرة.")
        }
    }

    private fun looksLikeUrl(input: String): Boolean {
        if (input.isBlank()) return false
        if (input.startsWith("http://", ignoreCase = true) ||
            input.startsWith("https://", ignoreCase = true)
        ) {
            return true
        }
        return !input.contains(' ') && input.contains('.')
    }

    private fun isWalledSocialDomain(url: String): Boolean {
        val host = runCatching { URI(url).host?.lowercase().orEmpty() }.getOrDefault("")
        return host.contains("facebook.com") ||
            host.contains("fb.com") ||
            host.contains("instagram.com") ||
            host.contains("twitter.com") ||
            host.contains("x.com") ||
            host.contains("linkedin.com")
    }

    private fun deriveReadableNameFromUrl(url: String): String {
        return runCatching {
            val uri = URI(url)
            val pathParts = uri.path.orEmpty()
                .split('/')
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.equals("news", true) && !it.equals("posts", true) }
            val hostLabel = uri.host.orEmpty()
                .removePrefix("www.")
                .removePrefix("m.")
                .substringBefore('.')
            when {
                isWalledSocialDomain(url) && pathParts.isNotEmpty() ->
                    pathParts.first().replace('-', ' ').replace('_', ' ')
                hostLabel.isNotBlank() -> hostLabel.replace('-', ' ')
                else -> url
            }
        }.getOrDefault("")
    }

    private fun fetchDirectUrlItems(normalizedUrl: String): List<RawNewsItem> {
        val request = Request.Builder()
            .url(normalizedUrl)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"
            )
            .build()
        val body = client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("تعذر الاتصال بالمصدر (رمز HTTP ${response.code})")
            }
            response.body?.string().orEmpty()
        }
        if (body.isBlank()) return emptyList()

        val trimmed = body.trimStart()
        return if (trimmed.contains("<rss", ignoreCase = true) ||
            trimmed.contains("<feed", ignoreCase = true) ||
            trimmed.contains("<item", ignoreCase = true)
        ) {
            parseRssOrAtom(body, normalizedUrl)
        } else {
            parseHtmlHeadlines(body, normalizedUrl)
        }
    }

    private fun fetchFromGoogleNewsRss(query: String): List<RawNewsItem> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val hasArabic = query.any { it in '\u0600'..'\u06FF' }
        val primaryUrl = if (hasArabic) {
            "https://news.google.com/rss/search?q=$encoded&hl=ar&gl=EG&ceid=EG:ar"
        } else {
            "https://news.google.com/rss/search?q=$encoded&hl=en&gl=US&ceid=US:en"
        }
        val primaryItems = runCatching { fetchDirectUrlItems(primaryUrl) }.getOrDefault(emptyList())
        if (primaryItems.isNotEmpty()) return primaryItems

        val globalUrl = "https://news.google.com/rss/search?q=$encoded"
        return runCatching { fetchDirectUrlItems(globalUrl) }.getOrDefault(emptyList())
    }

    private fun parseRssOrAtom(xml: String, baseUrl: String): List<RawNewsItem> {
        val results = mutableListOf<RawNewsItem>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(StringReader(xml))

        var inItem = false
        var title = ""
        var desc = ""
        var link = ""
        var pubDate = ""

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.lowercase().orEmpty()
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    if (tag == "item" || tag == "entry") {
                        inItem = true
                        title = ""
                        desc = ""
                        link = ""
                        pubDate = ""
                    } else if (inItem) {
                        when (tag) {
                            "title" -> title = safeNextText(parser)
                            "description", "summary", "content" -> if (desc.isBlank()) desc = stripHtml(safeNextText(parser))
                            "link" -> {
                                val href = parser.getAttributeValue(null, "href")
                                link = href ?: safeNextText(parser)
                            }
                            "pubdate", "updated", "published" -> pubDate = safeNextText(parser)
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if ((tag == "item" || tag == "entry") && inItem) {
                        if (title.isNotBlank()) {
                            results.add(
                                RawNewsItem(
                                    title = stripHtml(title),
                                    description = desc.take(500),
                                    url = link.ifBlank { baseUrl },
                                    publishedLabel = pubDate.take(40).ifBlank { "حديث" }
                                )
                            )
                        }
                        inItem = false
                    }
                }
            }
            eventType = parser.next()
        }
        return results
    }

    private fun safeNextText(parser: XmlPullParser): String {
        return try {
            parser.nextText().trim()
        } catch (_: Exception) {
            ""
        }
    }

    private fun parseHtmlHeadlines(html: String, baseUrl: String): List<RawNewsItem> {
        val anchorRegex = Regex(
            "<a[^>]*href=[\"']([^\"'#]+)[\"'][^>]*>(.*?)</a>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val boilerplatePhrases = listOf(
            "privacy", "terms", "cookie", "login", "sign in", "sign up", "register",
            "forgot password", "skip to", "read more", "learn more", "contact us",
            "سياسة الخصوصية", "الشروط والأحكام", "تسجيل الدخول", "إنشاء حساب",
            "اتصل بنا", "تواصل معنا", "الصفحة الرئيسية", "جميع الحقوق محفوظة"
        )
        val seen = HashSet<String>()
        val items = mutableListOf<RawNewsItem>()
        for (match in anchorRegex.findAll(html)) {
            val href = match.groupValues[1].trim()
            if (href.startsWith("javascript:", ignoreCase = true) || href.startsWith("mailto:", ignoreCase = true)) {
                continue
            }
            val text = stripHtml(match.groupValues[2]).trim()
            val lower = text.lowercase()
            val isBoilerplate = boilerplatePhrases.any { phrase -> lower == phrase || lower.contains(phrase) }
            val wordCount = text.split(' ').count { it.isNotBlank() }
            if (!isBoilerplate && wordCount >= 3 && text.length in 22..220 && seen.add(text)) {
                val resolvedUrl = resolveUrl(baseUrl, href)
                items.add(
                    RawNewsItem(
                        title = text,
                        description = text,
                        url = resolvedUrl,
                        publishedLabel = "من الموقع الرسمي"
                    )
                )
            }
            if (items.size >= 15) break
        }
        return items
    }

    private fun resolveUrl(baseUrl: String, href: String): String {
        return when {
            href.startsWith("http://") || href.startsWith("https://") -> href
            href.startsWith("/") -> {
                val hostEnd = baseUrl.indexOf('/', startIndex = 8)
                val origin = if (hostEnd > 0) baseUrl.substring(0, hostEnd) else baseUrl
                "$origin$href"
            }
            else -> baseUrl
        }
    }

    private fun stripHtml(raw: String): String =
        raw.replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(Regex("\\s+"), " ")
            .trim()
}
