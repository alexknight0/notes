package io.github.alexknight0.notes

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.min

// Pure logic (no Android classes), unit-tested on the JVM. Mirrors behaviours of the website's app.js.

const val DEFAULT_DUE_HOUR = 9

/** Result of finding a date in free text: the due time and the text with the date words removed. */
data class ParsedDue(val millis: Long, val text: String)

/**
 * A small hand-written stand-in for chrono-node: finds one date and/or time in text such as
 * "dentist fri 3pm", "call mum tomorrow", "pay rent in 2 days", "party 5 dec 7:30pm".
 * No time given -> 9am; a time with no date -> today, or tomorrow if that has passed.
 */
object DateParser {
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private val DAYS = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun")
    private const val MONTH_RE = "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
    private const val DAY_RE = "(mon(?:day)?|tue(?:s(?:day)?)?|wed(?:nesday)?|thu(?:r(?:s(?:day)?)?)?|fri(?:day)?|sat(?:urday)?|sun(?:day)?)"
    private val I = setOf(RegexOption.IGNORE_CASE)

    private val relative = Regex("\\bin\\s+(\\d+|an?|half an)\\s+(minutes?|mins?|hours?|hrs?|days?|weeks?|months?)\\b", I)
    private val word = Regex("\\b(today|tonight|tomorrow|tmrw|tmr|yesterday)\\b", I)
    private val nextWeek = Regex("\\bnext\\s+(week|month)\\b", I)
    private val weekday = Regex("\\b(?:(next|this|on)\\s+)?$DAY_RE\\b", I)
    private val dayMonth = Regex("\\b(\\d{1,2})(?:st|nd|rd|th)?\\s+(?:of\\s+)?$MONTH_RE\\b(?:,?\\s+(\\d{4}))?", I)
    private val monthDay = Regex("\\b$MONTH_RE\\.?\\s+(\\d{1,2})(?:st|nd|rd|th)?\\b(?:,?\\s+(\\d{4}))?", I)
    private val slash = Regex("\\b(\\d{1,2})/(\\d{1,2})(?:/(\\d{2,4}))?\\b")
    private val clock12 = Regex("\\b(?:at\\s+)?(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)\\b", I)
    private val clock24 = Regex("\\b(?:at\\s+)?([01]?\\d|2[0-3]):([0-5]\\d)\\b")
    private val noon = Regex("\\b(?:at\\s+)?(noon|midday|midnight)\\b", I)
    private val atHour = Regex("\\bat\\s+(\\d{1,2})\\b", I)

