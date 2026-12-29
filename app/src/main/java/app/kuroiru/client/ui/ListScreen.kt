package app.kuroiru.client.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kuroiru.client.R
import app.kuroiru.client.data.Entry
import app.kuroiru.client.data.Kind
import app.kuroiru.client.data.Status
import app.kuroiru.client.data.SyncState
import app.kuroiru.client.data.Title
import app.kuroiru.client.data.step
import kotlinx.coroutines.launch

@Composable
fun ListScreen(onSignIn: () -> Unit) {
    val sync = LocalSync.current
    val syncing by sync.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val library = LocalLibrary.current
    val state by library.state.collectAsStateWithLifecycle()
    var kind by rememberSaveable { mutableStateOf(Kind.ANIME) }
    var status by rememberSaveable { mutableStateOf<Status?>(null) }
    val ofKind = state.entries.filter { it.kind == kind }
    val shown = ofKind.filter { status == null || it.status == status }
    Column(Modifier.fillMaxSize()) {
        SectionHead(stringResource(R.string.nav_list)) {
            Row(Modifier.padding(end = 8.dp), Arrangement.spacedBy(8.dp)) {
                FilterChip(kind == Kind.ANIME, { kind = Kind.ANIME }, { Text(stringResource(R.string.anime)) })
                FilterChip(kind == Kind.MANGA, { kind = Kind.MANGA }, { Text(stringResource(R.string.manga)) })
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            FilterChip(status == null, { status = null }, { Text("${stringResource(R.string.all)} ${ofKind.size}") })
            Status.entries.forEach { s ->
                FilterChip(status == s, { status = s }, { Text("${stringResource(s.label(kind))} ${ofKind.count { it.status == s }}") })
            }
        }
        if (state.account != null && kind == Kind.ANIME) Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (syncing == SyncState.Idle) Text(stringResource(R.string.account_as, state.account!!), color = Muted, style = MaterialTheme.typography.bodySmall) else SyncNotice(syncing)
            }
            if (syncing == SyncState.Expired) TextButton(onSignIn) { Text(stringResource(R.string.sign_in)) }
            else IconButton({ scope.launch { sync.run(pull = true) } }, enabled = syncing != SyncState.Running) { Icon(Icons.Default.Refresh, stringResource(R.string.sync_now), tint = Muted) }
        }
        if (state.account != null && kind == Kind.MANGA) Text(stringResource(R.string.manga_local), Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = Muted, style = MaterialTheme.typography.bodySmall)
        if (shown.isEmpty()) {
            Notice(stringResource(R.string.list_empty)) { if (state.account == null) OutlinedButton(onSignIn) { Text(stringResource(R.string.sign_in)) } }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(top = 4.dp)) {
                items(shown, { "${it.kind}${it.id}" }) { e -> EntryRow(e) { library.put(e.step(1)) } }
            }
        }
    }
}

@Composable
private fun EntryRow(e: Entry, onPlus: () -> Unit) = TitleRow(
    Title(e.id, e.kind, e.name, e.picture),
    detail = {
        val score = if (e.score > 0) "  ★ ${e.score}" else ""
        Text("${stringResource(e.status.label(e.kind))}  ${e.progress}/${e.total ?: "?"}$score", color = Muted, style = MaterialTheme.typography.labelMedium)
        val total = e.total ?: 0
        if (total > 0) LinearProgressIndicator({ e.progress / total.toFloat() }, Modifier.fillMaxWidth(), color = Leaf, trackColor = PanelHigh, drawStopIndicator = {})
    },
    trailing = {
        if (e.total == null || e.progress < e.total) {
            FilledTonalIconButton(onPlus) { Icon(Icons.Default.Add, stringResource(R.string.plus)) }
        }
    },
)
