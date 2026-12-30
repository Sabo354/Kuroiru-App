package app.kuroiru.client.data

import android.util.AtomicFile
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import java.io.File

/**
 * The account session, in one private file. Kuroiru hands out a new session id with every account answer, so each one
 * has to be on disk before the next request, and an answer for a signed-out visitor must never replace a working id.
 * Only [AccountApi] uses it, one request at a time.
 */
class Session(file: File) : CookieJar {
    private val store = AtomicFile(file)
    private var saved: Map<String, String> = if (file.exists()) parse(store.readFully().decodeToString()) else emptyMap()
    private var offered: Map<String, String>? = null

    /** [header] is the form CookieManager returns: "a=1; b=2". */
    private fun parse(header: String) = header.split(';').filter { '=' in it }.associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> = saved.mapNotNull { (k, v) -> Cookie.parse(url, "$k=$v") }

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val now = System.currentTimeMillis()
        offered = cookies.fold(offered ?: saved) { all, c -> if (c.expiresAt < now) all - c.name else all + (c.name to c.value) }
    }

    /** The answer was for the signed-in user: keep the id that came with it. */
    @Synchronized
    fun accept() {
        offered?.let(::write)
        offered = null
    }

    @Synchronized
    fun discard() { offered = null }

    /** Tries out the cookies of the sign-in page; returns the ones before, for [restore]. */
    @Synchronized
    fun adopt(header: String): Map<String, String> = saved.also { write(parse(header)) }

    @Synchronized
    fun restore(before: Map<String, String>) = write(before)

    fun clear() = restore(emptyMap())

    private fun write(next: Map<String, String>) {
        offered = null
        if (next == saved) return
        val out = store.startWrite()
        try {
            out.write(next.entries.joinToString("; ") { "${it.key}=${it.value}" }.encodeToByteArray())
            store.finishWrite(out)
        } catch (e: java.io.IOException) {
            store.failWrite(out)
            throw e
        }
        saved = next
    }
}
