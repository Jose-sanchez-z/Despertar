package com.despertar.app

import java.time.*
import kotlin.math.abs

fun coverage(read: Collection<Int>, scope: List<Int> = Canon.keys): Float {
    val set = read.toSet()
    return scope.filter { it in set }.sumOf { Canon.count(it) }.toFloat() /
        scope.sumOf { Canon.count(it) }.coerceAtLeast(1)
}

fun completed(read: Set<Int>, scope: List<Int> = Canon.keys) = scope.isNotEmpty() && read.containsAll(scope)
data class Streak(val current: Int, val best: Int)
fun streak(instants: List<Long>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Streak {
    val dates = instants.map { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        .filter { it <= today }.toSortedSet()
    var last: LocalDate? = null
    var run = 0
    var best = 0
    for (date in dates) {
        run = if (last?.plusDays(1) == date) run+1 else 1
        best = maxOf(run, best)
        last = date
    }
    return Streak(if (last == today || last == today.minusDays(1)) run else 0, best)
}

enum class Preset(val title: String, val books: IntRange, val days: Int) {
    YEAR("Biblia en un año", 1..66, 365), NEW("Nuevo Testamento", 40..66, 90),
    GOSPELS("Evangelios", 40..43, 30), WISDOM("Salmos y Proverbios", 19..20, 31),
    CUSTOM("Personalizado", 1..66, 30)
}

// Nearest cumulative verse boundary, reserving a chapter for every remaining day.
fun distribute(plan: ReadingPlan, keys: List<Int>, days: Int, start: LocalDate): List<PlanDay> {
    require(days in 1..keys.size && keys == keys.distinct().sorted())
    require(plan.weekdays.isNotEmpty() && plan.weekdays.all { it in 1..7 })
    val total = keys.sumOf { Canon.count(it) }
    var date = start
    var verses = 0
    var cursor = 0
    return (1..days).map { i ->
        while (date.dayOfWeek.value !in plan.weekdays) date = date.plusDays(1)
        val begin = cursor
        val target = total.toDouble()*i/days
        verses += Canon.count(keys[cursor++])
        while (cursor < keys.size - (days-i)) {
            val more = Canon.count(keys[cursor])
            if (abs(verses + more - target) > abs(verses - target)) break
            verses += more
            cursor++
        }
        PlanDay(plan.id, date.toString(), keys.subList(begin, cursor).toList()).also { date = date.plusDays(1) }
    }
}

fun adjust(plan: ReadingPlan, rows: List<PlanDay>, done: Set<Int>, start: LocalDate): List<PlanDay> {
    val left = rows.flatMap { it.passages }.filterNot { it in done }.sorted()
    if (left.isEmpty()) return emptyList()
    val slots = rows.count { it.date >= start.toString() }.takeIf { it > 0 }
        ?: rows.count { row -> row.passages.any { it !in done } }
    return distribute(plan, left, minOf(slots, left.size), start)
}

data class Schedule(val plan: ReadingPlan, val rows: List<PlanDay>, val done: Set<Int>) {
    fun pending(date: String) = rows.firstOrNull { it.date == date }?.passages.orEmpty().filterNot { it in done }
    val remaining get() = rows.flatMap { it.passages }.filterNot { it in done }
}

fun scheduleFor(plans: List<ReadingPlan>, days: List<PlanDay>, progress: List<PlanProgress>): Schedule? {
    val active = plans.singleOrNull { it.active } ?: return null
    return Schedule(active, days.filter { it.planId == active.id }.sortedBy { it.date },
        progress.filter { it.planId == active.id }.map { it.chapterKey }.toSet())
}
