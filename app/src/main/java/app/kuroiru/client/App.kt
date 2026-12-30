package app.kuroiru.client

import android.app.Application
import app.kuroiru.client.data.AccountApi
import app.kuroiru.client.data.Entry
import app.kuroiru.client.data.KuroiruApi
import app.kuroiru.client.data.Library
import app.kuroiru.client.data.LibraryState
import app.kuroiru.client.data.SITE
import app.kuroiru.client.data.Session
import app.kuroiru.client.data.Sync
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.File

class App : Application(), SingletonImageLoader.Factory {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val api by lazy { KuroiruApi(cacheDir) }
    val library by lazy { Library.open(this) }
    val sync by lazy { Sync(library, AccountApi(api.http, Session(File(noBackupFilesDir, "session")), SITE.toHttpUrl())) }

    /** Fetches the account's list, then sends every later change shortly after it is made. */
    fun startSync() = started

    private val started by lazy {
        scope.launch {
            sync.run(pull = true)
            library.state.map { it.takeIf(LibraryState::pending)?.let { s -> s.entries.filter(Entry::dirty) to s.removed } }
                .distinctUntilChanged()
                .collectLatest {
                    if (it != null) {
                        delay(1500)
                        sync.run(pull = false)
                    }
                }
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { api.http })) }
        .crossfade(true)
        .build()
}
