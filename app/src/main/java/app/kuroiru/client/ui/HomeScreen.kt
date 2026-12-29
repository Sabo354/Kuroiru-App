package app.kuroiru.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kuroiru.client.R
import app.kuroiru.client.data.Airing
import app.kuroiru.client.data.Featured
import app.kuroiru.client.data.HomeData
import app.kuroiru.client.data.Kind
import app.kuroiru.client.data.Title
import app.kuroiru.client.data.Trend
import app.kuroiru.client.data.catchUp
import app.kuroiru.client.data.imageUrl
import app.kuroiru.client.data.splitSchedule
import app.kuroiru.client.data.toTitle
import app.kuroiru.client.data.unescape
import coil3.compose.AsyncImage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(onSettings: () -> Unit) {
    val api = LocalApi.current
    val library by LocalLibrary.current.state.collectAsStateWithLifecycle()
    var refreshing by remember { mutableStateOf(false) }
    val home = rememberLoad("home") { retry -> try { api.home(fresh = retry) } finally { refreshing = false } }
    val featured = rememberLoad("featured") { api.featured() }
    var daily by rememberSaveable { mutableStateOf(false) }
    val today = rememberLoad(daily) { if (daily) api.trendingToday() else emptyList() }

    PullToRefreshBox(refreshing, { refreshing = true; home.reload(); featured.reload() }, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text("Kuroiru", style = MaterialTheme.typography.headlineSmall)
                    IconButton(onSettings) { Icon(Icons.Default.Settings, stringResource(R.string.settings), tint = Muted) }
                }
            }
            (featured.state as? Load.Ready)?.value?.takeIf { it.isNotEmpty() }?.let { item { FeaturedPager(it) } }
            when (val s = home.state) {
                is Load.Ready -> homeSections(s.value, library.entries.let { catchUp(it, s.value.airing) }, daily, { daily = it }, today)
                else -> item { Loaded(home) {} }
            }
        }
    }
}

private fun LazyListScope.homeSections(
    data: HomeData,
    behind: List<Pair<app.kuroiru.client.data.Entry, Int>>,
    daily: Boolean,
    setDaily: (Boolean) -> Unit,
    today: Loader<List<Trend>>,
) {
    if (behind.isNotEmpty()) item {
        SectionHead(stringResource(R.string.catch_up))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(behind, { it.first.id }) { (e, n) ->
                PosterCard(Title(e.id, Kind.ANIME, e.name, e.picture), Modifier.width(132.dp), stringResource(R.string.new_eps, n), Leaf) {
                    Text("${e.progress}/${e.total ?: "?"}", color = Muted, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
    item {
        val now = LocalClock.current ?: remember(data) { System.currentTimeMillis() / 1000 }
        val split = remember(data, now) { splitSchedule(data.airing, now) }
        Column {
            AiringRow(stringResource(R.string.upcoming), split.upcoming)
            AiringRow(stringResource(R.string.recent), split.recent, released = true)
        }
    }
    item {
        SectionHead(stringResource(R.string.trending)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!daily, { setDaily(false) }, { Text(stringResource(R.string.weekly)) })
                FilterChip(daily, { setDaily(true) }, { Text(stringResource(R.string.daily)) })
            }
        }
    }
    if (daily && today.state !is Load.Ready) {
        item { Loaded(today) {} }
    } else {
        val trends = if (daily) (today.state as Load.Ready).value else data.popular
        itemsIndexed(trends.take(20), { _, t -> t.malid }) { i, t -> TrendRow(i + 1, t, daily) }
    }
}

@Composable
private fun AiringRow(head: String, list: List<Airing>, released: Boolean = false) {
    if (list.isEmpty()) return
    SectionHead(head)
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(list, { it.malid }) { a ->
            PosterCard(a.toTitle(), Modifier.width(132.dp), "${a.lastep.coerceAtLeast(0)}/${a.totalep ?: "?"}") {
                if (released) Text(ago(nowSeconds() - a.time), color = Muted, style = MaterialTheme.typography.labelMedium) else Countdown(a.time)
            }
        }
    }
}

@Composable
private fun ago(seconds: Long): String =
    android.text.format.DateUtils.getRelativeTimeSpanString(-seconds * 1000, 0, android.text.format.DateUtils.HOUR_IN_MILLIS).toString()

@Composable
private fun TrendRow(rank: Int, t: Trend, daily: Boolean) = TitleRow(
    t.toTitle(),
    leading = { Text("$rank", Modifier.width(24.dp), color = if (rank <= 3) Mist else Muted, style = MaterialTheme.typography.titleLarge, maxLines = 1) },
    detail = {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.views, fullNumber(t.hits)), color = Muted, style = MaterialTheme.typography.labelMedium)
            Stats(t.score, t.members)
        }
    },
    trailing = {
        if (!daily && t.change != 0) Text(
            if (t.change > 0) "▲ ${t.change}" else "▼ ${-t.change}",
            color = if (t.change > 0) Leaf else Rose, style = MaterialTheme.typography.labelMedium,
        )
    },
)

@Composable
private fun FeaturedPager(list: List<Featured>) {
    val open = LocalOpen.current
    val pager = rememberPagerState { list.size }
    Column {
        HorizontalPager(pager, contentPadding = PaddingValues(horizontal = 16.dp), pageSpacing = 10.dp) { i ->
            val f = list[i]
            Box(
                Modifier.fillMaxWidth().height(196.dp).background(Panel, MaterialTheme.shapes.large)
                    .clickable { open(Title(f.malid, Kind.ANIME, f.title.unescape(), f.img)) },
            ) {
                AsyncImage(imageUrl(f.img), null, Modifier.matchParentSize().alpha(0.28f), contentScale = ContentScale.Crop)
                Box(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(Color(0x66151515), Ink))))
                Row(Modifier.padding(12.dp), Arrangement.spacedBy(14.dp)) {
                    Cover(f.img, Modifier.fillMaxHeight().aspectRatio(0.71f))
                    Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) {
                        Text(f.title.unescape(), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
                        Stats(f.score?.content?.toDoubleOrNull(), 0)
                        Text(f.desc.unescape(), Modifier.weight(1f, fill = false), maxLines = 4, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                        Text(f.genres, color = Mist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)) {
            repeat(list.size) { Box(Modifier.size(if (it == pager.currentPage) 14.dp else 5.dp, 5.dp).background(if (it == pager.currentPage) Mist else PanelHigh, CircleShape)) }
        }
    }
}
