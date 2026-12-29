package app.kuroiru.client

import app.kuroiru.client.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId

class LogicTest {
    private val now = 1_798_585_570L // 2026-12-29 23:06 UTC

    @Test fun `home page json is cut out even with braces and quotes in titles`() {
        val html = """<script>var airingList = {"airing":[{"malid":1,"time":5,"lastep":0,"title":"A } \"{ B","totalep":null,"picture":"/x","members":3,"score":null}],"popular":[]}; var x = {};</script>"""
        val a = parseHomePage(html).airing.single()
        assertEquals("A } \"{ B", a.title)
        assertNull(a.totalep)
    }

    @Test fun `titles are unescaped`() = assertEquals("Wasn't a \"Guy\" & 😀", "Wasn&#039;t a &quot;Guy&quot; &amp; &#x1F600;".unescape())

    @Test fun `schedule splits like the site`() {
        val soon = Airing(1, now + 3600, 3, "soon", 12)
        val justOut = Airing(2, now + 6 * 86_400, 4, "out", 12)
        val done = Airing(3, now + 3600, 12, "done", 12)
        val unknown = Airing(4, 0, 0, "unknown")
        val s = splitSchedule(listOf(unknown, soon, justOut, done), now)
        assertEquals(listOf(1, 4), s.upcoming.map { it.malid })
        assertEquals(now - 86_400, s.recent.single().time)
    }

    @Test fun `countdown`() {
        assertNull(secondsUntil(0, now))
        assertEquals(0L, secondsUntil(now - 60, now))
        assertEquals(60L, secondsUntil(now + 60, now))
        assertEquals(6 * 86_400L, secondsUntil(now - 86_400, now))
    }

    @Test fun `calendar uses the local day`() {
        val berlin = weekCalendar(listOf(Airing(1, now + 1800, 2, "x")), now, ZoneId.of("Europe/Berlin"))
        assertEquals("2026-12-30", berlin[0].first.toString())
        assertEquals(3, berlin[0].second.single().episode)
        assertEquals(7, berlin.size)
    }

    @Test fun `progress moves status and stays in range`() {
        val e = Entry(1, Kind.ANIME, "x", total = 2)
        assertEquals(Status.WATCHING, e.step(1).status)
        assertEquals(Status.FINISHED, e.step(1).step(1).status)
        assertEquals(2, e.step(1).step(1).step(1).progress)
        assertEquals(0, e.step(-1).progress)
        assertEquals(2, e.copy(status = Status.FINISHED).normalised().progress)
    }

    @Test fun `each episode is announced once and old ones never`() {
        val fresh = Entry(1, Kind.ANIME, "x", status = Status.WATCHING)
        fun aired(n: Int) = listOf(Airing(1, now, n, "x"))
        assertTrue(dueAlerts(listOf(fresh), aired(5)).isEmpty())
        val based = markNotified(listOf(fresh), aired(5))
        assertEquals(6, dueAlerts(based, aired(6)).single().second)
        assertTrue(dueAlerts(markNotified(based, aired(6)), aired(6)).isEmpty())
        assertTrue(dueAlerts(based.map { it.copy(progress = 6) }, aired(6)).isEmpty())
    }

    @Test fun `detail reads both shapes and only licensed streams`() {
        val anime = AppJson.decodeFromString<Detail>("""{"title":"A","title_en":"","info":{"score":null,"tags":"Magic:100,Rape:20"},"related":{"Prequel":[{"mal_id":5,"type":"anime","name":"P"}]},"themes":null,"streams":{"main":[{"site":"Bad","links":[{"title":"def","url":"https://bad"}]}],"licensed":[{"site":"Netflix","links":[{"title":"def","url":"https://netflix"}]}]}}""")
        assertEquals("A", anime.name)
        assertEquals(listOf("Magic"), anime.tags)
        assertEquals(listOf(Link("Netflix", "https://netflix")), anime.licensed)
        assertEquals("Prequel", anime.relations.single().first)
        val manga = AppJson.decodeFromString<Detail>("""{"title":"B","info":{"tags":["War/s:90"]},"related":[{"relation":"Adaptation","entry":[{"mal_id":33,"type":"anime","name":"K"}]}]}""")
        assertEquals(listOf("War/s"), manga.tags)
        assertEquals(33, manga.relations.single().second.single().id)
        assertTrue(manga.licensed.isEmpty())
    }
}
