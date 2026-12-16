package net.averkhoglyad.commersant.core.application.estate

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.AssetInsurance
import net.averkhoglyad.commersant.core.domain.session.AssetPrices
import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.EstateTradeRejectionReason
import net.averkhoglyad.commersant.core.domain.session.EstateTradeResult
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import net.averkhoglyad.commersant.core.ports.random.RandomSource
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Результат применения торгового интента: снимок после применения и явный результат.
 *
 * Паттерн `BankOperationOutcome` / `MonthCloseResult`: [session] — источник истины,
 * [result] лишь описывает переход. При отказе [session] тождественно равен входному
 * снимку (баланс, уровни, стоимости, страховочные поля и запасы не тронуты).
 *
 * @property session снимок после применения интента (входной — при отказе)
 * @property result явный результат: применено или отказ с причиной
 */
data class EstateTradeOutcome(
    val session: GameSession,
    val result: EstateTradeResult,
)

/**
 * Чистое применение торговых интентов к снимку партии.
 *
 * Правила цен, проверок и отказов — в KDoc [apply].
 */
object EstateTrade {

    /** Нижняя граница покупаемых уровней уровневого актива. */
    private const val MIN_LEVEL: Int = 1

    /** Уровень отсутствующего актива; стоимость отсутствующего актива равна нулю. */
    private const val ABSENT_LEVEL: Int = 0

    /** Денежный ноль scale 2 для стоимости отсутствующего актива. */
    private val ABSENT_VALUE: BigDecimal = MoneyMath.of(0)

    /** Верхняя граница уровней уровневого актива — число уровней таблицы цен. */
    private const val MAX_LEVEL: Int = AssetPrices.LEVELS_COUNT

    /** Делитель четверти стоимости в формуле премии. */
    private val PREMIUM_QUARTER_DIVISOR: BigDecimal = BigDecimal.valueOf(4L)

    /** Доля стоимости в формуле премии — `стоимость / 10`. */
    private val PREMIUM_TENTH_DIVISOR: BigDecimal = BigDecimal.TEN

    /** Множитель доли премии в формуле процента покрытия. */
    private val PERCENT_MULTIPLIER: BigDecimal = BigDecimal.valueOf(100L)

    /** База процента покрытия в формуле `70 + 100 × премия / стоимость`. */
    private val PERCENT_BASE: BigDecimal = BigDecimal.valueOf(70L)

