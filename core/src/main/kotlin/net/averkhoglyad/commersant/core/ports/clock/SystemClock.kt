package net.averkhoglyad.commersant.core.ports.clock

/**
 * Системная монотонная реализация порта времени: `System.nanoTime`.
 *
 * Точка сборки подставляет её движку; платформенный код напрямую к часам не обращается.
 */
object SystemClock : Clock {

    override fun monotonicMillis(): Long = System.nanoTime() / 1_000_000
}
