package net.averkhoglyad.commersant.core.ports.clock

/**
 * Порт источника времени.
 *
 * Ядро не обращается к системным часам напрямую: это делает реализация порта
 * в платформенном модуле. Требование детерминизма — ADR 0001, `docs/original/6` §1.
 */
fun interface Clock {
    /** Монотонное время в миллисекундах. */
    fun monotonicMillis(): Long
}
