package net.averkhoglyad.commersant.core.application.time

/**
 * Конфигурация времени партии.
 *
 * Источник требований: spec `add-game-time` «Длительность игрового дня в конфигурации».
 */
data class GameTimeConfig(
    /** Длительность одного игрового дня в реальном активном времени, мс. */
    val dayDurationMillis: Long = DEFAULT_DAY_DURATION_MILLIS,
) {
    companion object {
        /** Дефолт: три секунды активного времени на игровой день. */
        const val DEFAULT_DAY_DURATION_MILLIS: Long = 3_000
    }
}
