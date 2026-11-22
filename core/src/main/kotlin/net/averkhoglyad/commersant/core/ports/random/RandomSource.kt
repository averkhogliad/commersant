package net.averkhoglyad.commersant.core.ports.random

/**
 * Порт источника случайных чисел.
 *
 * Оригинал использует LCG; выбор реализации (портированный LCG или современный
 * ГСЧ) не закрыт решением B3.5. Ядро зависит только от этого интерфейса.
 *
 * Источник: `docs/original/7_RE_tasks_backlog.md` §3 (B3.5).
 */
interface RandomSource {
    /** Целое в диапазоне `[fromInclusive, untilExclusive)`. */
    fun nextInt(fromInclusive: Int, untilExclusive: Int): Int

    /** Дробное в диапазоне `[0.0, 1.0)`. */
    fun nextDouble(): Double
}
