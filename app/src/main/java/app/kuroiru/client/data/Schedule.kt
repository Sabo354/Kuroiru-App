package app.kuroiru.client.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private const val WEEK = 604_800L
private const val DAY = 86_400L

data class Slot(val item: Airing, val time: Long, val episode: Int, val released: Boolean)

data class Schedule(val upcoming: List<Airing>, val recent: List<Airing>)

/** Same split as the site: a next air date 3 to 6 days out means the last episode has just aired. */
fun splitSchedule(all: List<Airing>, now: Long): Schedule {
    val upcoming = mutableListOf<Airing>()
    val recent = mutableListOf<Airing>()
    for (a in all) {
        val days = Math.floorDiv(a.time - now + 3000, DAY)
        if (days in 3..6 && a.lastep > 0) {
            recent += a.copy(time = lastRelease(a.time, now))
        } else if (a.totalep != a.lastep) {
            upcoming += a
        }
    }
    return Schedule(
        upcoming.sortedBy { if (it.time == 0L) Long.MAX_VALUE else it.time },
        recent.sortedByDescending { it.time },
    )
}

private fun lastRelease(time: Long, now: Long): Long {
    var t = time
    while (t > now) t -= WEEK
    return t
}

/** Seconds until the next airing; null when unknown, 0 while an episode is freshly out. */
fun secondsUntil(time: Long, now: Long): Long? {
    if (time == 0L) return null
    val diff = time - now
    if (diff <= 0 && diff > -DAY / 2) return 0
    return if (diff > 0) diff else Math.floorMod(diff, WEEK)
}

/** The next seven days, starting today, in the phone's time zone. */
fun weekCalendar(all: List<Airing>, now: Long, zone: ZoneId): List<Pair<LocalDate, List<Slot>>> {
    val today = Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
    val byDay = all.filter { it.time > 0 }
        .map { Slot(it, it.time, if (it.time <= now) maxOf(it.lastep, 1) else it.lastep + 1, it.time <= now) }
        .groupBy { Instant.ofEpochSecond(it.time).atZone(zone).toLocalDate() }
    return (0L..6L).map { d -> today.plusDays(d).let { day -> day to byDay[day].orEmpty().sortedBy(Slot::time) } }
}
