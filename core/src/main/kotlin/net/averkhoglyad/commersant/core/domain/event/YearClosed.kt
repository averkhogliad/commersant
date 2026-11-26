package net.averkhoglyad.commersant.core.domain.event

/**
 * Год закрыт: календарная граница 31 декабря → 1 января пройдена, снимок уже отражает
 * наступивший год.
 *
 * Чистое уведомление: годовых расчётов, начислений, лотереи и лидерборда нет
 * (change `add-year-events`, R-Y4).
 *
 * @property closedYear закрывшийся год, а не наступивший: переход 31 декабря 1999 →
 * 1 января 2000 несёт `1999`
 */
data class YearClosed(
    val closedYear: Int,
) : GameEvent
