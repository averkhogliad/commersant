package net.averkhoglyad.commersant.core.domain.time

import java.time.LocalDate

/**
 * Честный календарь партии.
 *
 * Заменяет доменную дату оригинала с транзитным 13-м месяцем (см.
 * `docs/original/6_technical_constraints.md` §2.4.2): календарная арифметика
 * делегируется `LocalDate` — високосность, длины месяцев и переход к следующему
 * месяцу/году гарантированы JDK. День недели — ISO-порядок: понедельник=1..воскресенье=7.
 *
 * Решение: design `add-game-time` §«Движок — накопление, одна смена за дельту»;
 * отдельная арифметика месяцев не пишется.
 */
object GameCalendar {

    /** Следующий календарный день; переход месяца и года гарантирует `LocalDate`. */
    fun nextDay(date: LocalDate): LocalDate = date.plusDays(1)
}
