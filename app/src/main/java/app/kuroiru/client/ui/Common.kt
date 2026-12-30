package app.kuroiru.client.ui

import android.content.Context
import android.content.Intent
import android.icu.text.RelativeDateTimeFormatter
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import app.kuroiru.client.R
import app.kuroiru.client.data.ApiException
import app.kuroiru.client.data.Failure
import app.kuroiru.client.data.Kind
import app.kuroiru.client.data.KuroiruApi
import app.kuroiru.client.data.Library
import app.kuroiru.client.data.Status
import app.kuroiru.client.data.Sync
import app.kuroiru.client.data.Title
import app.kuroiru.client.data.imageUrl
import app.kuroiru.client.data.secondsUntil
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import java.text.NumberFormat
import java.util.Locale

val LocalApi = staticCompositionLocalOf<KuroiruApi> { error("no api") }
val LocalLibrary = staticCompositionLocalOf<Library> { error("no library") }
val LocalSync = staticCompositionLocalOf<Sync> { error("no sync") }
val LocalOpen = staticCompositionLocalOf<(Title) -> Unit> { error("no navigator") }

/** Fixed in tests; null means the real clock. */
val LocalClock = compositionLocalOf<Long?> { null }

sealed interface Load<out T> {
    data object Busy : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
    data class Failed(val why: Failure) : Load<Nothing>
}

class Loader<T>(val state: Load<T>, val reload: () -> Unit)

/** Loads on first show and when [key] changes; the HTTP cache makes coming back to a screen instant. */
@Composable
fun <T> rememberLoad(key: Any?, load: suspend (retry: Boolean) -> T): Loader<T> {
    var attempt by remember(key) { mutableIntStateOf(0) }
    var state by remember(key) { mutableStateOf<Load<T>>(Load.Busy) }
    LaunchedEffect(key, attempt) {
        if (state is Load.Failed) state = Load.Busy
        val next = try { Load.Ready(load(attempt > 0)) } catch (e: ApiException) { Load.Failed(e.failure) }
        // A failed refresh keeps the content that is already on screen.
        if (next is Load.Ready || state !is Load.Ready) state = next
    }
    return Loader(state) { attempt++ }
}

@Composable
fun <T> Loaded(loader: Loader<T>, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    when (val s = loader.state) {
        Load.Busy -> Box(modifier.fillMaxWidth().heightIn(min = 180.dp), Alignment.Center) { CircularProgressIndicator(strokeWidth = 3.dp) }
        is Load.Failed -> Notice(
            stringResource(
                when (s.why) {
                    Failure.NETWORK -> R.string.err_network
                    Failure.BUSY -> R.string.err_busy
                    Failure.MISSING -> R.string.err_missing
                    Failure.DATA -> R.string.err_data
                },
            ),
            modifier,
        ) { if (s.why != Failure.MISSING) Button(loader.reload) { Text(stringResource(R.string.retry)) } }
        is Load.Ready -> content(s.value)
    }
}

@Composable
fun Notice(text: String, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) = Column(
    modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
    Arrangement.spacedBy(16.dp),
    Alignment.CenterHorizontally,
) {
    Text(text, color = Muted, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
    action()
}

@Composable
fun SectionHead(text: String, modifier: Modifier = Modifier, count: Int? = null, trailing: @Composable RowScope.() -> Unit = {}) = Row(
    modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 20.dp, bottom = 8.dp).heightIn(min = 36.dp),
    Arrangement.SpaceBetween,
    Alignment.CenterVertically,
) {
    Text(
        buildAnnotatedString {
            append(text)
            if (count != null) withStyle(SpanStyle(color = Muted, fontWeight = FontWeight.Normal)) { append("  $count") }
        },
        Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge,
    )
    trailing()
}

@Composable
fun Cover(path: String?, modifier: Modifier = Modifier) = AsyncImage(
    imageUrl(path), null, modifier.clip(RoundedCornerShape(4.dp)).background(PanelHigh), contentScale = ContentScale.Crop,
)

@Composable
fun Stats(score: Double?, members: Int, modifier: Modifier = Modifier, color: Color = Muted) =
    Row(modifier, Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
        Icon(Icons.Default.Star, null, Modifier.size(12.dp), color)
        Text(score?.takeIf { it > 0 }?.let { String.format(Locale.ROOT, "%.2f", it) } ?: "–", color = color, style = MaterialTheme.typography.labelSmall)
        if (members > 0) {
            Spacer(Modifier.width(3.dp))
            Icon(Icons.Default.Person, null, Modifier.size(12.dp), color)
            Text(shortNumber(members), color = color, style = MaterialTheme.typography.labelSmall)
        }
    }