    /**
     * Применяет интент [intent] к снимку [session] и сообщает явный результат.
     *
     * Функция не мутирует входной снимок и не создаёт источник случайности. Успешная
     * покупка уровневого актива расходует ровно один `RandomReal` из [random]; отказ
     * покупки, продажа и запасные сделки розыгрыши не расходуют, поэтому их результат
     * определяется только снимком и интентом
     * (`openspec/changes/add-estate-market/specs/game/estate-trade/spec.md`,
     * «Единый источник случайности и детерминизм»).
     *
     * Покупка уровневого актива ([EstateTradeIntent.BuyLevelAsset]):
     * - проверки идут в порядке доступность → сломанная модель авто → средства;
     * - доступность: `targetLevel in 1..11` и цена уровня в [AssetPrices] больше нуля,
     *   иначе отказ [EstateTradeRejectionReason.LEVEL_UNAVAILABLE]; обращение к таблице
     *   цен вне `1..11` не выполняется;
     * - для [LevelAsset.CAR] проверяется `world.brokenCarModels[targetLevel]` (индекс
     *   равен уровню; `0` моделями не используется), отказ
     *   [EstateTradeRejectionReason.BROKEN_CAR_MODEL]; для [LevelAsset.HOUSE] проверка
     *   не применяется;
     * - достаточность строгая: `balance + текущая стоимость > цена целевого уровня`,
     *   иначе отказ [EstateTradeRejectionReason.INSUFFICIENT_FUNDS];
     * - при успехе: `balance := normalize(balance + текущая стоимость − цена)`, уровень
     *   и стоимость становятся целевыми; затем расходуется один `RandomReal` `R` и
     *   рассчитывается страховка;
     * - точная премия без промежуточного округления:
     *   `exactPremium := стоимость / 4 × R + стоимость / 10`; списываемая премия —
     *   `normalize(exactPremium)` (scale 2, HALF_UP);
     * - процент покрытия —
     *   `trunc(70 + 100 × exactPremium / стоимость)` в `[80..104]`; рассчитывается из
     *   неокруглённой премии и записывается в [AssetInsurance.coveragePercent] всегда,
     *   независимо от [EstateTradeIntent.BuyLevelAsset.insurance];
     * - при согласии на страховку флаг становится `true`, премия списывается без
     *   проверки достатка (отрицательный баланс допускается); при отказе флаг равен
     *   `false`, баланс не меняется.
     *
     * Продажа уровневого актива ([EstateTradeIntent.SellLevelAsset]):
     * - актив продаётся целиком: при уровне 0 (актива нет) отказ
     *   [EstateTradeRejectionReason.ASSET_ABSENT] без изменения снимка;
     * - зачисление равно текущей стоимости актива входного снимка
     *   ([Estate.carValue] / [Estate.houseValue]);
     * - при успехе: `balance := normalize(balance + зачисление)`, уровень и стоимость
     *   становятся 0, страховочные поля не меняются, розыгрыш не расходуется.
     *
     * Покупка запасного актива ([EstateTradeIntent.BuyStockAsset]):
     * - `amount` нулевая, отрицательная или `NaN` → отказ
     *   [EstateTradeRejectionReason.NON_POSITIVE_AMOUNT];
     * - цена — `MoneyMath.multiplyBy(world.landPrice | world.globalOilPrice,
     *   BigDecimal.valueOf(amount))` (HALF_UP, scale 2);
     * - `balance < price` → отказ [EstateTradeRejectionReason.INSUFFICIENT_FUNDS];
     * - при успехе: запас + `amount`, `balance := normalize(balance − цена)`.
     *
     * Продажа запасного актива ([EstateTradeIntent.SellStockAsset]):
     * - `amount <= 0` (или `NaN`) → отказ
     *   [EstateTradeRejectionReason.NON_POSITIVE_AMOUNT];
     * - `amount > stock` → отказ [EstateTradeRejectionReason.STOCK_BOUNDS];
     *   граница включительная — продажа всего запаса применяется и оставляет `0.0`;
     * - при успехе: запас − `amount`, `balance := normalize(balance + цена сделки)`.
     *
     * @param intent торговый интент
     * @param session снимок партии до применения
     * @param random единый источник случайности партии; расходуется только успешной
     *   покупкой уровневого актива
     * @return снимок после применения и явный результат; при отказе — входной снимок
     */
    fun apply(
        intent: EstateTradeIntent,
        session: GameSession,
        random: RandomSource,
    ): EstateTradeOutcome =
        when (intent) {
            is EstateTradeIntent.BuyLevelAsset -> buyLevelAsset(
                asset = intent.asset,
                targetLevel = intent.targetLevel,
                insurance = intent.insurance,
                session = session,
                random = random,
            )

            is EstateTradeIntent.SellLevelAsset -> sellLevelAsset(intent.asset, session)
            is EstateTradeIntent.BuyStockAsset -> buyStockAsset(intent.asset, intent.amount, session)
            is EstateTradeIntent.SellStockAsset -> sellStockAsset(intent.asset, intent.amount, session)
        }

