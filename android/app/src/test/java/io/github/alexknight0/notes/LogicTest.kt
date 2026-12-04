package io.github.alexknight0.notes

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LogicTest {
    // Friday 4 December 2026, 10:00 in Brisbane.
    private val zone = ZoneId.of("Australia/Brisbane")
    private val now = ZonedDateTime.of(2026, 12, 4, 10, 0, 0, 0, zone)
    private fun local(ms: Long) = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(ms), zone).toLocalDateTime()
    private fun due(text: String) = DateParser.parse(text, now)

    @Test fun weekdayAndTime() {
        val r = assertNotNull(due("dentist fri 3pm"))
        assertEquals(LocalDateTime.of(2026, 12, 4, 15, 0), local(r.millis)) // today, 3pm is still ahead
        assertEquals("dentist", r.text)
    }

    @Test fun weekdayAlreadyPassedGoesToNextWeek() {
        val r = assertNotNull(due("gym fri 9am"))
        assertEquals(LocalDateTime.of(2026, 12, 11, 9, 0), local(r.millis))
        assertEquals("gym", r.text)
    }

    @Test fun tomorrowDefaultsTo9am() {
        val r = assertNotNull(due("call mum tomorrow"))
        assertEquals(LocalDateTime.of(2026, 12, 5, 9, 0), local(r.millis))
        assertEquals("call mum", r.text)
    }

    @Test fun yesterdayAndStrippingConnectingWord() {
        val r = assertNotNull(due("pay rent yesterday"))
        assertEquals(LocalDateTime.of(2026, 12, 3, 9, 0), local(r.millis))
        assertEquals("pay rent", r.text)
        assertEquals("pay rent", assertNotNull(due("pay rent on friday")).text)
    }

    @Test fun relativeAmounts() {
        assertEquals(LocalDateTime.of(2026, 12, 4, 12, 0), local(assertNotNull(due("tea in 2 hours")).millis))
        assertEquals(LocalDateTime.of(2026, 12, 6, 9, 0), local(assertNotNull(due("renew in 2 days")).millis))
        assertEquals(LocalDateTime.of(2026, 12, 11, 9, 0), local(assertNotNull(due("review next week")).millis))
    }

    @Test fun calendarDates() {
        assertEquals(LocalDateTime.of(2026, 12, 25, 19, 30), local(assertNotNull(due("party 25 dec 7:30pm")).millis))
        assertEquals(LocalDateTime.of(2027, 3, 5, 9, 0), local(assertNotNull(due("tax march 5")).millis)) // forward
        assertEquals(LocalDateTime.of(2026, 12, 20, 9, 0), local(assertNotNull(due("flight 20/12")).millis))
    }

    @Test fun bareTimeIsNextOccurrence() {
        assertEquals(LocalDateTime.of(2026, 12, 4, 17, 0), local(assertNotNull(due("meeting 5pm")).millis))
        assertEquals(LocalDateTime.of(2026, 12, 5, 8, 0), local(assertNotNull(due("run 8am")).millis))
    }

    @Test fun noDateMeansNull() {
        assertNull(due("buy 3 apples"))
        assertNull(due("money matters"))
        assertNull(due("call the sunny side"))
    }

    @Test fun fuzzySearch() {
        val facts = listOf("Wifi password is hunter2", "Car rego is ABC123", "Dentist: Dr Smith, 5pm")
        assertEquals(listOf("Wifi password is hunter2"), Fuzzy.rank(facts, "wifi") { it })
        assertEquals(listOf("Wifi password is hunter2"), Fuzzy.rank(facts, "pasword") { it }) // typo
        assertEquals(listOf("Dentist: Dr Smith, 5pm"), Fuzzy.rank(facts, "dentst smith") { it })
        assertTrue(Fuzzy.rank(facts, "zebra") { it }.isEmpty())
        // Exact beats fuzzy.
        val both = listOf("pasword", "password")
        assertEquals("password", Fuzzy.rank(both, "password") { it }.first())
    }

    @Test fun ageLabels() {
        val n = LocalDateTime.of(2026, 12, 4, 10, 0)
        assertEquals("Today", ageLabel(n.minusHours(2), n))
        assertEquals("Yesterday", ageLabel(n.minusDays(1), n))
        assertEquals("This week", ageLabel(n.minusDays(4), n))
        assertEquals("Last month", ageLabel(n.minusDays(20), n))
        assertEquals("This year", ageLabel(n.minusDays(100), n))
        assertEquals("2025", ageLabel(n.minusDays(400), n))
        assertEquals("Older", ageLabel(null, n))
    }

    @Test fun textKeyMatchesWebsite() {
        // Reference value computed with app.js textKey("hello").
        assertEquals("m3bicr.5", textKey("hello"))
    }

    @Test fun sorting() {
        val tasks = listOf("c" to null, "b" to 200L, "a" to 100L)
        assertEquals(listOf("a", "b", "c"), sortOpenTasks(tasks) { it.second }.map { it.first })
        assertEquals(listOf("y", "x"), newestFirst(listOf("x" to 1L, "y" to 5L)) { it.second }.map { it.first })
    }

    @Test fun relative() {
        assertEquals("in 2 hours", relativeTime(7_200_000, 0))
        assertEquals("3 days ago", relativeTime(0, 3 * 86_400_000L))
        assertEquals("in 1 minute", relativeTime(60_000, 0))
    }
}
