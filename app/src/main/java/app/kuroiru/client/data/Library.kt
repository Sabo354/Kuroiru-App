package app.kuroiru.client.data

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import java.io.File

enum class Status { WATCHING, PLANNED, ONHOLD, FINISHED, DROPPED }

/** How far a title has aired. */
@Serializable
data class Airs(val last: Int = 0, val next: Long = 0, val finished: Boolean = false, val start: Int = 0)

@Serializable
data class Entry(
    val id: Int,
    val kind: Kind,
    val name: String,
    val picture: String? = null,
    val status: Status = Status.PLANNED,
    val progress: Int = 0,
    val total: Int? = null,
    val score: Int = 0,
    val updated: Long = 0,
    /** Last episode the user was already told about; negative until the first check has set a baseline. */
    val notified: Int = -1,
    /** Known to the account. */
    val remote: Boolean = false,
    /** Changed here and not sent yet. */
    val dirty: Boolean = false,
    /** Was on the phone before the account was linked. */
    val fresh: Boolean = false,
    val airs: Airs? = null,
)

@Serializable
data class LibraryState(
    val entries: List<Entry> = emptyList(),
    val searches: List<Title> = emptyList(),
    val history: List<Title> = emptyList(),
    val alerts: Boolean = false,
    val account: String? = null,
    /** Anime removed here but not in the account yet. */
    val removed: Set<Int> = emptySet(),
) {
    val pending get() = account != null && (removed.isNotEmpty() || entries.any { it.dirty })

    fun find(kind: Kind, id: Int) = entries.firstOrNull { it.id == id && it.kind == kind }
}

/** The user's list and settings: one JSON file, written atomically and covered by Android backup. */
class Library(file: File) {
    private val store = AtomicFile(file)
    private val mutable = MutableStateFlow(load())
    val state: StateFlow<LibraryState> = mutable.asStateFlow()

    private fun load(): LibraryState {
        if (!store.baseFile.exists()) return LibraryState()
        val text = store.readFully().decodeToString()
        return runCatching { AppJson.decodeFromString<LibraryState>(text) }.getOrElse {
            // Never overwrite a list we could not read.
            store.baseFile.copyTo(File(store.baseFile.path + ".broken"), overwrite = true)
            LibraryState()
        }
    }

    @Synchronized
    fun update(change: (LibraryState) -> LibraryState) {
        val next = change(mutable.value)
        val out = store.startWrite()
        try {
            out.write(AppJson.encodeToString(LibraryState.serializer(), next).encodeToByteArray())
            store.finishWrite(out)
        } catch (e: Exception) {
            store.failWrite(out)
            throw e
        }
        mutable.value = next
    }

    fun put(entry: Entry) = update { s ->
        val old = s.find(entry.kind, entry.id)
        val e = entry.normalised().copy(
            updated = System.currentTimeMillis() / 1000,
            // A title removed a moment ago and added again still exists in the account.
            remote = old?.remote ?: (entry.kind == Kind.ANIME && entry.id in s.removed),
            dirty = s.account != null && entry.kind == Kind.ANIME,
        )
        s.copy(removed = if (e.kind == Kind.ANIME) s.removed - e.id else s.removed, entries = listOf(e) + s.entries.filterNot { it.id == e.id && it.kind == e.kind })
    }

    fun remove(entry: Entry) = update { s ->
        val gone = s.find(entry.kind, entry.id) ?: return@update s
        s.copy(entries = s.entries - gone, removed = if (s.account != null && gone.remote) s.removed + gone.id else s.removed)
    }

    fun remember(title: Title) = update { s ->
        s.copy(searches = (listOf(title) + s.searches.filterNot { it.id == title.id && it.kind == title.kind }).take(12))
    }

    /** Titles opened last, newest first. */
    fun visited(title: Title) = update { s ->
        s.copy(history = (listOf(title) + s.history.filterNot { it.id == title.id && it.kind == title.kind }).take(20))
    }

    companion object {
        fun open(context: Context) = Library(File(context.filesDir, "library.json"))
    }
}

fun Entry.normalised(): Entry {
    val capped = progress.coerceIn(0, total?.takeIf { it > 0 } ?: Int.MAX_VALUE)
    return copy(progress = if (status == Status.FINISHED && (total ?: 0) > 0) total!! else capped)
}

/** Next step for the +1 button: starting a planned title marks it as watching, the last episode completes it. */
fun Entry.step(by: Int): Entry {
    val next = copy(progress = (progress + by).coerceIn(0, total?.takeIf { it > 0 } ?: Int.MAX_VALUE))
    return when {
        by > 0 && total != null && total > 0 && next.progress == total -> next.copy(status = Status.FINISHED)
        by > 0 && status == Status.PLANNED -> next.copy(status = Status.WATCHING)
        by < 0 && status == Status.FINISHED -> next.copy(status = Status.WATCHING)
        else -> next
    }
}

/** The three watchlist rows of the site's home page. */
data class Watchlist(val catchUp: List<Entry>, val upcoming: List<Entry>, val binge: List<Entry>)

fun watchlist(entries: List<Entry>, airing: List<Airing>): Watchlist {
    val onAir = airing.associateBy { it.malid }
    val watching = entries.filter { it.kind == Kind.ANIME && it.status == Status.WATCHING }.map { e ->
        val a = onAir[e.id]
        val known = e.airs ?: Airs()
        when {
            a != null -> e.copy(airs = known.copy(last = maxOf(known.last, a.lastep), next = a.time, finished = false))
            // Neither the account nor the schedule knows it: with a fixed length it is over.
            e.airs == null -> e.copy(airs = Airs(last = e.total ?: 0, finished = e.total != null))
            else -> e
        }
    }
    val (binge, running) = watching.partition { it.airs!!.finished }
    val (behind, waiting) = running.partition { it.airs!!.last > it.progress }
    return Watchlist(
        behind.sortedBy { it.airs!!.last - it.progress },
        waiting.sortedWith(compareBy({ it.airs!!.next == 0L }, { it.airs!!.next }, { it.airs!!.start == 0 }, { it.airs!!.start })),
        binge.sortedByDescending { it.updated },
    )
}

/** Share of a card's progress bar; without a known length the site assumes 14 episodes and stops at 80 %. */
fun Entry.share(episodes: Int): Float = when {
    episodes <= 0 -> 0f
    (total ?: 0) > 0 -> (episodes / total!!.toFloat()).coerceAtMost(1f)
    else -> (episodes / 14f).coerceAtMost(0.8f)
}

private fun Entry.lastAired(onAir: Map<Int, Int>): Int? = listOfNotNull(onAir[id], airs?.last?.takeIf { it > 0 }).maxOrNull()

/** Entries that need an alert, paired with the episode that came out. */
fun dueAlerts(entries: List<Entry>, airing: List<Airing>): List<Pair<Entry, Int>> {
    val onAir = airing.associate { it.malid to it.lastep }
    return entries.filter { it.kind == Kind.ANIME && it.status == Status.WATCHING && it.notified >= 0 }
        .mapNotNull { e -> e.lastAired(onAir)?.takeIf { it > maxOf(e.notified, e.progress) }?.let { e to it } }
}

/** Records what has aired, so each episode is announced once and old ones never are. */
fun markNotified(entries: List<Entry>, airing: List<Airing>): List<Entry> {
    val onAir = airing.associate { it.malid to it.lastep }
    return entries.map { e ->
        val last = e.lastAired(onAir)
        if (e.kind == Kind.ANIME && e.status == Status.WATCHING && last != null && last > e.notified) e.copy(notified = last) else e
    }
}
