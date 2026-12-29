package app.kuroiru.client.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kuroiru.client.BuildConfig
import app.kuroiru.client.R
import app.kuroiru.client.WebCookies
import app.kuroiru.client.data.Failure
import app.kuroiru.client.data.SITE
import app.kuroiru.client.data.SyncState
import app.kuroiru.client.notify.canNotify
import app.kuroiru.client.notify.scheduleAlerts
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(onBack: () -> Unit, onSignIn: () -> Unit) {
    val sync = LocalSync.current
    val syncing by sync.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val library = LocalLibrary.current
    val state by library.state.collectAsStateWithLifecycle()
    var denied by remember { mutableStateOf(state.alerts && !canNotify(context)) }

    fun turn(on: Boolean) {
        library.update { it.copy(alerts = on) }
        scheduleAlerts(context, on)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        if (granted) turn(true)
    }

    Column(Modifier.fillMaxSize()) {
        BackHeader(stringResource(R.string.settings), onBack)
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Row(
                Modifier.fillMaxWidth().toggleable(state.alerts, role = Role.Switch) { on ->
                    when {
                        !on || canNotify(context) -> { denied = false; turn(on) }
                        Build.VERSION.SDK_INT >= 33 -> ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else -> denied = true
                    }
                }.padding(16.dp),
                Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.notif_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.notif_desc), color = Muted, style = MaterialTheme.typography.bodyMedium)
                    if (denied) Text(stringResource(R.string.notif_denied), color = Rose, style = MaterialTheme.typography.bodyMedium)
                }
                Switch(state.alerts, null)
            }
            SectionHead(stringResource(R.string.account))
            Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
                val name = state.account
                Text(if (name == null) stringResource(R.string.account_none) else stringResource(R.string.account_as, name), style = MaterialTheme.typography.bodyMedium)
                SyncNotice(syncing)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (name == null || syncing == SyncState.Expired) Button(onSignIn) { Text(stringResource(R.string.sign_in)) }
                    if (name != null) {
                        if (syncing != SyncState.Expired) OutlinedButton({ scope.launch { sync.run(pull = true) } }, enabled = syncing != SyncState.Running) { Text(stringResource(R.string.sync_now)) }
                        TextButton({ scope.launch { sync.signOut(); WebCookies.clear() } }) { Text(stringResource(R.string.sign_out)) }
                    }
                }
            }
            SectionHead(stringResource(R.string.about))
            Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.about_text), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.version, BuildConfig.VERSION_NAME), color = Muted, style = MaterialTheme.typography.bodySmall)
                OutlinedButton({ context.openUrl("$SITE/p/about.html") }) { Text("kuroiru.co") }
            }
        }
    }
}

/** Says why the list and the account may differ; silent while all is well. */
@Composable
fun SyncNotice(state: SyncState, modifier: Modifier = Modifier) {
    val text = when (state) {
        SyncState.Idle -> return
        SyncState.Running -> stringResource(R.string.sync_running)
        SyncState.Expired -> stringResource(R.string.sync_expired)
        is SyncState.Rejected -> stringResource(R.string.sync_rejected, state.message)
        is SyncState.Failed -> stringResource(if (state.why == Failure.DATA) R.string.err_data else R.string.sync_failed)
    }
    Text(text, modifier, color = if (state == SyncState.Running) Muted else Rose, style = MaterialTheme.typography.bodyMedium)
}