    private fun buyLevelAsset(
        asset: LevelAsset,
        targetLevel: Int,
        insurance: Boolean,
        session: GameSession,
        random: RandomSource,
    ): EstateTradeOutcome {
        if (targetLevel !in MIN_LEVEL..MAX_LEVEL) {
            return rejected(session, EstateTradeRejectionReason.LEVEL_UNAVAILABLE)
        }
        val targetPrice = session.prices.levelValue(asset, targetLevel)
        if (targetPrice.compareTo(BigDecimal.ZERO) <= 0) {
            return rejected(session, EstateTradeRejectionReason.LEVEL_UNAVAILABLE)
        }
        if (asset == LevelAsset.CAR && session.world.brokenCarModels[targetLevel]) {
            return rejected(session, EstateTradeRejectionReason.BROKEN_CAR_MODEL)
        }
        val estate = session.estate
        val currentValue = estate.value(asset)
        if (session.player.balance.add(currentValue).compareTo(targetPrice) <= 0) {
            return rejected(session, EstateTradeRejectionReason.INSUFFICIENT_FUNDS)
        }

        val balanceAfterPurchase = MoneyMath.normalize(
            session.player.balance.add(currentValue).subtract(targetPrice),
        )
        val exactPremium = exactInsurancePremium(value = targetPrice, roll = random.nextDouble())
        val premium = MoneyMath.normalize(exactPremium)
        val coveragePercent = coveragePercent(value = targetPrice, exactPremium = exactPremium)
        val nextInsurance = AssetInsurance(insured = insurance, coveragePercent = coveragePercent)
        val balance = if (insurance) {
            MoneyMath.normalize(balanceAfterPurchase.subtract(premium))
        } else {
            balanceAfterPurchase
        }

        return accepted(
            session.copy(
                player = session.player.copy(balance = balance),
                estate = estate.withLevelAndInsurance(
                    asset = asset,
                    level = targetLevel,
                    value = targetPrice,
                    insurance = nextInsurance,
                ),
            ),
        )
    }

    /**
     * Точное выражение премии `стоимость / 4 × R + стоимость / 10` без промежуточного
     * округления; деление на 4 и 10 завершается точно, `R` переводится из `Double`
     * десятичным представлением значения.
     */
    private fun exactInsurancePremium(value: BigDecimal, roll: Double): BigDecimal {
        val quarterValue = value.divide(PREMIUM_QUARTER_DIVISOR)
        val tenthValue = value.divide(PREMIUM_TENTH_DIVISOR)
        return quarterValue.multiply(BigDecimal.valueOf(roll)).add(tenthValue)
    }

    /**
     * Процент покрытия `trunc(70 + 100 × exactPremium / value)`. База `70` целая,
     * поэтому усечение произведения выполняется до сложения с базой; результат лежит
     * в `[80..104]` для `R in [0, 1)` и не искажается округлением премии.
     */
    private fun coveragePercent(value: BigDecimal, exactPremium: BigDecimal): Int {
        val percentAboveBase = exactPremium
            .multiply(PERCENT_MULTIPLIER)
            .divide(value, 0, RoundingMode.DOWN)
            .toInt()
        return PERCENT_BASE.toInt() + percentAboveBase
    }

    private fun sellLevelAsset(asset: LevelAsset, session: GameSession): EstateTradeOutcome {
        val estate = session.estate
        if (estate.level(asset) == ABSENT_LEVEL) {
            return rejected(session, EstateTradeRejectionReason.ASSET_ABSENT)
        }
        val credit = estate.value(asset)
        return accepted(
            session.copy(
                player = session.player.copy(
                    balance = MoneyMath.normalize(session.player.balance + credit),
                ),
                estate = estate.withLevel(asset, ABSENT_LEVEL, ABSENT_VALUE),
            ),
        )
    }

    private fun buyStockAsset(
        asset: StockAsset,
        amount: Double,
        session: GameSession,
    ): EstateTradeOutcome {
        if (!isPositive(amount)) {
            return rejected(session, EstateTradeRejectionReason.NON_POSITIVE_AMOUNT)
        }
        val price = stockPrice(asset, amount, session)
        if (!hasFunds(session, price)) {
            return rejected(session, EstateTradeRejectionReason.INSUFFICIENT_FUNDS)
        }
        val estate = session.estate
        return accepted(
            session.copy(
                player = session.player.copy(
                    balance = MoneyMath.normalize(session.player.balance - price),
                ),
                estate = estate.withStock(asset, estate.stock(asset) + amount),
            ),
        )
    }