    fun parse(text: String, now: ZonedDateTime): ParsedDue? {
        val zone = now.zone
        val removed = mutableListOf<IntRange>()
        var date: LocalDate? = null
        var exact: ZonedDateTime? = null // "in 2 hours": already a full time
        var time: LocalTime? = null
        var tonight = false

        fun overlaps(r: IntRange) = removed.any { it.first <= r.last && r.first <= it.last }
        fun take(m: MatchResult): Boolean {
            if (overlaps(m.range)) return false
            removed += m.range
            return true
        }

        // Time first, so the numbers in "3pm" can't be read as part of a date.
        clock12.find(text)?.let { m ->
            if (take(m)) {
                var h = m.groupValues[1].toInt()
                val min = m.groupValues[2].ifEmpty { "0" }.toInt()
                if (h in 1..12 && min < 60) {
                    val pm = m.groupValues[3].equals("pm", true)
                    h = h % 12 + if (pm) 12 else 0
                    time = LocalTime.of(h, min)
                } else removed.removeAt(removed.lastIndex)
            }
        }
        if (time == null) clock24.find(text)?.let { m ->
            if (take(m)) time = LocalTime.of(m.groupValues[1].toInt(), m.groupValues[2].toInt())
        }
        if (time == null) noon.find(text)?.let { m ->
            if (take(m)) time = if (m.groupValues[1].equals("midnight", true)) LocalTime.MIDNIGHT else LocalTime.NOON
        }
        if (time == null) atHour.find(text)?.let { m ->
            val h = m.groupValues[1].toInt()
            if (h in 1..12 && take(m)) time = LocalTime.of(if (h <= 6) h + 12 else if (h == 12) 12 else h, 0)
        }

        val today = now.toLocalDate()
        relative.find(text)?.let { m ->
            if (take(m)) {
                val n = when (val g = m.groupValues[1].lowercase()) { "a", "an" -> 1.0; "half an" -> 0.5; else -> g.toDouble() }
                val unit = m.groupValues[2].lowercase()
                when {
                    unit.startsWith("min") -> exact = now.plusMinutes(n.toLong())
                    unit.startsWith("h") -> exact = now.plusMinutes((n * 60).toLong())
                    unit.startsWith("d") -> date = today.plusDays(n.toLong())
                    unit.startsWith("w") -> date = today.plusWeeks(n.toLong())
                    else -> date = today.plusMonths(n.toLong())
                }
            }
        }
        if (date == null && exact == null) word.find(text)?.let { m ->
            if (take(m)) when (m.groupValues[1].lowercase()) {
                "today" -> date = today
                "tonight" -> { date = today; tonight = true }
                "yesterday" -> date = today.minusDays(1)
                else -> date = today.plusDays(1)
            }
        }
        if (date == null && exact == null) nextWeek.find(text)?.let { m ->
            if (take(m)) date = if (m.groupValues[1].equals("week", true)) today.plusWeeks(1) else today.plusMonths(1)
        }
        if (date == null && exact == null) dayMonth.find(text)?.let { m ->
            val month = monthIndex(m.groupValues[2])
            val day = m.groupValues[1].toInt()
            if (day in 1..31 && take(m)) date = monthDate(today, month, day, m.groupValues[3])
        }
        if (date == null && exact == null) monthDay.find(text)?.let { m ->
            val month = monthIndex(m.groupValues[1])
            val day = m.groupValues[2].toInt()
            if (day in 1..31 && take(m)) date = monthDate(today, month, day, m.groupValues[3])
        }
        if (date == null && exact == null) slash.find(text)?.let { m ->
            val day = m.groupValues[1].toInt()
            val month = m.groupValues[2].toInt()
            if (day in 1..31 && month in 1..12 && take(m)) {
                date = monthDate(today, month, day, m.groupValues[3].let { if (it.length == 2) "20$it" else it })
            }
        }
        if (date == null && exact == null) weekday.find(text)?.let { m ->
            if (take(m)) {
                val target = DAYS.indexOf(m.groupValues[2].lowercase().take(3)) + 1
                var delta = (target - today.dayOfWeek.value + 7) % 7
                // "fri" said on a Friday means today if its time is still ahead, else next week.
                val t = time ?: LocalTime.of(DEFAULT_DUE_HOUR, 0)
                if (delta == 0 && (m.groupValues[1].equals("next", true) || !today.atTime(t).atZone(zone).isAfter(now))) delta = 7
                date = today.plusDays(delta.toLong())
            }
        }

        if (exact == null && date == null && time == null) return null
        val result: ZonedDateTime = when {
            exact != null -> exact!!
            else -> {
                val t = time ?: if (tonight) LocalTime.of(20, 0) else LocalTime.of(DEFAULT_DUE_HOUR, 0)
                var d = date
                if (d == null) {
                    d = today
                    if (!d.atTime(t).atZone(zone).isAfter(now)) d = d.plusDays(1) // a bare time: the next one
                }
                d.atTime(t).atZone(zone)
            }
        }
        val rest = StringBuilder()
        var pos = 0
        for (r in removed.sortedBy { it.first }) {
            rest.append(text, pos, r.first)
            pos = r.last + 1
        }
        rest.append(text, pos, text.length)
        val cleaned = rest.toString()
            .replace(Regex("\\s+(on|at|by|due|this)\\s*$", I), "")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
        return ParsedDue(result.toInstant().toEpochMilli(), cleaned.ifEmpty { text.trim() })
    }

    private fun monthIndex(name: String) = MONTHS.indexOf(name.lowercase().take(3)) + 1

    private fun monthDate(today: LocalDate, month: Int, day: Int, year: String): LocalDate {
        return runCatching {
            if (year.isNotEmpty()) LocalDate.of(year.toInt(), month, day)
            else {
                val d = LocalDate.of(today.year, month, day)
                if (d.isBefore(today)) d.plusYears(1) else d // forward-looking, like chrono's forwardDate
            }
        }.getOrDefault(today)
    }
}

