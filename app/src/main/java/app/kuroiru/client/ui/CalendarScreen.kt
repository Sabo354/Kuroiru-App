package app.kuroiru.client.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kuroiru.client.R
import app.kuroiru.client.data.Kind
import app.kuroiru.client.data.Slot
import app.kuroiru.client.data.toTitle
import app.kuroiru.client.data.weekCalendar
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale

@Composable
fun CalendarScreen() {
    val api = LocalApi.current
    val library by LocalLibrary.current.state.collectAsStateWithLifecycle()
    val home = rememberLoad("home") { api.home(fresh = it) }
    var mine by rememberSaveable { mutableStateOf(false) }
    val now = nowSeconds()
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize()) {
        SectionHead(stringResource(R.string.nav_calendar)) {
            FilterChip(mine, { mine = !mine }, { Text(stringResource(R.string.only_mine)) }, Modifier.padding(end = 8.dp))
        }
        Loaded(home) { data ->
            val ids = library.entries.filter { it.kind == Kind.ANIME }.mapTo(HashSet()) { it.id }
            // Regroup once a minute, not on every clock tick.
            val days = remember(data, mine, ids, now / 60) {
                weekCalendar(if (mine) data.airing.filter { it.malid in ids } else data.airing, now, ZoneId.systemDefault())
            }
            val pager = rememberPagerState { days.size }
            PrimaryScrollableTabRow(pager.currentPage, edgePadding = 8.dp, containerColor = Ink) {
                days.forEachIndexed { i, (day, slots) ->
                    Tab(pager.currentPage == i, { scope.launch { pager.animateScrollToPage(i) } }, unselectedContentColor = Muted, text = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(dayName(day, i == 0), style = MaterialTheme.typography.labelLarge)
                            Text("${slots.size}", color = Muted, style = MaterialTheme.typography.labelSmall)
                        }
                    })
                }
            }
            HorizontalPager(pager, Modifier.fillMaxSize(), verticalAlignment = Alignment.Top) { page ->
                val slots = days[page].second
                if (slots.isEmpty()) {
                    Notice(stringResource(R.string.cal_empty))
                } else {
                    val nowAt = if (page == 0) slots.indexOfFirst { !it.released }.let { if (it < 0) slots.size else it } else -1
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
                        items(slots.size + if (nowAt >= 0) 1 else 0) { i ->
                            if (i == nowAt) NowLine(now) else SlotRow(slots[if (nowAt in 0..<i) i - 1 else i])
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun dayName(day: LocalDate, today: Boolean) =
    if (today) stringResource(R.string.today) else "${day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())} ${day.dayOfMonth}"

@Composable
private fun clock(seconds: Long): String =
    android.text.format.DateFormat.getTimeFormat(LocalContext.current).format(Date(seconds * 1000))

@Composable
private fun NowLine(now: Long) = Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
    Text("${stringResource(R.string.now)} ${clock(now)}", color = Leaf, style = MaterialTheme.typography.labelMedium)
    HorizontalDivider(Modifier.weight(1f), color = Leaf)
}

@Composable
private fun SlotRow(slot: Slot) = TitleRow(
    slot.item.toTitle(),
    leading = {
        Box(Modifier.width(56.dp)) {
            Text(clock(slot.time), color = if (slot.released) Muted else Leaf, style = MaterialTheme.typography.labelMedium)
        }
    },
    detail = {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (slot.episode > 0) Text(stringResource(R.string.ep_short, slot.episode), color = Mist, style = MaterialTheme.typography.labelMedium)
            Stats(slot.item.score, slot.item.members)
        }
    },
)
