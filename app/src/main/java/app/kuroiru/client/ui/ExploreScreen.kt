package app.kuroiru.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kuroiru.client.R
import app.kuroiru.client.data.Genres
import app.kuroiru.client.data.Kind
import app.kuroiru.client.data.Themes
import app.kuroiru.client.data.Title
import app.kuroiru.client.data.toTitle
import kotlinx.coroutines.delay
import java.time.LocalDate

@Composable
fun ExploreScreen(onSeason: () -> Unit, onTag: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf(Kind.ANIME) }
    var query by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    LaunchedEffect(text) {
        // Search while typing, but only once the user pauses: the site limits requests.
        if (text.trim().length >= 2) delay(600)
        query = text.trim().takeIf { it.length >= 2 }.orEmpty().take(100)
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        OutlinedTextField(
            text, { text = it },
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
            placeholder = { Text(stringResource(R.string.search_hint)) },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = { if (text.isNotEmpty()) IconButton({ text = "" }) { Icon(Icons.Default.Close, stringResource(R.string.clear)) } },
            singleLine = true,
            shape = MaterialTheme.shapes.large,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        )
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), Arrangement.spacedBy(8.dp)) {
            FilterChip(kind == Kind.ANIME, { kind = Kind.ANIME }, { Text(stringResource(R.string.anime)) })
            FilterChip(kind == Kind.MANGA, { kind = Kind.MANGA }, { Text(stringResource(R.string.manga)) })
        }
        if (query.isEmpty()) Browse(onSeason, onTag) else Results(kind, query)
    }
}

@Composable
private fun Results(kind: Kind, query: String) {
    val api = LocalApi.current
    val library = LocalLibrary.current
    val open = LocalOpen.current
    val hits = rememberLoad(kind to query) { api.search(kind, query) }
    Loaded(hits) { list ->
        if (list.isEmpty()) {
            Notice(stringResource(R.string.no_result, query))
        } else {
            androidx.compose.runtime.CompositionLocalProvider(LocalOpen provides { library.remember(it); open(it) }) {
                LazyColumn(Modifier.fillMaxSize()) { items(list, { it.id }) { TitleRow(it) } }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Browse(onSeason: () -> Unit, onTag: (String) -> Unit) {
    val library = LocalLibrary.current
    val state by library.state.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().background(Panel, MaterialTheme.shapes.large).clickable(onClick = onSeason).padding(16.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.DateRange, null, tint = Mist)
                Text(stringResource(R.string.seasons), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Muted)
            }
        }
        if (state.searches.isNotEmpty()) {
            item {
                SectionHead(stringResource(R.string.recent_search)) {
                    TextButton({ library.update { it.copy(searches = emptyList()) } }) { Text(stringResource(R.string.clear)) }
                }
            }
            items(state.searches.take(4), { "${it.kind}${it.id}" }) { TitleRow(it) }
        }
        for ((head, tags) in listOf(R.string.genres to Genres, R.string.themes to Themes)) item {
            SectionHead(stringResource(head))
            FlowRow(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
                tags.forEach { SuggestionChip({ onTag(it) }, { Text(it) }) }
            }
        }
    }
}

@Composable
fun BackHeader(text: String, onBack: () -> Unit, trailing: @Composable () -> Unit = {}) =
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
        Text(text, Modifier.weight(1f).padding(horizontal = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
        trailing()
    }

@Composable
fun TagScreen(tag: String, onBack: () -> Unit) {
    val api = LocalApi.current
    val titles = rememberLoad(tag) { api.byTag(tag) }
    Column(Modifier.fillMaxSize()) {
        BackHeader(tag, onBack)
        Loaded(titles) { SortedGrid(it) }
    }
}

private val SeasonNames = listOf("winter", "spring", "summer", "fall")
private val SeasonLabels = listOf(R.string.winter, R.string.spring, R.string.summer, R.string.fall)

fun currentQuarter() = LocalDate.now().let { it.year * 4 + (it.monthValue - 1) / 3 }

@Composable
fun seasonName(quarter: Int) = "${stringResource(SeasonLabels[quarter % 4])} ${quarter / 4}"

@Composable
fun SeasonScreen(onBack: () -> Unit) {
    val api = LocalApi.current
    // One number per quarter makes stepping across years trivial.
    var quarter by rememberSaveable { mutableIntStateOf(currentQuarter()) }
    val titles = rememberLoad(quarter) { api.season(quarter / 4, SeasonNames[quarter % 4]) }
    Column(Modifier.fillMaxSize()) {
        BackHeader(seasonName(quarter), onBack) {
            IconButton({ quarter-- }, enabled = quarter > 1970 * 4) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.prev_season)) }
            IconButton({ quarter++ }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.next_season)) }
        }
        Loaded(titles) { list -> SortedGrid(remember(list) { list.map { it.toTitle() } }) }
    }
}

private enum class Sort(val label: Int, val order: Comparator<Title>) {
    POPULAR(R.string.sort_pop, compareByDescending { it.members }),
    SCORE(R.string.sort_score, compareByDescending { it.score ?: 0.0 }),
    NEW(R.string.sort_new, compareByDescending { it.date }),
    AZ(R.string.sort_az, compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }),
}

@Composable
private fun SortedGrid(titles: List<Title>) {
    var sort by rememberSaveable { mutableStateOf(Sort.POPULAR) }
    var type by rememberSaveable { mutableStateOf<String?>(null) }
    val types = remember(titles) { titles.groupingBy { it.type }.eachCount().filterKeys { it.isNotEmpty() }.entries.sortedByDescending { it.value }.map { it.key } }
    val shown = remember(titles, sort, type) { titles.filter { type == null || type !in types || it.type == type }.distinctBy { it.id }.sortedWith(sort.order) }
    LazyVerticalGrid(
        GridCells.Adaptive(108.dp), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    Sort.entries.forEach { FilterChip(sort == it, { sort = it }, { Text(stringResource(it.label)) }) }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    FilterChip(type == null || type !in types, { type = null }, { Text(stringResource(R.string.all)) })
                    types.forEach { FilterChip(type == it, { type = it }, { Text(it) }) }
                }
                Text(stringResource(R.string.results, shown.size), Modifier.padding(top = 4.dp), color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        items(shown, { it.id }) { t ->
            PosterCard(t) { Text(t.sub, color = Muted, maxLines = 1, style = MaterialTheme.typography.labelSmall) }
        }
    }
}