/** Fuzzy keyword search, in the spirit of the website's Fuse.js (threshold 0.45, ignore location). */
object Fuzzy {
    private const val THRESHOLD = 0.45
    private const val MIN_SCORE = 0.25

    /** Smallest edit distance between [pattern] and any substring of [text]. */
    fun substringDistance(pattern: String, text: String): Int {
        if (pattern.isEmpty()) return 0
        var prev = IntArray(pattern.length + 1) { it }
        var best = prev[pattern.length]
        for (c in text) {
            val cur = IntArray(pattern.length + 1)
            for (j in 1..pattern.length) {
                val cost = if (pattern[j - 1] == c) 0 else 1
                cur[j] = min(min(prev[j] + 1, cur[j - 1] + 1), prev[j - 1] + cost)
            }
            best = min(best, cur[pattern.length])
            prev = cur
        }
        return best
    }

    private fun tokenScore(token: String, text: String): Double {
        if (text.contains(token)) return 1.0
        if (token.length < 3) return 0.0
        val ratio = substringDistance(token, text).toDouble() / token.length
        return if (ratio <= THRESHOLD) 1 - ratio else 0.0
    }

    /** 0 = no match, 1 = every word of the query found exactly. */
    fun score(text: String, query: String): Double {
        val tokens = query.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return 0.0
        val t = text.lowercase()
        val scores = tokens.map { tokenScore(it, t) }
        if (scores.any { it == 0.0 }) return 0.0
        return scores.average()
    }

    /** Items matching [query], best first (ties keep their original order). */
    fun <T> rank(items: List<T>, query: String, text: (T) -> String): List<T> =
        items.map { it to score(text(it), query) }
            .filter { it.second >= MIN_SCORE }
            .sortedByDescending { it.second }
            .map { it.first }
}

/** The small label over each run of tasks of the same age (newest first). Same buckets as app.js. */
fun ageLabel(date: LocalDateTime?, now: LocalDateTime): String {
    if (date == null) return "Older"
    val day = { n: Long -> now.toLocalDate().minusDays(n).atStartOfDay() }
    return when {
        !date.isBefore(day(0)) -> "Today"
        !date.isBefore(day(1)) -> "Yesterday"
        !date.isBefore(day(6)) -> "This week"
        !date.isBefore(day(30)) -> "Last month"
        date.year == now.year -> "This year"
        else -> date.year.toString()
    }
}

/** Short fingerprint of a text (FNV-1a + length), identical to textKey() in app.js. */
fun textKey(text: String): String {
    var h = 0x811c9dc5.toInt()
    for (c in text) h = (h xor c.code) * 0x01000193
    return "${(h.toLong() and 0xffffffffL).toString(36)}.${text.length}"
}

/** Open tasks soonest-due first (no deadline last); done tasks most recently changed first. */
fun <T> sortOpenTasks(tasks: List<T>, due: (T) -> Long?): List<T> =
    tasks.sortedBy { due(it) ?: Long.MAX_VALUE }

fun relativeTime(targetMs: Long, nowMs: Long): String {
    val mins = Math.round((targetMs - nowMs) / 60000.0)
    val abs = kotlin.math.abs(mins)
    val (n, unit) = when {
        abs < 60 -> mins to "minute"
        abs < 48 * 60 -> Math.round(mins / 60.0) to "hour"
        else -> Math.round(mins / 1440.0) to "day"
    }
    if (n == 0L) return "now"
    val a = kotlin.math.abs(n)
    val s = "$a $unit${if (a == 1L) "" else "s"}"
    return if (n > 0) "in $s" else "$s ago"
}

fun zoneNow(zone: ZoneId = ZoneId.systemDefault()): ZonedDateTime = ZonedDateTime.now(zone)

/** Inputs to merge: ids of a snapshot sorted newest-first by createdAt (nulls last). */
fun <T> newestFirst(items: List<T>, created: (T) -> Long?): List<T> =
    items.sortedByDescending { created(it) ?: 0L }
