package br.com.jarvis.tasks

import java.time.*

fun recurrence(start: LocalDateTime, rule: String, after: LocalDateTime): LocalDateTime {
    val base = maxOf(start,after)
    if (rule == "anual") {
        var year = base.year
        val date = MonthDay.from(start)
        while (true) {
            if (date.isValidYear(year)) {
                val next = date.atYear(year).atTime(start.toLocalTime())
                if (next > base) return next
            }
            year++
        }
    }
    val days = when(rule) {
        "diaria" -> 1
        "semanal" -> 7
        else -> rule.removePrefix("intervalo ").toIntOrNull()?.also { require(it in 1..3650) }
    }
    if (days != null) {
        val count = java.time.temporal.ChronoUnit.DAYS.between(start,base) / days + 1
        return start.plusDays(count * days)
    }
    val week = if (rule == "uteis") (1..5).toList() else rule.split(",").map { it.trim().toInt().also { n -> require(n in 1..7) } }
    var date = base.toLocalDate().atTime(start.toLocalTime())
    while (date <= base || date.dayOfWeek.value !in week) date = date.plusDays(1)
    return date
}
