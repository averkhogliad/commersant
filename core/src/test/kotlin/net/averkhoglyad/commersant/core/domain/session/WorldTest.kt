package net.averkhoglyad.commersant.core.domain.session

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

/**
 * Помесячная история цен в [World] и единая точка изменения цены.
 *
 * Источник: change `add-price-history`, spec `game/world` («Помесячная история цен
 * в снимке партии», «Единая точка изменения цены»), design §«Поля истории в `World`».
 */
class WorldTest {

    // Конструирование: стартовый сид и инвариант «последняя запись = текущая цена»

    @Test
    fun `default histories hold one entry equal to the current price`() {
        val world = world()

        assertEquals(listOf(MoneyMath.of(250)), world.landPriceHistory)
        assertEquals(listOf(MoneyMath.of(25)), world.oilPriceHistory)
        assertEquals(world.landPrice, world.landPriceHistory.last())
        assertEquals(world.globalOilPrice, world.oilPriceHistory.last())
    }

    @Test
    fun `default histories are derived from constructor prices`() {
        val world = world(landPrice = MoneyMath.of(300), oilPrice = MoneyMath.of(30))

        assertEquals(listOf(MoneyMath.of(300)), world.landPriceHistory)
        assertEquals(listOf(MoneyMath.of(30)), world.oilPriceHistory)
    }

    @Test
    fun `constructor accepts explicit history whose last entry equals the current price`() {
        val world = world(
            landPriceHistory = listOf(MoneyMath.of(200), MoneyMath.of(250)),
            oilPriceHistory = listOf(MoneyMath.of(20), MoneyMath.of(25)),
        )

        assertEquals(listOf(MoneyMath.of(200), MoneyMath.of(250)), world.landPriceHistory)
        assertEquals(listOf(MoneyMath.of(20), MoneyMath.of(25)), world.oilPriceHistory)
    }

    @Test
    fun `history entries have money scale two`() {
        val world = world()

        assertTrue(world.landPriceHistory.all { it.scale() == MoneyMath.MONEY_SCALE })
        assertTrue(world.oilPriceHistory.all { it.scale() == MoneyMath.MONEY_SCALE })
    }

    @Test
    fun `empty history is rejected`() {
        assertFailsWith<IllegalArgumentException> { world(landPriceHistory = emptyList()) }
        assertFailsWith<IllegalArgumentException> { world(oilPriceHistory = emptyList()) }
    }

    @Test
    fun `history with last entry different from current price is rejected`() {
        assertFailsWith<IllegalArgumentException> {
            world(landPriceHistory = listOf(MoneyMath.of(249)))
        }
        assertFailsWith<IllegalArgumentException> {
            world(oilPriceHistory = listOf(MoneyMath.of(24)))
        }
    }

    @Test
    fun `history entry without money scale is rejected`() {
        assertFailsWith<IllegalArgumentException> {
            world(landPriceHistory = listOf(BigDecimal("250.0")))
        }
        assertFailsWith<IllegalArgumentException> {
            world(oilPriceHistory = listOf(BigDecimal("25.0")))
        }
    }

    // Единая точка изменения цены: withNewMonthPrices — append

    @Test
    fun `withNewMonthPrices appends exactly one entry to each history`() {
        val world = world()

        val updated = world.withNewMonthPrices(landPrice = MoneyMath.of(300), oilPrice = MoneyMath.of(30))

        assertEquals(listOf(MoneyMath.of(250), MoneyMath.of(300)), updated.landPriceHistory)
        assertEquals(listOf(MoneyMath.of(25), MoneyMath.of(30)), updated.oilPriceHistory)
        assertEquals(MoneyMath.of(300), updated.landPrice)
        assertEquals(MoneyMath.of(30), updated.globalOilPrice)
        assertEquals(updated.landPrice, updated.landPriceHistory.last())
        assertEquals(updated.globalOilPrice, updated.oilPriceHistory.last())
    }

    @Test
    fun `withNewMonthPrices preserves existing entries and other world fields`() {
        val world = world(
            landPriceHistory = listOf(MoneyMath.of(220), MoneyMath.of(250)),
            oilPriceHistory = listOf(MoneyMath.of(21), MoneyMath.of(25)),
        )

        val updated = world.withNewMonthPrices(landPrice = MoneyMath.of(300), oilPrice = MoneyMath.of(30))

        assertEquals(world.landPriceHistory, updated.landPriceHistory.dropLast(1))
        assertEquals(world.oilPriceHistory, updated.oilPriceHistory.dropLast(1))
        assertEquals(world.houseTaxMultiplier, updated.houseTaxMultiplier)
        assertEquals(world.landTaxMultiplier, updated.landTaxMultiplier)
        assertEquals(world.heatingOilCost, updated.heatingOilCost)
        assertEquals(world.incomeTaxRate, updated.incomeTaxRate)
        assertEquals(world.creditInterest, updated.creditInterest)
        assertEquals(world.debtInterest, updated.debtInterest)
        assertEquals(world.carPayoutRoll, updated.carPayoutRoll)
        assertEquals(world.insurancePercent, updated.insurancePercent)
        assertEquals(world.brokenCarModels, updated.brokenCarModels)
    }

    @Test
    fun `withNewMonthPrices normalizes new entries to money scale`() {
        val updated = world().withNewMonthPrices(
            landPrice = BigDecimal("300.005"),
            oilPrice = BigDecimal("30.5"),
        )

        assertEquals(MoneyMath.of(BigDecimal("300.005")), updated.landPrice)
        assertEquals(MoneyMath.of(BigDecimal("30.5")), updated.globalOilPrice)
        assertEquals(MoneyMath.MONEY_SCALE, updated.landPriceHistory.last().scale())
        assertEquals(MoneyMath.MONEY_SCALE, updated.oilPriceHistory.last().scale())
    }

