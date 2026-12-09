package net.averkhoglyad.commersant.core.application.month

import net.averkhoglyad.commersant.core.domain.event.TaxKind
import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.TestGameSessions
import net.averkhoglyad.commersant.core.ports.random.RandomSource
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

private val MAY_31 = LocalDate.of(1999, 5, 31)
private val JUNE_1 = LocalDate.of(1999, 6, 1)

/**
 * Источник случайности закрытия мая без условных ветвей: три начисления, отопление,
 * `R1`/`R2` долговой пары блока 5, `R1`/`R2` кредитной пары и порог 6c `0.75`
 * (пересчёта цен нет). Ровно девять розыгрышей; [calls] фиксирует фактический порядок
 * обращений, [remaining] — неопрошенный хвост.
 */
private class EstateRecordingRandomSource : RandomSource {

    private val intQueue = ArrayDeque(listOf(1, 2, 3))
    private val doubleQueue = ArrayDeque(listOf(0.5, 0.0, 0.0, 0.0, 0.0, 0.75))

    /** Журнал фактических обращений в порядке вызова: `int(from,until)` и `double`. */
    val calls = mutableListOf<String>()

    /** Число неопрошенных розыгрышей; ненулевое значение означает нехватку обращений. */
    val remaining: Int get() = intQueue.size + doubleQueue.size

    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int {
        calls += "int($fromInclusive,$untilExclusive)"
        val value = intQueue.removeFirstOrNull()
            ?: error("unexpected nextInt($fromInclusive, $untilExclusive): no scripted values left")
        check(value in fromInclusive until untilExclusive) {
            "scripted value $value is out of requested range [$fromInclusive, $untilExclusive)"
        }
        return value
    }

    override fun nextDouble(): Double {
        calls += "double"
        return doubleQueue.removeFirstOrNull()
            ?: error("unexpected nextDouble(): no scripted values left")
    }
}

/** Канонический журнал девяти розыгрышей мая без условных ветвей (`MonthDrawOrderTest`). */
private val MAY_NINE_DRAW_ORDER = listOf(
    "int(1,100001)",
    "int(1,100001)",
    "int(1,100001)",
    "double",
    "double",
    "double",
    "double",
    "double",
    "double",
)

/**
 * Сборная сессия закрытия мая с заданным имуществом; прочие поля — фикстура.
 * Заметность `340` даёт ставку блока 5 равной `37` — clamp 6a не потребляется,
 * поэтому скрипт закрытия мая без условных ветвей — ровно девять розыгрышей.
 */
private fun maySessionWithEstate(estate: Estate): GameSession {
    val base = TestGameSessions.assembled(date = MAY_31)
    return base.copy(
        player = base.player.copy(notability = 340.0),
        estate = estate,
    )
}

private fun closeMay(session: GameSession, random: RandomSource): MonthCloseResult =
    MonthClose.close(
        session = session,
        previousDate = MAY_31,
        nextDate = JUNE_1,
        random = random,
    )

/**
 * Раздел состояния имущества в payload `MonthClosed` (change `add-estate-state`, delta
 * `game/month`, требование «Раздел состояния имущества в payload»).
 *
 * Доказывается: раздел равен имуществу входного снимка и снимка результата, передаётся
 * полностью (включая граничные нулевые значения) и не расходует розыгрышей месяца.
 * Прежние разделы payload проверяются в `MonthCloseTest`, порядок «снапшот, затем
 * событие» — в `GameEngineTest`.
 */
class MonthCloseEstatePayloadTest {

    @Test
    fun `month closed estate equals session and result snapshot estate`() {
        val estate = Estate(
            carLevel = 7,
            carValue = BigDecimal("99999.00"),
            houseLevel = 2,
            houseValue = BigDecimal("12345.67"),
            oil = 299.0,
            land = 50.0,
        )
        val random = EstateRecordingRandomSource()

        val result = closeMay(maySessionWithEstate(estate), random)

        assertEquals(estate, result.event.estate)
        assertEquals(result.session.estate, result.event.estate)
        assertEquals(7, result.event.estate.carLevel)
        assertEquals(BigDecimal("99999.00"), result.event.estate.carValue)
        assertEquals(2, result.event.estate.houseLevel)
        assertEquals(BigDecimal("12345.67"), result.event.estate.houseValue)
        assertEquals(299.0, result.event.estate.oil)
        assertEquals(50.0, result.event.estate.land)
        assertEquals(
            listOf(TaxKind.INCOME, TaxKind.HOUSE, TaxKind.LAND),
            result.event.taxes.map { charge -> charge.kind },
        )
        assertEquals(0, random.remaining)
    }

    @Test
    fun `boundary estate is passed fully into the payload`() {
        val boundary = Estate(
            carLevel = 1,
            carValue = BigDecimal("0.00"),
            houseLevel = 1,
            houseValue = BigDecimal("0.00"),
            oil = 0.0,
            land = 0.0,
        )
        val random = EstateRecordingRandomSource()

        val result = closeMay(maySessionWithEstate(boundary), random)

        assertEquals(boundary, result.event.estate)
        assertEquals(1, result.event.estate.carLevel)
        assertEquals(BigDecimal("0.00"), result.event.estate.carValue)
        assertEquals(1, result.event.estate.houseLevel)
        assertEquals(BigDecimal("0.00"), result.event.estate.houseValue)
        assertEquals(0.0, result.event.estate.oil)
        assertEquals(0.0, result.event.estate.land)
        assertEquals(boundary, result.session.estate)
        assertEquals(0, random.remaining)
    }

    @Test
    fun `estate section consumes no random draws of the month`() {
        val first = EstateRecordingRandomSource()
        val second = EstateRecordingRandomSource()

        closeMay(
            maySessionWithEstate(
                Estate(
                    carLevel = 1,
                    carValue = BigDecimal("0.00"),
                    houseLevel = 1,
                    houseValue = BigDecimal("0.00"),
                    oil = 0.0,
                    land = 0.0,
                ),
            ),
            first,
        )
        closeMay(
            maySessionWithEstate(
                Estate(
                    carLevel = 7,
                    carValue = BigDecimal("99999.00"),
                    houseLevel = 2,
                    houseValue = BigDecimal("12345.67"),
                    oil = 299.0,
                    land = 50.0,
                ),
            ),
            second,
        )

        assertEquals(MAY_NINE_DRAW_ORDER, first.calls)
        assertEquals(first.calls, second.calls)
        assertEquals(0, first.remaining)
        assertEquals(0, second.remaining)
    }
}
