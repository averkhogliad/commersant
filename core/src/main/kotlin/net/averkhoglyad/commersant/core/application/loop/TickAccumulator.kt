package net.averkhoglyad.commersant.core.application.loop

/**
 * Накапливает реальное время и отдаёт целое число игровых тиков.
 *
 * Документация: `docs/original/6_technical_constraints.md` §3.1 — в ремейке нужен
 * аккуратный `delta-time` аккумулятор без дрейфа времени.
 *
 * Класс не привязан к потокам и портам: вызывающая сторона передаёт прошедшие
 * миллисекунды. Это сохраняет `core` чистым Kotlin-модулем.
 */
class TickAccumulator(
    private val tickDurationMillis: Long,
) {
    init {
        require(tickDurationMillis > 0) { "tickDurationMillis must be > 0, was $tickDurationMillis" }
    }

    private var remainder: Long = 0

    /** Остаток, не достаточный для целого тика, в миллисекундах. */
    val remainderMillis: Long
        get() = remainder

    /**
     * Добавляет [deltaMillis] и возвращает число целых тиков.
     */
    fun advance(deltaMillis: Long): Int {
        require(deltaMillis >= 0) { "deltaMillis must be >= 0, was $deltaMillis" }

        val total = remainder + deltaMillis
        val ticks = total / tickDurationMillis
        remainder = total % tickDurationMillis
        return ticks.toInt()
    }

    /** Сбрасывает накопленный остаток, например при тактической паузе. */
    fun reset() {
        remainder = 0
    }
}
