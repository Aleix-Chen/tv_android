package com.aleix.tvfornas.data.metadata

import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

data class DoubanInfo(
    val rating: Double?,
    val poster: String?,
    val overview: String?,
    val credits: String?,
    val year: Int?
)

// Public search suggestions and schema.org metadata. No login, cookies or
// challenge handling. A missing or ambiguous match must never invent a score.
class DoubanClient(client: OkHttpClient) {
    private val http = client.newBuilder().callTimeout(6, TimeUnit.SECONDS)
        .followRedirects(false).retryOnConnectionFailure(false).build()

    fun lookup(title: String, year: Int?, tv: Boolean): DoubanInfo? {
        if (title.isBlank() || title.length > 100) return null
        val query = doubanQuery(title)
        val url = "https://movie.douban.com/j/subject_suggest".toHttpUrl().newBuilder()
            .addQueryParameter("q", query).build()
        val id = matchSubject(get(url.toString()), query, year) ?: return null
        return readSubject(get("https://movie.douban.com/subject/$id/"), tv, year)
    }

    private fun get(url: String): String {
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Douban HTTP ${response.code}")
            val body = response.body ?: throw IOException("Empty response")
            return body.string()
        }
    }
}

private fun JsonObject.field(name: String) = (get(name) as? JsonPrimitive)?.contentOrNull?.trim()
private fun String.normalized() = lowercase().filter { it.isLetterOrDigit() }

// A bilingual filename usually puts the localized title before its English alias.
internal fun doubanQuery(title: String): String {
    val chinese = title.substringBefore(latinBoundary.find(title)?.value ?: return title).trim()
    return if (chinese.any { it in '\u4e00'..'\u9fff' }) chinese else title
}

private val latinBoundary = Regex("""\s+[A-Za-z][A-Za-z]+""")

internal fun matchSubject(json: String, title: String, year: Int?): String? {
    val query = title.normalized()
    if (query.isBlank()) return null
    return Json.parseToJsonElement(json).jsonArray.mapNotNull { entry ->
        val hit = entry.jsonObject
        if (year != null && hit.field("year")?.toIntOrNull() != year) return@mapNotNull null
        if (listOf("title", "sub_title", "en_title").none { hit.field(it)?.normalized() == query }) {
            return@mapNotNull null
        }
        hit.field("id")?.takeIf { it.matches(Regex("[0-9]+")) }
    }.distinct().singleOrNull()
}

private val schema = Regex(
    """<script\b[^>]*type\s*=\s*["']application/ld\+json["'][^>]*>(.*?)</script>""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
)

internal fun readSubject(html: String, tv: Boolean, year: Int?): DoubanInfo? {
    val script = schema.find(html)?.groupValues?.get(1) ?: return null
    val obj = Json.parseToJsonElement(script).jsonObject
    val type = obj.field("@type")
    if (tv && type !in listOf("TVSeries", "TVSeason")) return null
    if (!tv && type != "Movie") return null
    val date = obj.field("datePublished")?.take(4)?.toIntOrNull()
    if (date != null && year != null && date != year) return null
    fun people(field: String) = (obj[field] as? JsonArray).orEmpty()
        .mapNotNull { (it as? JsonObject)?.field("name") }.take(4).joinToString(" / ")
    val credits = listOf("导演" to people("director"), "主演" to people("actor"))
        .filter { it.second.isNotBlank() }.joinToString("    ") { "${it.first}  ${it.second}" }
    return DoubanInfo(
        rating = (obj["aggregateRating"] as? JsonObject)?.field("ratingValue")
            ?.toDoubleOrNull()?.takeIf { it > 0 && it <= 10 },
        poster = obj.field("image")?.takeIf { it.startsWith("https://") },
        overview = obj.field("description")?.takeIf { it.isNotBlank() },
        credits = credits.ifBlank { null },
        year = date
    )
}
