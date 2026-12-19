package com.despertar.app

import java.time.*
import java.time.temporal.ChronoUnit

fun review(card: MemorizeCard, known: Boolean, now: Long): MemorizeCard {
    val box = if (known) (card.box + 1).coerceAtMost(5) else 1
    return card.copy(box = box, nextReviewAt = now + (1L shl (box-1)) * 86400000L)
}

fun daysBetween(start: LocalDate, end: LocalDate) = ChronoUnit.DAYS.between(start, end)
fun yearPercent(day: LocalDate) = 100 * day.dayOfYear / day.lengthOfYear()
fun memento(s: Settings, day: LocalDate = LocalDate.now()): String? {
    val parts = mutableListOf<String>()
    if (s.birth.isNotEmpty()) parts += "${daysBetween(LocalDate.parse(s.birth), day)} días vividos"
    if (s.deadline.isNotEmpty()) {
        val left = daysBetween(day, LocalDate.parse(s.deadline))
        parts += s.goal + when {
            left == 0L -> " · hoy"
            left < 0L -> " · hace ${-left} días"
            else -> " · faltan $left días"
        }
    }
    if (parts.isEmpty()) return null
    return (parts + "${yearPercent(day)} % del año").joinToString("\n")
}
