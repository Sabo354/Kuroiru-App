package app.kuroiru.client.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject

val AppJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
}

enum class Kind { ANIME, MANGA }

const val SITE = "https://kuroiru.co"
private const val CDN = "https://static.kuroiru.co"

fun imageUrl(path: String?): String? = when {
    path.isNullOrBlank() -> null
    path.startsWith("http") -> path
    else -> CDN + path
}

/** The common shape every list and grid in the app renders. */
@Serializable
data class Title(
    val id: Int,
    val kind: Kind,
    val name: String,
    val picture: String? = null,
    val score: Double? = null,
    val members: Int = 0,
    val sub: String = "",
    val date: Int = 0,
    val type: String = "",
)

@Serializable
data class Airing(
    val malid: Int,
    val time: Long = 0,
    val lastep: Int = 0,
    val title: String,
    val totalep: Int? = null,
    val picture: String? = null,
    val members: Int = 0,
    val score: Double? = null,
)

@Serializable
data class Trend(
    val malid: Int,
    val title: String,
    val picture: String? = null,
    val members: Int = 0,
    val score: Double? = null,
    val hits: Int = 0,
    val change: Int = 0,
)

@Serializable
data class HomeData(val airing: List<Airing> = emptyList(), val popular: List<Trend> = emptyList())

@Serializable
data class Featured(
    val malid: Int,
    val title: String,
    val desc: String = "",
    val img: String? = null,
    val score: JsonPrimitive? = null,
    val genres: String = "",
)

@Serializable
data class SearchHit(val id: Int, val title: String, val image: String? = null, val type: String? = null, val time: String? = null)

@Serializable
data class SeasonItem(
    @SerialName("mal_id") val id: Int,
    val title: String,
    @SerialName("image_url") val image: String? = null,
    val members: Int = 0,
    val score: Double? = null,
    val type: String? = null,
    val r18: Boolean = false,
    val kids: Boolean = false,
    val continuing: Boolean = false,
    @SerialName("airing_start") val start: Int = 0,
    val time: Int = 0,
)

@Serializable
data class Info(
    val type: String? = null,
    val status: String? = null,
    val aired: String? = null,
    val airedint: Int = 0,
    val pub: String? = null,
    val rating: String? = null,
    val score: Double? = null,
    val member: Int = 0,
    val synopsis: String? = null,
    val rank: Int? = null,
    val genres: List<String> = emptyList(),
    val tags: JsonElement? = null,
    val duration: String? = null,
    val studios: List<String> = emptyList(),
    val source: String? = null,
    val season: String? = null,
    val authors: List<Named> = emptyList(),
    val volumes: Int? = null,
    val chapters: Int? = null,
)

@Serializable
data class Named(val name: String)

@Serializable
data class Link(val name: String = "", val url: String = "")

@Serializable
data class News(val title: String = "", val link: String = "", val time: Long = 0)

@Serializable
data class StreamLink(val url: String = "")

@Serializable
data class Stream(val site: String, val links: List<StreamLink> = emptyList())

@Serializable
data class RelatedEntry(
    @SerialName("mal_id") val id: Int,
    val type: String = "anime",
    val name: String = "",
    @SerialName("media_type") val mediaType: String? = null,
    val img: String? = null,
)

@Serializable
private data class RelationGroup(val relation: String, val entry: List<RelatedEntry> = emptyList())