    private fun sellStockAsset(
        asset: StockAsset,
        amount: Double,
        session: GameSession,
    ): EstateTradeOutcome {
        if (!isPositive(amount)) {
            return rejected(session, EstateTradeRejectionReason.NON_POSITIVE_AMOUNT)
        }
        val estate = session.estate
        val stock = estate.stock(asset)
        if (amount > stock) {
            return rejected(session, EstateTradeRejectionReason.STOCK_BOUNDS)
        }
        val credit = stockPrice(asset, amount, session)
        return accepted(
            session.copy(
                player = session.player.copy(
                    balance = MoneyMath.normalize(session.player.balance + credit),
                ),
                estate = estate.withStock(asset, stock - amount),
            ),
        )
    }

    /**
     * Цена запасной сделки — произведение текущей цены мира снимка на величину
     * сделки; округление HALF_UP до scale 2 выполняет [MoneyMath.multiplyBy].
     */
    private fun stockPrice(
        asset: StockAsset,
        amount: Double,
        session: GameSession,
    ): BigDecimal {
        val price = when (asset) {
            StockAsset.OIL -> session.world.globalOilPrice
            StockAsset.LAND -> session.world.landPrice
        }
        return MoneyMath.multiplyBy(price, BigDecimal.valueOf(amount))
    }

    /** Положительная величина сделки; `NaN` положительной не является. */
    private fun isPositive(amount: Double): Boolean = amount > 0.0

    private fun hasFunds(session: GameSession, price: BigDecimal): Boolean =
        session.player.balance.compareTo(price) >= 0

    private fun Estate.level(asset: LevelAsset): Int =
        when (asset) {
            LevelAsset.CAR -> carLevel
            LevelAsset.HOUSE -> houseLevel
        }

    private fun Estate.value(asset: LevelAsset): BigDecimal =
        when (asset) {
            LevelAsset.CAR -> carValue
            LevelAsset.HOUSE -> houseValue
        }

    private fun Estate.withLevel(asset: LevelAsset, level: Int, value: BigDecimal): Estate =
        when (asset) {
            LevelAsset.CAR -> copy(carLevel = level, carValue = value)
            LevelAsset.HOUSE -> copy(houseLevel = level, houseValue = value)
        }

    private fun Estate.withLevelAndInsurance(
        asset: LevelAsset,
        level: Int,
        value: BigDecimal,
        insurance: AssetInsurance,
    ): Estate =
        when (asset) {
            LevelAsset.CAR -> copy(
                carLevel = level,
                carValue = value,
                carInsurance = insurance,
            )

            LevelAsset.HOUSE -> copy(
                houseLevel = level,
                houseValue = value,
                houseInsurance = insurance,
            )
        }

    private fun Estate.stock(asset: StockAsset): Double =
        when (asset) {
            StockAsset.OIL -> oil
            StockAsset.LAND -> land
        }

    private fun Estate.withStock(asset: StockAsset, stock: Double): Estate =
        when (asset) {
            StockAsset.OIL -> copy(oil = stock)
            StockAsset.LAND -> copy(land = stock)
        }

    private fun AssetPrices.levelValue(asset: LevelAsset, level: Int): BigDecimal =
        when (asset) {
            LevelAsset.CAR -> carValue(level)
            LevelAsset.HOUSE -> houseValue(level)
        }

    private fun accepted(session: GameSession): EstateTradeOutcome =
        EstateTradeOutcome(session = session, result = EstateTradeResult.Accepted)

    private fun rejected(
        session: GameSession,
        reason: EstateTradeRejectionReason,
    ): EstateTradeOutcome =
        EstateTradeOutcome(session = session, result = EstateTradeResult.Rejected(reason))
}
