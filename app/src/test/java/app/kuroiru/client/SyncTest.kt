package app.kuroiru.client

import app.kuroiru.client.data.*
import kotlinx.coroutines.runBlocking
import mockwebserver3.*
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
    private var session = "login"
    private var counter = 0
    private var watching = "{}"
    private lateinit var library: Library
    private lateinit var sync: Sync

    @Before fun up() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (down) return MockResponse(503)
                // Like the site: every answer changes the session id, and only the newest one is valid.
                val valid = signedIn && request.headers["Cookie"]?.contains("evsess=$session") == true
                val fresh = "s${++counter}"
                if (valid) session = fresh
                return answer(request, valid).newBuilder().addHeader("Set-Cookie", "evsess=$fresh; Max-Age=604800; path=/; HttpOnly; SameSite=Lax").build()
            }

            private fun answer(request: RecordedRequest, signedIn: Boolean): MockResponse {
                val f = request.body!!.utf8().split('&').associate { it.substringBefore('=') to it.substringAfter('=') }
                if (!signedIn) return MockResponse(if ("watchlist" in f) 200 else 401, body = if ("watchlist" in f) """{"login":false}""" else """{"error":"Not Signed-in"}""")
                if ("watchlist" in f) return MockResponse(200, body = """{"login":true,"username":"sabo","watching":$watching}""")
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
        restart()
    }

    /** A new process: everything comes from disk. */
    private fun restart() {
        library = Library(File(tmp.root, "library.json"))
        sync = Sync(library, AccountApi(KuroiruApi(tmp.root).http, Session(File(tmp.root, "session")), server.url("/"), 1))
    }

    private suspend fun Sync.link() = link("theme=dark; evsess=$session")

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

    @Test fun `stays signed in across restarts although the id keeps changing`() = runBlocking {
        rows[1] = intArrayOf(0, 1, 0)
        assertTrue(sync.link())
        repeat(5) {
            restart()
            sync.run(pull = true)
            assertEquals(SyncState.Idle, sync.state.value)
            library.put(anime(1)!!.copy(progress = it + 2)); sync.run(pull = false)
            assertEquals(it + 2, rows[1]!![1])
        }
    }

    @Test fun `a hiccup or a failed second sign-in does not cost the session`() = runBlocking {
        assertTrue(sync.link())
        signedIn = false; sync.run(pull = true); assertEquals(SyncState.Expired, sync.state.value)
        down = true; sync.run(pull = true); down = false
        signedIn = true
        assertFalse(sync.link("evsess=stranger"))
        restart(); sync.run(pull = true)
        assertEquals(SyncState.Idle, sync.state.value)
    }

    @Test fun `home rows come from the account like on the website`() = runBlocking {
        rows[21] = intArrayOf(0, 8, 0); rows[2] = intArrayOf(0, 3, 0); rows[3] = intArrayOf(0, 0, 0); rows[4] = intArrayOf(1, 0, 0)
        watching = """{"21":{"id":21,"title":"One Piece","lastep":32,"schedule":1798985760,"status":"Currently Airing","time":19991020,"totalep":-1,"user":{"episode":8}},
            "2":{"id":2,"lastep":12,"schedule":null,"status":"Finished Airing","time":20260101,"totalep":12,"user":{"episode":3}},
            "3":{"id":3,"lastep":-1,"schedule":0,"status":"Not yet aired","time":0,"totalep":-1,"user":{"episode":0}}}"""
        sync.link()
        val w = watchlist(library.state.value.entries, emptyList())
        assertEquals(listOf(21), w.catchUp.map { it.id }); assertEquals(24, w.catchUp[0].airs!!.last - w.catchUp[0].progress)
        assertEquals(listOf(3), w.upcoming.map { it.id })
        assertEquals(listOf(2), w.binge.map { it.id })
    }
}
