package com.example.data.news

import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.util.concurrent.TimeUnit

data class RawNewsItem(
    val title: String,
    val description: String,
    val url: String,
    val publishedLabel: String
)

/**
 * Fetches live RSS / Atom feeds or HTML news headlines from any university or institution URL.
 */
class CampusNewsFetcher {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun fetchFromUrl(rawUrl: String): Result<List<RawNewsItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedUrl = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) {
                rawUrl.trim()
            } else {
                "https://${rawUrl.trim()}"
            }
            val request = Request.Builder()
                .url(normalizedUrl)
                .header("User-Agent", "RafiqStudentCompanion/1.0")
                .build()
            val body = client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("تعذر الاتصال بالمصدر (رمز HTTP ${response.code})")
                }
                response.body?.string().orEmpty()
            }
            if (body.isBlank()) {
                throw IllegalStateException("المصدر لم يُرجع أي محتوى.")
            }

            val trimmed = body.trimStart()
            val items = if (trimmed.contains("<rss", ignoreCase = true) ||
                trimmed.contains("<feed", ignoreCase = true) ||
                trimmed.contains("<item", ignoreCase = true)
            ) {
                parseRssOrAtom(body, normalizedUrl)
            } else {
                parseHtmlHeadlines(body, normalizedUrl)
            }

            if (items.isEmpty()) {
                throw IllegalStateException("لم يتم العثور على أخبار واضحة في هذا الرابط. جرّب رابط RSS أو صفحة الأخبار المباشرة.")
            }
            items.take(15)
        }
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
        val seen = HashSet<String>()
        val items = mutableListOf<RawNewsItem>()
        for (match in anchorRegex.findAll(html)) {
            val href = match.groupValues[1].trim()
            val text = stripHtml(match.groupValues[2]).trim()
            if (text.length in 18..220 && seen.add(text)) {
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
            .replace(Regex("\\s+"), " ")
            .trim()
}