    @Test
    fun `series of new month prices grows each history by one entry per call`() {
        var world = world()

        repeat(3) { index ->
            world = world.withNewMonthPrices(
                landPrice = MoneyMath.of(251 + index),
                oilPrice = MoneyMath.of(26 + index),
            )

            assertEquals(2 + index, world.landPriceHistory.size)
            assertEquals(2 + index, world.oilPriceHistory.size)
            assertEquals(world.landPrice, world.landPriceHistory.last())
            assertEquals(world.globalOilPrice, world.oilPriceHistory.last())
        }
    }

    // Единая точка изменения цены: withPriceRevision — замена последней записи

    @Test
    fun `withPriceRevision keeps the number of entries and replaces the last one`() {
        val world = world(
            landPriceHistory = listOf(MoneyMath.of(200), MoneyMath.of(250)),
            oilPriceHistory = listOf(MoneyMath.of(20), MoneyMath.of(25)),
        )

        val updated = world.withPriceRevision(landPrice = MoneyMath.of(260), oilPrice = MoneyMath.of(27))

        assertEquals(2, updated.landPriceHistory.size)
        assertEquals(listOf(MoneyMath.of(200), MoneyMath.of(260)), updated.landPriceHistory)
        assertEquals(2, updated.oilPriceHistory.size)
        assertEquals(listOf(MoneyMath.of(20), MoneyMath.of(27)), updated.oilPriceHistory)
        assertEquals(MoneyMath.of(260), updated.landPrice)
        assertEquals(MoneyMath.of(27), updated.globalOilPrice)
    }

    @Test
    fun `withPriceRevision on a single entry history keeps exactly one entry`() {
        val updated = world().withPriceRevision(landPrice = MoneyMath.of(260), oilPrice = MoneyMath.of(27))

        assertEquals(listOf(MoneyMath.of(260)), updated.landPriceHistory)
        assertEquals(listOf(MoneyMath.of(27)), updated.oilPriceHistory)
    }

    @Test
    fun `revision after appends keeps the record count and replaces only the last entry`() {
        val world = world()
            .withNewMonthPrices(landPrice = MoneyMath.of(260), oilPrice = MoneyMath.of(26))
            .withNewMonthPrices(landPrice = MoneyMath.of(270), oilPrice = MoneyMath.of(27))

        val revised = world.withPriceRevision(
            landPrice = MoneyMath.of(275),
            oilPrice = MoneyMath.of(BigDecimal("27.5")),
        )

        assertEquals(
            listOf(MoneyMath.of(250), MoneyMath.of(260), MoneyMath.of(275)),
            revised.landPriceHistory,
        )
        assertEquals(
            listOf(MoneyMath.of(25), MoneyMath.of(26), MoneyMath.of(BigDecimal("27.5"))),
            revised.oilPriceHistory,
        )
        assertEquals(3, revised.landPriceHistory.size)
        assertEquals(3, revised.oilPriceHistory.size)
        assertEquals(revised.landPrice, revised.landPriceHistory.last())
        assertEquals(revised.globalOilPrice, revised.oilPriceHistory.last())
    }

    // Негатив: рассинхрон через прямой copy не проходит инвариант init

    @Test
    fun `direct copy that changes only the current price breaks the init invariant`() {
        val world = world()

        assertFailsWith<IllegalArgumentException> { world.copy(landPrice = MoneyMath.of(300)) }
        assertFailsWith<IllegalArgumentException> { world.copy(globalOilPrice = MoneyMath.of(30)) }
    }

    @Test
    fun `direct copy with a desynchronized history breaks the init invariant`() {
        val world = world()

        assertFailsWith<IllegalArgumentException> {
            world.copy(landPriceHistory = world.landPriceHistory + MoneyMath.of(300))
        }
        assertFailsWith<IllegalArgumentException> {
            world.copy(oilPriceHistory = world.oilPriceHistory.dropLast(1) + MoneyMath.of(30))
        }
    }

    // Чистота обновлений: исходный мир не мутируется

    @Test
    fun `updates do not mutate the source world`() {
        val world = world()

        val appended = world.withNewMonthPrices(landPrice = MoneyMath.of(300), oilPrice = MoneyMath.of(30))
        val revised = world.withPriceRevision(landPrice = MoneyMath.of(260), oilPrice = MoneyMath.of(27))

        assertNotSame(world, appended)
        assertNotSame(world, revised)
        assertEquals(listOf(MoneyMath.of(250)), world.landPriceHistory)
        assertEquals(listOf(MoneyMath.of(25)), world.oilPriceHistory)
        assertEquals(MoneyMath.of(250), world.landPrice)
        assertEquals(MoneyMath.of(25), world.globalOilPrice)
    }

    /** Мир со стартовыми значениями; истории по умолчанию — одна запись на ряд. */
    private fun world(
        landPrice: BigDecimal = MoneyMath.of(250),
        oilPrice: BigDecimal = MoneyMath.of(25),
        landPriceHistory: List<BigDecimal> = listOf(landPrice),
        oilPriceHistory: List<BigDecimal> = listOf(oilPrice),
    ): World = World(
        houseTaxMultiplier = 0.07,
        landTaxMultiplier = 0.01,
        landPrice = landPrice,
        globalOilPrice = oilPrice,
        heatingOilCost = MoneyMath.of(5),
        incomeTaxRate = 2.0,
        creditInterest = 10,
        debtInterest = 10,
        carPayoutRoll = 75,
        insurancePercent = 75,
        brokenCarModels = List(World.BROKEN_CAR_MODELS_COUNT) { false },
        landPriceHistory = landPriceHistory,
        oilPriceHistory = oilPriceHistory,
    )
}
