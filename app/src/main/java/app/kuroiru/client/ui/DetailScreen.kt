package app.kuroiru.client.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kuroiru.client.R
import app.kuroiru.client.data.Airs
import app.kuroiru.client.data.Detail
import app.kuroiru.client.data.Entry
import app.kuroiru.client.data.ExplicitGenres
import app.kuroiru.client.data.Kind
import app.kuroiru.client.data.SITE
import app.kuroiru.client.data.SeriesItem
import app.kuroiru.client.data.Similar
import app.kuroiru.client.data.Status
import app.kuroiru.client.data.Title
import app.kuroiru.client.data.imageUrl
import app.kuroiru.client.data.step
import app.kuroiru.client.data.unescape
import coil3.compose.AsyncImage
import java.text.DateFormat
import java.util.Date

@Composable
fun DetailScreen(kind: Kind, id: Int, onBack: () -> Unit, onTag: (String) -> Unit) {
    val api = LocalApi.current
    val context = LocalContext.current
    val detail = rememberLoad(kind to id) { api.detail(kind, id) }
    val url = "$SITE/${kind.name.lowercase()}/$id"
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var editing by rememberSaveable { mutableStateOf(false) }
    val loaded = (detail.state as? Load.Ready)?.value
    val library = LocalLibrary.current
    LaunchedEffect(loaded) {
        if (loaded != null) library.visited(Title(id, kind, loaded.name, loaded.picture, sub = listOfNotNull(loaded.info.type, loaded.info.season).joinToString(" · ")))
    }
    // Extras wait for the title and for the tab that shows them, to keep requests low.
    val similar = rememberLoad(loaded != null && kind == Kind.ANIME) { if (loaded != null && kind == Kind.ANIME) api.similar(id) else emptyList() }
    val wantSeries = tab == 1 && loaded != null && kind == Kind.ANIME
    val series = rememberLoad(wantSeries) { if (wantSeries) api.series(loaded!!) else emptyList() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            Box {
                if (loaded != null) {
                    AsyncImage(imageUrl(loaded.picture), null, Modifier.matchParentSize().alpha(0.3f), contentScale = ContentScale.Crop)
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color(0x66151515), Ink))))
                }
                Column {
                    Row(Modifier.fillMaxWidth().padding(4.dp), Arrangement.SpaceBetween) {
                        IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                        IconButton({
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url)
                            context.startActivity(Intent.createChooser(send, null))
                        }) { Icon(Icons.Default.Share, stringResource(R.string.share)) }
                    }
                    if (loaded != null) Header(kind, id, loaded) { editing = true }
                }
            }
        }
        if (loaded == null) {
            item { Loaded(detail) {} }
        } else {
            item {
                PrimaryTabRow(tab, Modifier.padding(top = 12.dp), containerColor = Ink) {
                    listOf(R.string.tab_info, R.string.tab_related, R.string.tab_more).forEachIndexed { i, label ->
                        Tab(tab == i, { tab = i }, unselectedContentColor = Muted, text = { Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis) })
                    }
                }
            }
            when (tab) {
                0 -> info(kind, loaded, (similar.state as? Load.Ready)?.value.orEmpty(), onTag)
                1 -> related(id, loaded, series)
                else -> more(loaded, url)
            }
        }
    }
    if (editing && loaded != null) TrackSheet(kind, id, loaded) { editing = false }
}

@Composable
private fun Header(kind: Kind, id: Int, d: Detail, onEdit: () -> Unit) {
    val state by LocalLibrary.current.state.collectAsStateWithLifecycle()
    val entry = state.find(kind, id)
    Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Cover(d.picture, Modifier.width(118.dp).aspectRatio(0.71f))
            Column(Modifier.weight(1f), Arrangement.spacedBy(7.dp)) {
                Text(d.name, maxLines = 4, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.headlineSmall)
                if (d.title != d.name) Text(d.title, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                Stats(d.info.score, d.info.member)
                Text(listOfNotNull(d.info.type, d.info.season ?: d.info.pub).joinToString(" · "), color = Mist, style = MaterialTheme.typography.labelMedium)
                NextEpisode(d)
            }
        }
        if (entry == null) {
            Button(onEdit, Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Add, null)
                Text(stringResource(R.string.track), Modifier.padding(start = 8.dp))
            }
        } else {
            FilledTonalButton(onEdit, Modifier.fillMaxWidth()) {
                Text("${stringResource(entry.status.label(kind))} · ${entry.progress}/${entry.total ?: "?"}")
            }
        }
    }
}

