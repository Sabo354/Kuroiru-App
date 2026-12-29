package app.kuroiru.client

import app.kuroiru.client.data.*
import kotlinx.coroutines.runBlocking
import mockwebserver3.*
import okhttp3.CookieJar
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Runs against a stand-in for /backend/account, modelled on the requests the website's own scripts make. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SyncTest {
    @get:Rule val tmp = TemporaryFolder()
    private val server = MockWebServer()
    private val rows = linkedMapOf<Int, IntArray>() // id -> status, episode, score
    private val log = mutableListOf<String>()
    private var signedIn = true
    private var down = false
    private lateinit var library: Library
    private lateinit var sync: Sync

    @Before fun up() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (down) return MockResponse(503)
                val f = request.body!!.utf8().split('&').associate { it.substringBefore('=') to it.substringAfter('=') }
                if (!signedIn) return MockResponse(if ("watchlist" in f) 200 else 401, body = if ("watchlist" in f) """{"login":false}""" else """{"error":"Not Signed-in"}""")
                if ("watchlist" in f) return MockResponse(200, body = """{"login":true,"username":"sabo","watching":{}}""")
                if ("view" in f) return MockResponse(200, body = rows.map { (id, r) -> """{"id":$id,"title":"T$id","picture":"/x","totalep":12,"user":{"episode":${r[1]},"lastupdate":5,"score":${r[2]},"status":${r[0]}}}""" }.joinToString(",", "[", "]"))
                log += request.body!!.utf8()
                f["untrack"]?.let { rows.remove(it.toInt()); return MockResponse(200) }
                val id = f.getValue("track").toInt()
                if (("update" in f) != (id in rows)) return MockResponse(400, body = """{"error":"wrong mode"}""")
                if (f.getValue("episode").toInt() > 10) return MockResponse(400, body = """{"error":"not aired"}""")
                val r = rows.getOrPut(id) { IntArray(3) }
                f["status"]?.let { r[0] = listOf("watching", "onhold", "planned", "finished", "dropped").indexOf(it) }
                r[1] = f.getValue("episode").toInt()
                f["score"]?.let { r[2] = it.toInt() }
                return MockResponse(200)
            }
        }
        server.start()
        library = Library(File(tmp.root, "library.json"))
        sync = Sync(library, AccountApi(KuroiruApi(tmp.root).http, CookieJar.NO_COOKIES, server.url("/"), 1))
    }

    @After fun close() = server.close()

    private fun anime(id: Int) = library.state.value.find(Kind.ANIME, id)
    private fun add(id: Int, progress: Int = 0, status: Status = Status.WATCHING, kind: Kind = Kind.ANIME) = library.put(Entry(id, kind, "L$id", status = status, progress = progress))

    @Test fun `first sign-in joins both lists and never overwrites the account`() = runBlocking {
        rows[1] = intArrayOf(0, 7, 9)
        add(1, 2); add(2, 3); add(9, 4, kind = Kind.MANGA)
        assertTrue(sync.link())
        assertEquals(7, anime(1)!!.progress); assertEquals(9, anime(1)!!.score)
        assertEquals(3, rows[2]!![1])
        assertEquals(4, library.state.value.find(Kind.MANGA, 9)!!.progress)
        assertFalse(library.state.value.pending)
        assertEquals(1, log.size)
    }

    @Test fun `statuses map to the site's order`() = runBlocking {
        for (i in 0..4) rows[i + 1] = intArrayOf(i, 0, 0)
        sync.link()
        assertEquals(listOf(Status.WATCHING, Status.ONHOLD, Status.PLANNED, Status.FINISHED, Status.DROPPED), (1..5).map { anime(it)!!.status })
    }

    @Test fun `edits and removals reach the account`() = runBlocking {
        rows[1] = intArrayOf(0, 1, 0); rows[2] = intArrayOf(0, 1, 0)
        sync.link()
        library.put(anime(1)!!.copy(progress = 5, score = 8, status = Status.ONHOLD)); library.remove(anime(2)!!)
        assertTrue(library.state.value.pending)
        sync.run(pull = false)
        assertArrayEquals(intArrayOf(1, 5, 8), rows[1]); assertNull(rows[2])
        assertEquals(SyncState.Idle, sync.state.value); assertFalse(library.state.value.pending)
    }

    @Test fun `offline edits survive and go out later, website removals come through`() = runBlocking {
        rows[1] = intArrayOf(0, 1, 0); rows[2] = intArrayOf(0, 1, 0)
        sync.link()
        down = true
        library.put(anime(1)!!.copy(progress = 4)); sync.run(pull = true)
        assertTrue(sync.state.value is SyncState.Failed); assertEquals(4, anime(1)!!.progress)
        down = false; rows.remove(2)
        sync.run(pull = true)
        assertEquals(4, rows[1]!![1]); assertNull(anime(2)); assertEquals(SyncState.Idle, sync.state.value)
    }

    @Test fun `expired sign-in keeps the list and its changes`() = runBlocking {
        rows[1] = intArrayOf(0, 1, 0)
        sync.link(); signedIn = false
        library.put(anime(1)!!.copy(progress = 3)); sync.run(pull = true)
        assertEquals(SyncState.Expired, sync.state.value); assertEquals(3, anime(1)!!.progress)
        assertFalse(sync.link())
        signedIn = true; assertTrue(sync.link())
        assertEquals(3, rows[1]!![1])
    }

    @Test fun `a refused change falls back to the account`() = runBlocking {
        rows[1] = intArrayOf(0, 9, 0)
        sync.link(); library.put(anime(1)!!.copy(progress = 11)); sync.run(pull = false)
        assertTrue(sync.state.value is SyncState.Rejected); assertEquals(9, anime(1)!!.progress); assertFalse(library.state.value.pending)
    }

    @Test fun `removing and adding again updates instead of creating`() = runBlocking {
        rows[1] = intArrayOf(0, 1, 0)
        sync.link(); library.remove(anime(1)!!); add(1, 6); sync.run(pull = false)
        assertEquals(6, rows[1]!![1]); assertEquals(SyncState.Idle, sync.state.value)
    }

    @Test fun `signing out keeps the list on the phone`() = runBlocking {
        rows[1] = intArrayOf(0, 1, 0); sync.link(); sync.signOut()
        assertNull(library.state.value.account); assertNotNull(anime(1))
    }
}
