package net.averkhoglyad.commersant.core.application.month

import net.averkhoglyad.commersant.core.domain.event.BankUpdate
import net.averkhoglyad.commersant.core.domain.event.MoneyDelta
import net.averkhoglyad.commersant.core.domain.event.MonthClosed
import net.averkhoglyad.commersant.core.domain.event.PriceAsset
import net.averkhoglyad.commersant.core.domain.event.PriceUpdate
import net.averkhoglyad.commersant.core.domain.event.TaxCharge
import net.averkhoglyad.commersant.core.domain.event.TaxKind
import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.ports.random.RandomSource
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/**
 * Заглушечный месячный расчёт на границе месяца (требования R-M5, R-M5b, R-M5c, R-M6, R-M7).
 *
 * Расчёт чистый по отношению к снимку: входной [GameSession] не мутируется, результат —
 * [MonthCloseResult] с новым снимком и событием [MonthClosed]. Все эффекты месяца
 * применяются к снимку до публикации события, поэтому снимок остаётся источником истины.
 *
 * Что делает заглушка на каждом закрытии месяца:
 * - начисляет налог, счёт за дом и счёт за землю одним розыгрышем каждый в диапазоне
 *   `0.01..1000.00` и списывает их с баланса (отрицательный баланс допустим);
 * - начисляет проценты по вкладам и кредитам по текущим ставкам ядра `creditInterest` и
 *   `debtInterest`; ставки и месячные массивы вкладов/кредитов не пересчитываются;
 * - меняет цены земли и нефти на `-5%..+5%` и записывает новые цены в истории цен за
 *   наступивший месяц.
 *
 * Не применяет вероятности, пороги и формулы §9 оригинала (включая `R < 0.75`), не
 * подчиняет счета периодичности оригинала (дом — каждый третий месяц, земля — каждый
 * четвёртый), не трогает отопление, таблицы стоимостей активов и банковские операции.
 *
 * Источник: `openspec/changes/add-month-events/specs/game/month/spec.md`;
 * design `add-month-events` §«Заглушечный месячный расчёт».
 */
object MonthClose {

    /** Минимальное начисление месяца в копейках: `0.01`. */
    const val CHARGE_MIN_CENTS: Int = 1

    /** Верхняя граница розыгрыша начисления (исключающая) в копейках: `1000.00`. */
    const val CHARGE_UNTIL_CENTS: Int = 100_001

    /** Минимальное изменение цены за месяц в базисных пунктах: `-5%`. */
    const val PRICE_CHANGE_MIN_BPS: Int = -500

    /** Верхняя граница изменения цены (исключающая) в базисных пунктах: `+5%`. */
    const val PRICE_CHANGE_UNTIL_BPS: Int = 501

    /** Масштаб процентов: ставка ядра — целое число процентов. */
    private val PERCENT: BigDecimal = BigDecimal.valueOf(100L)

    /** Масштаб базисных пунктов: `500` базисных пунктов — это `5%`. */
    private val BASIS_POINTS: BigDecimal = BigDecimal.valueOf(10_000L)

    /**
     * Применяет месячный расчёт к [session] на границе месяца.
     *
     * @param previousDate последний день закрываемого месяца; из него берётся [MonthClosed.closedMonth]
     * @param nextDate первый день наступившего месяца; его номер выбирает слот истории цен
     * @param random единый источник случайности партии; за вызов расходуется ровно пять розыгрышей
     */
    fun close(
        session: GameSession,
        previousDate: LocalDate,
        nextDate: LocalDate,
        random: RandomSource,
    ): MonthCloseResult {
        val income = charge(random)
        val house = charge(random)
        val land = charge(random)

        val charges = listOf(
            TaxCharge(kind = TaxKind.INCOME, amount = income),
            TaxCharge(kind = TaxKind.HOUSE, amount = house),
            TaxCharge(kind = TaxKind.LAND, amount = land),
        )

        val balance = MoneyMath.normalize(
            session.player.balance
                .subtract(income)
                .subtract(house)
                .subtract(land),
        )

        val depositsPrevious = session.player.depositsTotal
        val depositsCurrent = accrue(depositsPrevious, session.world.creditInterest)
        val loansPrevious = session.player.loansTotal
        val loansCurrent = accrue(loansPrevious, session.world.debtInterest)

        val landPrice = updatePrice(session.world.landPrice, random)
        val oilPrice = updatePrice(session.world.globalOilPrice, random)

        val monthIndex = nextDate.monthValue - 1
        val landHistory = session.monthly.landHistory.toMutableList()
        landHistory[monthIndex] = landPrice
        val oilHistory = session.monthly.oilHistory.toMutableList()
        oilHistory[monthIndex] = oilPrice

        val updatedSession = session.copy(
            world = session.world.copy(
                landPrice = landPrice,
                globalOilPrice = oilPrice,
            ),
            player = session.player.copy(
                balance = balance,
                depositsTotal = depositsCurrent,
                loansTotal = loansCurrent,
            ),
            monthly = session.monthly.copy(
                landHistory = landHistory,
                oilHistory = oilHistory,
            ),
        )

        val event = MonthClosed(
            closedMonth = YearMonth.from(previousDate),
            taxes = charges,
            bankUpdate = BankUpdate(
                deposits = MoneyDelta(previous = depositsPrevious, current = depositsCurrent),
                loans = MoneyDelta(previous = loansPrevious, current = loansCurrent),
            ),
            priceUpdates = listOf(
                PriceUpdate(asset = PriceAsset.LAND, previous = session.world.landPrice, current = landPrice),
                PriceUpdate(asset = PriceAsset.OIL, previous = session.world.globalOilPrice, current = oilPrice),
            ),
        )

        return MonthCloseResult(session = updatedSession, event = event)
    }

    /** Начисление месяца: один розыгрыш в копейках в диапазоне `0.01..1000.00`. */
    private fun charge(random: RandomSource): BigDecimal =
        MoneyMath.ofCents(random.nextInt(fromInclusive = CHARGE_MIN_CENTS, untilExclusive = CHARGE_UNTIL_CENTS))

    /** Проценты по сумме: `amount + round(amount × percent / 100)`, `HALF_UP`, scale 2. */
    private fun accrue(amount: BigDecimal, percent: Int): BigDecimal {
        val accrued = MoneyMath.multiplyBy(amount, BigDecimal.valueOf(percent.toLong()).divide(PERCENT))
        return MoneyMath.normalize(amount.add(accrued))
    }

    /** Новая цена: `old × (1 + bps / 10000)`, `HALF_UP` до scale 2, не ниже `0.01`. */
    private fun updatePrice(price: BigDecimal, random: RandomSource): BigDecimal {
        val basisPoints = random.nextInt(
            fromInclusive = PRICE_CHANGE_MIN_BPS,
            untilExclusive = PRICE_CHANGE_UNTIL_BPS,
        )
        val factor = BigDecimal.ONE.add(BigDecimal.valueOf(basisPoints.toLong()).divide(BASIS_POINTS))
        return MoneyMath.min(MoneyMath.normalize(price.multiply(factor)))
    }
}