@Composable
private fun NextEpisode(d: Detail) {
    val time = d.schedule ?: return
    if (d.status == "Finished Airing") return
    val left = time - nowSeconds()
    if (left > 0) Text(stringResource(R.string.next_ep, (d.lastep ?: 0) + 1, duration(left)), color = Leaf, style = MaterialTheme.typography.labelMedium)
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.info(kind: Kind, d: Detail, similar: List<Similar>, onTag: (String) -> Unit) {
    if (kind == Kind.ANIME) item {
        val context = LocalContext.current
        SectionHead(stringResource(R.string.watch_on))
        if (d.licensed.isEmpty()) {
            Text(stringResource(R.string.no_licensed), Modifier.padding(horizontal = 16.dp), color = Muted, style = MaterialTheme.typography.bodyMedium)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            d.licensed.forEach { FilledTonalButton({ context.openUrl(it.url) }) { Text(it.name) } }
            d.trailer?.let { url ->
                OutlinedButton({ context.openUrl(url) }) {
                    Icon(Icons.Default.PlayArrow, null)
                    Text(stringResource(R.string.trailer), Modifier.padding(start = 4.dp))
                }
            }
        }
    }
    item {
        var open by rememberSaveable { mutableStateOf(false) }
        val text = d.info.synopsis?.unescape()?.takeIf { it.isNotBlank() } ?: stringResource(R.string.no_synopsis)
        SectionHead(stringResource(R.string.synopsis))
        Text(text, Modifier.padding(horizontal = 16.dp), maxLines = if (open) Int.MAX_VALUE else 6, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
        if (text.length > 280) TextButton({ open = !open }, Modifier.padding(horizontal = 4.dp)) { Text(stringResource(if (open) R.string.read_less else R.string.read_more)) }
    }
    item {
        val i = d.info
        val facts = listOf(
            R.string.f_type to i.type,
            R.string.f_status to (d.status ?: i.status),
            R.string.f_episodes to d.episodes?.toString(),
            R.string.f_volumes to i.volumes?.toString(),
            R.string.f_chapters to i.chapters?.toString(),
            R.string.f_aired to i.aired,
            R.string.f_published to i.pub,
            R.string.f_duration to i.duration,
            R.string.f_studio to i.studios.joinToString().ifEmpty { null },
            R.string.f_authors to i.authors.joinToString("\n") { it.name }.ifEmpty { null },
            R.string.f_source to i.source,
            R.string.f_rating to i.rating,
            R.string.f_rank to i.rank?.let { "#${fullNumber(it)}" },
            R.string.f_japanese to d.titleJp,
        ).filter { !it.second.isNullOrBlank() }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp).background(Panel, MaterialTheme.shapes.large).padding(horizontal = 14.dp, vertical = 4.dp)) {
            facts.forEachIndexed { n, (label, value) ->
                if (n > 0) HorizontalDivider()
                Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(label), Modifier.width(116.dp), color = Muted, style = MaterialTheme.typography.bodyMedium)
                    Text(value!!, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
    val genres = d.info.genres.filter { it !in ExplicitGenres }
    for ((head, tags) in listOf(R.string.genres to genres, R.string.tags to d.tags - genres.toSet())) if (tags.isNotEmpty()) item {
        SectionHead(stringResource(head))
        FlowRow(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            // Tag search only covers anime, so manga tags are plain labels there.
            tags.forEach { t -> SuggestionChip({ onTag(t) }, { Text(t) }, enabled = kind == Kind.ANIME) }
        }
    }
    if (similar.isNotEmpty()) item {
        SectionHead(stringResource(R.string.similar))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(similar.take(20), { it.id }) { s ->
                PosterCard(Title(s.id, Kind.ANIME, s.title.unescape(), s.img, s.score, s.member), Modifier.width(124.dp))
            }
        }
    }
}

private fun LazyListScope.related(id: Int, d: Detail, series: Loader<List<SeriesItem>>) {
    val items = (series.state as? Load.Ready)?.value.orEmpty().filter { it.id != id }
    val known = items.mapTo(HashSet()) { it.id }
    val relationOf = d.relations.flatMap { (rel, list) -> list.filter { it.type == "anime" }.map { it.id to rel } }.toMap()
    if (series.state !is Load.Ready) item { Loaded(series) {} }
    items(items, { "s${it.id}" }) { s ->
        val sub = listOfNotNull(relationOf[s.id], s.type, s.time).joinToString(" · ")
        TitleRow(Title(s.id, Kind.ANIME, (s.english ?: s.title).unescape(), s.image, sub = sub))
    }
    // The series file has covers; relations it leaves out (mostly manga) follow below.
    for ((relation, list) in d.relations) {
        val rest = list.filterNot { it.type == "anime" && it.id in known }
        items(rest, { "r$relation${it.type}${it.id}" }) { r ->
            TitleRow(Title(r.id, if (r.type == "manga") Kind.MANGA else Kind.ANIME, r.name.unescape(), r.img, sub = listOfNotNull(relation, r.mediaType).joinToString(" · ")))
        }
    }
    if (series.state is Load.Ready && items.isEmpty() && d.relations.all { it.second.isEmpty() }) item { Notice(stringResource(R.string.related_empty)) }
}

private fun LazyListScope.more(d: Detail, url: String) {
    for ((head, songs) in listOf(R.string.openings to d.op.orEmpty(), R.string.endings to d.ed.orEmpty())) if (songs.isNotEmpty()) item {
        SectionHead(stringResource(head))
        Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            songs.forEach { Text(it.unescape(), style = MaterialTheme.typography.bodyMedium) }
        }
    }
    val news = d.news.orEmpty().sortedByDescending { it.time }.take(12)
    if (news.isNotEmpty()) {
        item { SectionHead(stringResource(R.string.news)) }
        items(news) { n ->
            val context = LocalContext.current
            Column(Modifier.fillMaxWidth().clickable { context.openUrl(n.link) }.padding(horizontal = 16.dp, vertical = 9.dp)) {
                Text(n.title.unescape(), style = MaterialTheme.typography.bodyMedium)
                Text(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(n.time * 1000)), color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    val links = d.links.orEmpty().filter { it.name.isNotBlank() && it.url.startsWith("http") }
    item {
        SectionHead(stringResource(R.string.links))
        val context = LocalContext.current
        Column {
            (listOf(app.kuroiru.client.data.Link(stringResource(R.string.open_site), url)) + links).forEach { l ->
                Text(l.name, Modifier.fillMaxWidth().clickable { context.openUrl(l.url) }.padding(horizontal = 16.dp, vertical = 12.dp), color = Mist, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TrackSheet(kind: Kind, id: Int, d: Detail, onClose: () -> Unit) {
    val library = LocalLibrary.current
    val state by library.state.collectAsStateWithLifecycle()
    val total = (if (kind == Kind.ANIME) d.episodes else d.info.chapters)?.takeIf { it > 0 }
    val saved = state.find(kind, id)
    val entry = (saved ?: Entry(id, kind, d.name)).copy(
        name = d.name, picture = d.picture, total = total,
        airs = if (kind == Kind.ANIME) Airs((d.lastep ?: 0).coerceAtLeast(0), d.schedule ?: 0, d.status == "Finished Airing", d.info.airedint) else null,
    )

    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Panel) {
        TrackForm(entry, saved != null, { next ->
            // Episodes already out when watching starts must not trigger an alert later.
            val started = next.status == Status.WATCHING && saved?.status != Status.WATCHING
            library.put(if (started) next.copy(notified = d.lastep ?: -1) else next)
        }) {
            library.remove(entry)
            onClose()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TrackForm(entry: Entry, saved: Boolean, onSave: (Entry) -> Unit, onRemove: () -> Unit) = Column(
    Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 24.dp), Arrangement.spacedBy(12.dp),
) {
    Text(entry.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Status.entries.forEach { s ->
            FilterChip(saved && entry.status == s, { onSave(entry.copy(status = s)) }, { Text(stringResource(s.label(entry.kind))) })
        }
    }
    if (saved) {
        Stepper(
            stringResource(if (entry.kind == Kind.ANIME) R.string.progress_ep else R.string.progress_ch),
            "${entry.progress} / ${entry.total ?: "?"}", entry.progress > 0, entry.total == null || entry.progress < entry.total,
        ) { onSave(entry.step(it)) }
        Stepper(
            stringResource(R.string.my_score), if (entry.score > 0) "${entry.score} / 10" else stringResource(R.string.no_score), entry.score > 0, entry.score < 10,
        ) { onSave(entry.copy(score = entry.score + it)) }
        TextButton(onRemove) { Text(stringResource(R.string.remove), color = Rose) }
    }
}

@Composable
private fun Stepper(label: String, value: String, canLess: Boolean, canMore: Boolean, onStep: (Int) -> Unit) =
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        val less = stringResource(R.string.minus)
        FilledTonalButton({ onStep(-1) }, Modifier.semantics { contentDescription = less }, enabled = canLess) { Text("−", style = MaterialTheme.typography.titleLarge) }
        Text(value, Modifier.width(76.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.titleMedium)
        FilledTonalButton({ onStep(1) }, enabled = canMore) { Icon(Icons.Default.Add, stringResource(R.string.plus)) }
    }
