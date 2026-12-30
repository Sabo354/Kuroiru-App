package app.kuroiru.client.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

@Serializable
data class RemoteUser(val episode: Int = 0, val score: Int = 0, val status: JsonPrimitive? = null, val lastupdate: Long = 0)

@Serializable
data class RemoteItem(
    val id: Int,
    val title: String = "",
    val picture: String? = null,
    val totalep: Int? = null,
    val lastep: Int = 0,
    /** Next episode, unix seconds; 0 when unknown. */
    val schedule: Long = 0,
    /** First air date as 20261002. */
    val time: Int = 0,
    val status: String? = null,
    val user: RemoteUser = RemoteUser(),
) {
    fun airs() = Airs(lastep.coerceAtLeast(0), schedule, status == "Finished Airing", time)
}

/** Who is signed in, and how far each title they are watching has aired. */
class Account(val name: String, val airs: Map<Int, Airs>)

class NotSignedIn : Exception()

/** The site understood the request but refused it, for example an episode that has not aired. */
class Refused(message: String) : Exception(message)

/** Order matters: the site stores a status as its position in this list. */
private val Wire = listOf("watching" to Status.WATCHING, "onhold" to Status.ONHOLD, "planned" to Status.PLANNED, "finished" to Status.FINISHED, "dropped" to Status.DROPPED)

private fun Status.wire() = Wire.first { it.second == this }.first

private fun statusOf(raw: JsonPrimitive?): Status? {
    val text = raw?.contentOrNull ?: return null
    return text.toIntOrNull()?.let { Wire.getOrNull(it)?.second } ?: Wire.firstOrNull { it.first == text }?.second
}

/** The same form posts kuroiru.co makes for a signed-in visitor. Cookies come from the sign-in page. */
class AccountApi(client: OkHttpClient, val session: Session, private val base: HttpUrl, private val retryDelayMs: Long = 1500) {
    private val http = client.newBuilder().cache(null).cookieJar(session).apply { networkInterceptors().clear() }.build()

    /** Null when nobody is signed in. */
    suspend fun account(): Account? {
        val reply = post("watchlist" to "true") as? JsonObject ?: throw ApiException(Failure.DATA)
        if ((reply["login"] as? JsonPrimitive)?.contentOrNull != "true") return null
        val name = (reply["username"] as? JsonPrimitive)?.contentOrNull ?: throw ApiException(Failure.DATA)
        val watching = when (val w = reply["watching"]) {
            is JsonObject -> w.values.toList()
            is JsonArray -> w
            else -> emptyList()
        }
        return try {
            Account(name, watching.map { AppJson.decodeFromJsonElement<RemoteItem>(it) }.associate { it.id to it.airs() })
        } catch (e: IllegalArgumentException) {
            throw ApiException(Failure.DATA, e)
        }
    }

    suspend fun list(airs: Map<Int, Airs>): List<Entry> {
        val items = when (val body = post("view" to "all")) {
            is JsonArray -> body
            is JsonObject -> body.values.toList()
            else -> throw ApiException(Failure.DATA)
        }
        return try {
            items.map { AppJson.decodeFromJsonElement<RemoteItem>(it) }.map { r ->
                Entry(
                    r.id, Kind.ANIME, r.title.unescape(), r.picture,
                    status = requireNotNull(statusOf(r.user.status)) { "no status for ${r.id}" },
                    progress = r.user.episode, total = r.totalep?.takeIf { it > 0 }, score = r.user.score, updated = r.user.lastupdate, remote = true, airs = airs[r.id] ?: r.airs().takeIf { r.status != null },
                )
            }
        } catch (e: IllegalArgumentException) {
            // Rather no sync than a guessed list.
            throw ApiException(Failure.DATA, e)
        }
    }

    suspend fun save(e: Entry) {
        val id = e.id.toString()
        val update = if (e.remote) arrayOf("update" to "true") else emptyArray()
        post("track" to id, "status" to e.status.wire(), "episode" to "${e.progress}", *update)
        if (e.score > 0 || e.remote) post("track" to id, "episode" to "${e.progress}", "score" to "${e.score}", "update" to "true")
    }

    suspend fun remove(id: Int) { post("untrack" to "$id") }

    suspend fun signOut() { post("logout" to "true") }

    private suspend fun post(vararg fields: Pair<String, String>) = withContext(Dispatchers.IO) {
        val form = FormBody.Builder().apply { fields.forEach { add(it.first, it.second) } }.build()
        val request = Request.Builder().url(base.newBuilder().addPathSegments("backend/account").build()).post(form).build()
        var tries = 0
        while (true) {
            val (code, body) = try {
                http.newCall(request).execute().use { it.code to it.body.string() }
            } catch (e: IOException) {
                throw ApiException(Failure.NETWORK, e)
            }
            if (code == 429) {
                if (++tries == 3) throw ApiException(Failure.BUSY)
                delay(retryDelayMs * tries)
                continue
            }
            val json = runCatching { AppJson.parseToJsonElement(body) }.getOrNull()
            val error = ((json as? JsonObject)?.get("error") as? JsonPrimitive)?.contentOrNull
            val signedOut = error == "Not Signed-in" || ((json as? JsonObject)?.get("login") as? JsonPrimitive)?.contentOrNull == "false"
            if (signedOut || (error == null && code !in 200..299)) session.discard() else session.accept()
            when {
                error == "Not Signed-in" -> throw NotSignedIn()
                error != null -> throw Refused(error)
                code !in 200..299 -> throw ApiException(Failure.NETWORK)
            }
            return@withContext json ?: JsonPrimitive(body)
        }
        @Suppress("UNREACHABLE_CODE")
        error("unreachable")
    }
}

