package app.kuroiru.client

import android.webkit.CookieManager
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/** Shares the session between the sign-in page and the app's own requests; WebView stores it privately. */
object WebCookies : CookieJar {
    override fun loadForRequest(url: HttpUrl): List<Cookie> =
        CookieManager.getInstance().getCookie(url.toString()).orEmpty().split(';').mapNotNull { Cookie.parse(url, it.trim()) }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val store = CookieManager.getInstance()
        cookies.forEach { store.setCookie(url.toString(), it.toString()) }
        store.flush()
    }

    fun clear() = CookieManager.getInstance().run {
        removeAllCookies(null)
        flush()
    }
}