@Serializable
data class Detail(
    val title: String,
    @SerialName("title_en") val titleEn: String? = null,
    @SerialName("title_jp") val titleJp: String? = null,
    val picture: String? = null,
    val info: Info = Info(),
    val related: JsonElement? = null,
    val groupID: JsonPrimitive? = null,
    val op: List<String>? = null,
    val ed: List<String>? = null,
    val news: List<News>? = null,
    val yt: String? = null,
    val links: List<Link>? = null,
    val episodes: Int? = null,
    val lastep: Int? = null,
    val schedule: Long? = null,
    val status: String? = null,
    val streams: JsonElement? = null,
) {
    val name get() = titleEn?.takeIf { it.isNotBlank() } ?: title

    /** Kuroiru also lists unlicensed sites; the app deliberately reads the licensed group only. */
    val licensed: List<Link>
        get() {
            val group = (streams as? JsonObject)?.get("licensed") as? JsonArray ?: return emptyList()
            return group.mapNotNull { e ->
                val s = runCatching { AppJson.decodeFromJsonElement<Stream>(e) }.getOrNull() ?: return@mapNotNull null
                s.links.firstOrNull { it.url.startsWith("http") }?.let { Link(s.site, it.url) }
            }
        }

    /** Anime sends {relation: [..]}, manga sends [{relation, entry: [..]}]. */
    val relations: List<Pair<String, List<RelatedEntry>>>
        get() = runCatching {
            when (val r = related) {
                is JsonObject -> r.map { (k, v) -> k to AppJson.decodeFromJsonElement<List<RelatedEntry>>(v) }
                is JsonArray -> AppJson.decodeFromJsonElement<List<RelationGroup>>(r).map { it.relation to it.entry }
                else -> emptyList()
            }
        }.getOrDefault(emptyList())

    /** "Magic:100,Travel:90" for anime, ["Magic:100", ..] for manga. */
    val tags: List<String>
        get() = when (val t = info.tags) {
            is JsonPrimitive -> t.contentOrNull.orEmpty().split(',')
            is JsonArray -> t.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            else -> emptyList()
        }.map { it.substringBeforeLast(':').trim() }.filter { it.isNotEmpty() && it !in ExplicitTags }.take(14)

    val trailer: String? get() = yt?.takeIf { it.length > 5 }?.let { "https://www.youtube.com/watch?v=$it" }
}

@Serializable
data class Similar(@SerialName("mal_id") val id: Int, val title: String, val img: String? = null, val member: Int = 0, val score: Double? = null)

@Serializable
data class SeriesItem(
    val id: Int,
    val title: String,
    val english: String? = null,
    @SerialName("image_url") val image: String? = null,
    val time: String? = null,
    val type: String? = null,
    val score: Int? = null,
    val members: Int = 0,
    val episodes: Int? = null,
)

@Serializable
data class Series(val items: List<SeriesItem> = emptyList())

fun Airing.toTitle() = Title(malid, Kind.ANIME, title.unescape(), picture, score, members)
fun Trend.toTitle() = Title(malid, Kind.ANIME, title.unescape(), picture, score, members)
fun SearchHit.toTitle(kind: Kind) =
    Title(id, kind, title.unescape(), image, sub = listOfNotNull(type, time).filter { it.isNotBlank() }.joinToString(" · "), type = type.orEmpty())

fun SeasonItem.toTitle(): Title {
    val date = maxOf(start, time)
    val year = date.toString().take(4).takeIf { date > 1000 }
    return Title(id, Kind.ANIME, title.unescape(), image, score, members, listOfNotNull(type, year).joinToString(" · "), date, type.orEmpty())
}

/** Pulls `var airingList = {...}` out of the /app page, which is where the site itself keeps its schedule. */
fun parseHomePage(html: String): HomeData {
    val at = html.indexOf("airingList")
    val start = if (at < 0) -1 else html.indexOf('{', at)
    require(start >= 0) { "airingList not found" }
    var depth = 0
    var inString = false
    var i = start
    while (i < html.length) {
        val c = html[i]
        when {
            inString && c == '\\' -> i++
            c == '"' -> inString = !inString
            inString -> Unit
            c == '{' -> depth++
            c == '}' -> if (--depth == 0) return AppJson.decodeFromString(html.substring(start, i + 1))
        }
        i++
    }
    error("airingList not terminated")
}

private val Entity = Regex("&(#x?[0-9a-fA-F]+|amp|lt|gt|quot|apos|nbsp);")

fun String.unescape(): String = if ('&' !in this) this else Entity.replace(this) { m ->
    when (val e = m.groupValues[1]) {
        "amp" -> "&"
        "lt" -> "<"
        "gt" -> ">"
        "quot" -> "\""
        "apos" -> "'"
        "nbsp" -> " "
        else -> {
            val code = if (e[1] == 'x') e.drop(2).toIntOrNull(16) else e.drop(1).toIntOrNull()
            code?.takeIf(Character::isValidCodePoint)?.let { String(Character.toChars(it)) } ?: m.value
        }
    }
}

fun parseSearchResult(body: String): List<SeasonItem> =
    AppJson.decodeFromJsonElement(AppJson.parseToJsonElement(body).jsonObject["result"] ?: JsonArray(emptyList()))
