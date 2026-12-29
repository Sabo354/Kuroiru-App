package app.kuroiru.client

import app.kuroiru.client.data.*
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ApiTest {
    @get:Rule val tmp = TemporaryFolder()
    private val server = MockWebServer()
    private lateinit var api: KuroiruApi

    @Before fun up() { server.start(); api = KuroiruApi(tmp.root, server.url("/"), retryDelayMs = 1) }
    @After fun down() = server.close()

    private fun ok(body: String) = MockResponse(200, body = body)
    private fun failure(block: suspend () -> Unit) =
        try { runBlocking { block() }; null } catch (e: ApiException) { e.failure }

    private val detail = """{"title":"X","info":{}}"""

    @Test fun `waits out a rate limit`() = runBlocking {
        server.enqueue(MockResponse(429)); server.enqueue(ok(detail))
        assertEquals("X", api.detail(Kind.ANIME, 1).title)
    }

    @Test fun `errors are told apart`() {
        repeat(3) { server.enqueue(MockResponse(429)) }
        assertEquals(Failure.BUSY, failure { api.detail(Kind.ANIME, 1) })
        server.enqueue(MockResponse(404))
        assertEquals(Failure.MISSING, failure { api.detail(Kind.ANIME, 2) })
        server.enqueue(ok("<html>"))
        assertEquals(Failure.DATA, failure { api.detail(Kind.ANIME, 3) })
        server.close()
        assertEquals(Failure.NETWORK, failure { api.detail(Kind.ANIME, 4) })
    }

    @Test fun `answers are cached and survive going offline`() = runBlocking {
        val page = """var airingList = {"airing":[{"malid":7,"title":"T"}],"popular":[]};"""
        server.enqueue(ok(page))
        api.home(); api.home()
        assertEquals(1, server.requestCount)
        server.close()
        assertEquals(7, api.home(fresh = true).airing.single().malid)
    }

    @Test fun `adult titles are dropped and query is encoded`() = runBlocking {
        server.enqueue(ok("""{"result":[{"mal_id":1,"title":"ok","time":20200101},{"mal_id":2,"title":"no","r18":true}]}"""))
        assertEquals(listOf(1), api.byTag("Slice of Life").map { it.id })
        assertEquals("genres=Slice%20of%20Life", server.takeRequest().url.encodedQuery)
    }

    @Test fun `list survives a restart and a broken file is kept`() {
        val file = File(tmp.root, "library.json")
        Library(file).put(Entry(1, Kind.MANGA, "Berserk", progress = 3))
        assertEquals(3, Library(file).state.value.find(Kind.MANGA, 1)?.progress)
        assertNull(Library(file).state.value.find(Kind.ANIME, 1))
        file.writeText("{oops")
        assertTrue(Library(file).state.value.entries.isEmpty())
        assertEquals("{oops", File(tmp.root, "library.json.broken").readText())
    }
}
