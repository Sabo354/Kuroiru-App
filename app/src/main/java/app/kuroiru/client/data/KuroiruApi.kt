package app.kuroiru.client.data

import android.util.Log
import app.kuroiru.client.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

enum class Failure { NETWORK, BUSY, MISSING, DATA }

class ApiException(val failure: Failure, cause: Throwable? = null) : Exception(failure.name, cause)

class KuroiruApi(cacheDir: File, private val base: HttpUrl = SITE.toHttpUrl(), private val retryDelayMs: Long = 1500) {
    val http: OkHttpClient = OkHttpClient.Builder()
        .cache(Cache(File(cacheDir, "http"), 30L * 1024 * 1024))
        .callTimeout(25, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", "KuroiruAndroid/${BuildConfig.VERSION_NAME}").build())
        }
        .addNetworkInterceptor { chain ->
            // The site rate-limits, so keep successful answers for a while instead of asking again.
            val request = chain.request()
            val response = chain.proceed(request)
            if (!response.isSuccessful || request.url.host != base.host) return@addNetworkInterceptor response
            val seconds = if (request.url.encodedPath == "/app") 600 else 3600
            response.newBuilder().removeHeader("Pragma").removeHeader("Vary").removeHeader("Expires").removeHeader("Set-Cookie")
                .header("Cache-Control", "public, max-age=$seconds").build()
        }
        .build()

    suspend fun home(fresh: Boolean = false): HomeData = get("app", fresh = fresh) { parseHomePage(it) }
    suspend fun featured(): List<Featured> = get("data/public/featuredlist.json") { AppJson.decodeFromString(it) }
    suspend fun trendingToday(): List<Trend> = get("data/public/quick/trendtoday.json") { AppJson.decodeFromString(it) }
    suspend fun detail(kind: Kind, id: Int): Detail = get("api/${kind.name.lowercase()}/$id") { AppJson.decodeFromString(it) }

    suspend fun search(kind: Kind, query: String): List<Title> =
        get("backend/searchget", if (kind == Kind.ANIME) "q" to query else "manga-q" to query) { body ->
            AppJson.decodeFromString<List<SearchHit>>(body).map { it.toTitle(kind) }
        }

    suspend fun season(year: Int, season: String): List<SeasonItem> = get("data/public/seasons/$year/$season.json") { body ->
        AppJson.decodeFromString<SeasonPage>(body).anime.filter { !it.r18 && !it.kids && !it.continuing }
    }

    suspend fun byTag(tag: String): List<Title> =
        get("backend/searchget", (if (tag in Genres) "genres" else "tags") to tag) { body ->
            parseSearchResult(body).filter { !it.r18 }.map { it.toTitle() }
        }

    suspend fun similar(id: Int): List<Similar> = optional { get("data/public/similar/$id.json") { AppJson.decodeFromString(it) } }

    suspend fun series(detail: Detail): List<SeriesItem> {
        val group = detail.groupID?.contentOrNull?.takeIf { it.isNotBlank() && it != "0" } ?: return emptyList()
        return optional { get("data/public/series/$group.json") { AppJson.decodeFromString<Series>(it).items } }
    }

    /** Extras many titles simply do not have; a missing file is an empty list, not an error. */
    private suspend fun <T> optional(block: suspend () -> List<T>): List<T> =
        try { block() } catch (e: ApiException) { if (e.failure == Failure.MISSING) emptyList() else throw e }

    private suspend fun <T> get(path: String, query: Pair<String, String>? = null, fresh: Boolean = false, parse: (String) -> T): T =
        withContext(Dispatchers.IO) {
            val url = base.newBuilder().addPathSegments(path).apply { query?.let { addQueryParameter(it.first, it.second) } }.build()
            val request = Request.Builder().url(url).apply { if (fresh) cacheControl(CacheControl.FORCE_NETWORK) }.build()
            val body = fetch(request)
            try { parse(body) } catch (e: Exception) { throw ApiException(Failure.DATA, e) }
        }

    private suspend fun fetch(request: Request): String {
        repeat(3) { attempt ->
            val code = try {
                http.newCall(request).execute().use { if (it.isSuccessful) return it.body.string() else it.code }
            } catch (e: IOException) {
                Log.w("Kuroiru", "${request.url.encodedPath} failed", e)
                return stale(request) ?: throw ApiException(Failure.NETWORK, e)
            }
            when {
                code == 404 -> throw ApiException(Failure.MISSING)
                code != 429 -> return stale(request) ?: throw ApiException(Failure.NETWORK)
                attempt < 2 -> delay(retryDelayMs * (attempt + 1))
            }
        }
        return stale(request) ?: throw ApiException(Failure.BUSY)
    }

    /** Whatever was loaded last, however old, so the app stays usable offline. */
    private fun stale(request: Request): String? = runCatching {
        http.newCall(request.newBuilder().cacheControl(CacheControl.FORCE_CACHE).build()).execute()
            .use { if (it.isSuccessful) it.body.string() else null }
    }.getOrNull()
}

@kotlinx.serialization.Serializable
private data class SeasonPage(val anime: List<SeasonItem> = emptyList())
