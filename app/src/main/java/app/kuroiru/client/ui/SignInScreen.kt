package app.kuroiru.client.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import app.kuroiru.client.R
import app.kuroiru.client.data.SITE
import kotlinx.coroutines.launch

/** Kuroiru's own sign-in page. The app never sees the password, only the session cookie afterwards. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SignInScreen(onDone: () -> Unit) {
    val sync = LocalSync.current
    val scope = rememberCoroutineScope()
    var host by remember { mutableStateOf("kuroiru.co") }
    var busy by remember { mutableStateOf(true) }
    var web by remember { mutableStateOf<WebView?>(null) }

    BackHandler { if (web?.canGoBack() == true) web?.goBack() else onDone() }
    Column(Modifier.fillMaxSize().imePadding()) {
        BackHeader(stringResource(R.string.sign_in), onDone)
        Text(host, Modifier.padding(horizontal = 16.dp), color = Mist, style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.sign_in_hint), Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = Muted, style = MaterialTheme.typography.bodySmall)
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    setBackgroundColor(android.graphics.Color.rgb(0x15, 0x15, 0x15))
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                            host = url.toUri().host.orEmpty()
                            busy = true
                        }

                        override fun onPageFinished(view: WebView, url: String) {
                            busy = false
                            val at = url.toUri()
                            // Every sign-in route ends on another kuroiru.co page.
                            if (at.host == "kuroiru.co" && at.path != "/signin.html") scope.launch {
                                busy = true
                                if (sync.link()) onDone()
                                busy = false
                            }
                        }
                    }
                    loadUrl("$SITE/signin.html")
                    web = this
                }
            },
            modifier = Modifier.fillMaxSize(),
            onRelease = { it.destroy() },
        )
    }
}
