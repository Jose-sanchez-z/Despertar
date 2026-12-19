package com.despertar.app

import java.time.*
import kotlin.random.Random

fun silent(minute: Int, from: Int, to: Int) =
    if (from <= to) minute in from until to else minute >= from || minute < to

// Overnight windows belong to the weekday on which they start.
fun nextAlarm(rule: Rule, now: ZonedDateTime, from: Int, to: Int,
              random: Random = Random.Default, afterWindow: LocalDate? = null): ZonedDateTime? {
    if (!rule.enabled) return null
    for (offset in -1L..8L) {
        val date = now.toLocalDate().plusDays(offset)
        if (date.dayOfWeek.value !in rule.days || (afterWindow != null && date <= afterWindow)) continue
        val end = if (rule.end < rule.start) rule.end + 1440 else rule.end
        val options = (rule.start..end).mapNotNull { m ->
            if (silent(m % 1440, from, to)) return@mapNotNull null
            val local = date.atStartOfDay().plusMinutes(m.toLong())
            val slot = local.atZone(now.zone)
            slot.takeIf { it.toLocalDateTime() == local && it.isAfter(now) }
        }
        options.randomOrNull(random)?.let { return it }
    }
    return null
}
fun clock(m: Int) = "%02d:%02d".format(m/60, m%60)