/** Laid out like the site's cards: badge or score top left, episodes bottom right, progress along the lower edge. */
@Composable
fun PosterCard(
    title: Title,
    modifier: Modifier = Modifier,
    episodes: String? = null,
    badge: String? = null,
    ready: Boolean = false,
    progress: Float = 0f,
    aired: Float = 0f,
    footer: @Composable () -> Unit = {},
) {
    val open = LocalOpen.current
    Column(modifier.clip(RoundedCornerShape(6.dp)).background(Panel).clickable { open(title) }) {
        Box {
            Cover(title.picture, Modifier.fillMaxWidth().aspectRatio(0.71f))
            if (badge != null) {
                Text(badge, Modifier.background(Sun).padding(horizontal = 7.dp, vertical = 2.dp), color = Color.Black, style = MaterialTheme.typography.labelMedium)
            } else if (title.score != null || title.members > 0) {
                Stats(title.score, title.members, Modifier.background(Shade, RoundedCornerShape(bottomEnd = 4.dp)).padding(horizontal = 6.dp, vertical = 3.dp), Paper)
            }
            if (episodes != null) {
                Text(
                    episodes,
                    Modifier.align(Alignment.BottomEnd).background(if (ready) Ready else Shade, RoundedCornerShape(topStart = 4.dp)).padding(horizontal = 7.dp, vertical = 2.dp),
                    color = Paper, style = MaterialTheme.typography.labelMedium,
                )
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
            Text(title.name, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge)
            footer()
        }
        if (progress > 0 || aired > 0) Box(Modifier.fillMaxWidth().height(4.dp)) {
            Box(Modifier.fillMaxWidth(aired).height(4.dp).background(AiredBar))
            Box(Modifier.fillMaxWidth(progress).height(4.dp).background(SeenBar))
        }
    }
}

@Composable
fun TitleRow(
    title: Title,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    padding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
    detail: @Composable () -> Unit = { if (title.sub.isNotBlank()) Text(title.sub, color = Muted, style = MaterialTheme.typography.bodySmall) },
    trailing: @Composable () -> Unit = {},
) {
    val open = LocalOpen.current
    Row(modifier.fillMaxWidth().clickable { open(title) }.padding(padding), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        leading?.invoke()
        Cover(title.picture, Modifier.width(48.dp).aspectRatio(0.71f))
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Text(title.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            detail()
        }
        trailing()
    }
}

@Composable
fun nowSeconds(): Long {
    LocalClock.current?.let { return it }
    val now by produceState(System.currentTimeMillis() / 1000) {
        while (true) {
            delay(1000)
            value = System.currentTimeMillis() / 1000
        }
    }
    return now
}

@Composable
fun Countdown(time: Long) {
    val left = secondsUntil(time, nowSeconds())
    Text(
        when (left) {
            null -> stringResource(R.string.unknown)
            0L -> stringResource(R.string.just_released)
            in 0L..<86_400L -> duration(left)
            else -> (left / 86_400).toInt().let { pluralStringResource(R.plurals.in_days, it, it) }
        },
        color = if (left != null && left < 86_400) Leaf else Muted,
        style = MaterialTheme.typography.labelMedium,
    )
}

fun duration(s: Long): String = when {
    s >= 86_400 -> "${s / 86_400}d ${s % 86_400 / 3600}h"
    s >= 3600 -> "${s / 3600}h ${s % 3600 / 60}m ${s % 60}s"
    else -> "${s / 60}m ${s % 60}s"
}

fun shortNumber(n: Int): String = when {
    n >= 1_000_000 -> String.format(Locale.getDefault(), "%.1fM", n / 1e6)
    n >= 1000 -> "${n / 1000}K"
    else -> "$n"
}

fun fullNumber(n: Int): String = NumberFormat.getIntegerInstance().format(n)

@StringRes
fun Status.label(kind: Kind): Int = when (this) {
    Status.WATCHING -> if (kind == Kind.ANIME) R.string.st_watching else R.string.st_reading
    Status.PLANNED -> R.string.st_planned
    Status.ONHOLD -> R.string.st_onhold
    Status.FINISHED -> R.string.st_finished
    Status.DROPPED -> R.string.st_dropped
}

fun Context.openUrl(url: String) {
    if (!url.startsWith("https://") && !url.startsWith("http://")) return
    try {
        startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (_: android.content.ActivityNotFoundException) {
        Toast.makeText(this, url, Toast.LENGTH_LONG).show()
    }
}

/** "8 days ago" in the phone's language. */
fun ago(time: Long, now: Long): String {
    val s = (now - time).coerceAtLeast(0)
    val (n, unit) = when {
        s < 3600 -> s / 60 to RelativeDateTimeFormatter.RelativeUnit.MINUTES
        s < 86_400 -> s / 3600 to RelativeDateTimeFormatter.RelativeUnit.HOURS
        s < 30 * 86_400 -> s / 86_400 to RelativeDateTimeFormatter.RelativeUnit.DAYS
        s < 365 * 86_400 -> s / (30 * 86_400) to RelativeDateTimeFormatter.RelativeUnit.MONTHS
        else -> s / (365 * 86_400) to RelativeDateTimeFormatter.RelativeUnit.YEARS
    }
    return RelativeDateTimeFormatter.getInstance().format(n.toDouble(), RelativeDateTimeFormatter.Direction.LAST, unit)
}