sealed interface SyncState {
    data object Idle : SyncState
    data object Running : SyncState
    data object Expired : SyncState
    data class Failed(val why: Failure) : SyncState
    data class Rejected(val message: String) : SyncState
}

/** Keeps the anime list equal to the account. Unsent local changes win; otherwise the account does. */
class Sync(private val library: Library, private val api: AccountApi) {
    private val lock = Mutex()
    private val mutable = MutableStateFlow<SyncState>(SyncState.Idle)
    val state: StateFlow<SyncState> = mutable.asStateFlow()

    /** Takes over the cookies of the sign-in page. Returns false when the visitor is not signed in yet. */
    suspend fun link(cookies: String): Boolean {
        val name = withContext(NonCancellable) {
            lock.withLock {
                val before = api.session.adopt(cookies)
                val account = try { api.account() } catch (e: Exception) { api.session.restore(before); throw e }
                if (account == null) api.session.restore(before)
                account?.name
            }
        } ?: return false
        library.update { s ->
            if (s.account == name) return@update s
            // First contact with this account: what is only on the phone gets uploaded, the rest is taken from the account.
            s.copy(account = name, removed = emptySet(), entries = s.entries.map { if (it.kind == Kind.ANIME) it.copy(remote = false, dirty = false, fresh = true) else it })
        }
        run(pull = true)
        return true
    }

    suspend fun run(pull: Boolean) = withContext(NonCancellable) {
        lock.withLock {
            if (library.state.value.account == null) return@withLock
            mutable.value = SyncState.Running
            mutable.value = try {
                val refused = push()
                if (pull || refused != null) pull()
                // Uploads of phone-only titles become due once the account's list is known.
                val late = if (library.state.value.pending) push() else null
                (refused ?: late)?.let { SyncState.Rejected(it) } ?: SyncState.Idle
            } catch (_: NotSignedIn) {
                SyncState.Expired
            } catch (e: ApiException) {
                SyncState.Failed(e.failure)
            }
        }
    }

    private suspend fun push(): String? {
        var refused: String? = null
        for (id in library.state.value.removed) {
            try { api.remove(id) } catch (e: Refused) { refused = e.message }
            library.update { it.copy(removed = it.removed - id) }
        }
        for (e in library.state.value.entries.filter { it.dirty }) {
            val ok = try { api.save(e); true } catch (r: Refused) { refused = "${e.name}: ${r.message}"; false }
            library.update { s ->
                s.copy(entries = s.entries.map { now ->
                    when {
                        now.id != e.id || now.kind != e.kind -> now
                        // Edited again while this was on its way: stays due.
                        now != e -> now.copy(remote = now.remote || ok)
                        else -> now.copy(dirty = false, remote = now.remote || ok)
                    }
                })
            }
        }
        return refused
    }

    private suspend fun pull() {
        val remote = api.list((api.account() ?: throw NotSignedIn()).airs)
        library.update { it.copy(entries = mergeRemote(it, remote)) }
    }

    suspend fun signOut() {
        withContext(NonCancellable) {
            lock.withLock {
                try { api.signOut() } catch (_: Exception) { /* The session is dropped either way. */ }
                api.session.clear()
                library.update { s -> s.copy(account = null, removed = emptySet(), entries = s.entries.map { it.copy(remote = false, dirty = false, fresh = false) }) }
                mutable.value = SyncState.Idle
            }
        }
    }
}

fun mergeRemote(s: LibraryState, remote: List<Entry>): List<Entry> {
    val local = s.entries.filter { it.kind == Kind.ANIME }.associateBy { it.id }
    val there = remote.mapTo(HashSet()) { it.id }
    val fromAccount = remote.filter { it.id !in s.removed }.map { r ->
        val mine = local[r.id] ?: return@map r
        if (mine.dirty) mine.copy(remote = true, airs = r.airs ?: mine.airs) else r.copy(name = mine.name, notified = mine.notified, airs = r.airs ?: mine.airs)
    }
    // Not in the account: keep unsent and first-time titles, drop what was removed on the website.
    val onlyHere = local.values.filter { it.id !in there && (it.dirty || it.fresh) }.map { it.copy(dirty = true, fresh = false, remote = false) }
    return (fromAccount + onlyHere + s.entries.filter { it.kind == Kind.MANGA }).sortedByDescending { it.updated }
}
