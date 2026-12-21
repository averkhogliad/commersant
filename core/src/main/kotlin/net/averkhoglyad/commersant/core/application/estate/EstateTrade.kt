package net.averkhoglyad.commersant.core.application.estate

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.AssetInsurance
import net.averkhoglyad.commersant.core.domain.session.AssetOffer
import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.EstateTradeRejectionReason
import net.averkhoglyad.commersant.core.domain.session.EstateTradeResult
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.OwnedAsset
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import net.averkhoglyad.commersant.core.ports.random.RandomSource
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Результат применения торгового интента: снимок после применения и явный результат.
 *
 * Паттерн `BankOperationOutcome` / `MonthCloseResult`: [session] — источник истины,
 * [result] лишь описывает переход. При отказе [session] тождественно равен входному
 * снимку (баланс, ключи, стоимости, страховочные поля и запасы не тронуты).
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

    /** Денежный ноль scale 2 для стоимости отсутствующего актива. */
    private val ABSENT_VALUE: BigDecimal = MoneyMath.of(0)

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
     * (`openspec/changes/refactor-level-asset-vo/specs/game/estate-trade/spec.md`,
     * «Единый источник случайности и детерминизм»).
     *
     * Покупка уровневого актива по ключу ([EstateTradeIntent.BuyLevelAsset]):
     * - проверки идут в порядке доступность предложения → сломанная модель авто →
     *   средства;
     * - доступность: ключ разрешается в предложение [GameSession.assetOffers] (авто
     *   или дом); неизвестный ключ или отсутствующее предложение → отказ
     *   [EstateTradeRejectionReason.LEVEL_UNAVAILABLE]; цены предложений всегда
     *   положительны, ветки нулевой цены нет;
     * - сломанная модель: для автомобильного предложения проверяется признак
     *   [AssetOffer.brokenModel], отказ [EstateTradeRejectionReason.BROKEN_CAR_MODEL];
     *   для дома проверка не применяется;
     * - достаточность строгая: `balance + текущая стоимость > цена предложения`,
     *   иначе отказ [EstateTradeRejectionReason.INSUFFICIENT_FUNDS]; текущая стоимость —
     *   [OwnedAsset.value] актива (0 при отсутствии);
     * - при успехе: `balance := normalize(balance + текущая стоимость − цена
     *   предложения)`, ключ и стоимость актива становятся ключом и ценой предложения;
     *   затем расходуется один `RandomReal` `R` и рассчитывается страховка;
     * - точная премия без промежуточного округления:
     *   `exactPremium := цена предложения / 4 × R + цена предложения / 10`;
     *   списываемая премия — `normalize(exactPremium)` (scale 2, HALF_UP);
     * - процент покрытия —
     *   `trunc(70 + 100 × exactPremium / цена предложения)` в `[80..104]`;
     *   рассчитывается из неокруглённой премии и записывается в
     *   [AssetInsurance.coveragePercent] всегда, независимо от
     *   [EstateTradeIntent.BuyLevelAsset.insurance];
     * - при согласии на страховку флаг становится `true`, премия списывается без
     *   проверки достатка (отрицательный баланс допускается); при отказе флаг равен
     *   `false`, баланс не меняется.
     *
     * Продажа уровневого актива ([EstateTradeIntent.SellLevelAsset]):
     * - актив продаётся целиком: при отсутствующем ключе (актива нет) отказ
     *   [EstateTradeRejectionReason.ASSET_ABSENT] без изменения снимка;
     * - зачисление равно текущей стоимости актива входного снимка
     *   ([OwnedAsset.value] авто или дома);
     * - при успехе: `balance := normalize(balance + зачисление)`, ключ `null` и
     *   стоимость `0.00`, страховочные поля не меняются, розыгрыш не расходуется.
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
                key = intent.key,
                insurance = intent.insurance,
                session = session,
                random = random,
            )

            is EstateTradeIntent.SellLevelAsset -> sellLevelAsset(intent.asset, session)
            is EstateTradeIntent.BuyStockAsset -> buyStockAsset(intent.asset, intent.amount, session)
            is EstateTradeIntent.SellStockAsset -> sellStockAsset(intent.asset, intent.amount, session)
        }

    private fun buyLevelAsset(
        key: String,
        insurance: Boolean,
        session: GameSession,
        random: RandomSource,
    ): EstateTradeOutcome {
        val resolved = session.resolveOffer(key)
            ?: return rejected(session, EstateTradeRejectionReason.LEVEL_UNAVAILABLE)
        val asset = resolved.asset
        val offer = resolved.offer
        if (asset == LevelAsset.CAR && offer.brokenModel) {
            return rejected(session, EstateTradeRejectionReason.BROKEN_CAR_MODEL)
        }
        val estate = session.estate
        val currentValue = estate.value(asset)
        if (session.player.balance.add(currentValue).compareTo(offer.price) <= 0) {
            return rejected(session, EstateTradeRejectionReason.INSUFFICIENT_FUNDS)
        }

        val balanceAfterPurchase = MoneyMath.normalize(
            session.player.balance.add(currentValue).subtract(offer.price),
        )
        val exactPremium = exactInsurancePremium(value = offer.price, roll = random.nextDouble())
        val premium = MoneyMath.normalize(exactPremium)
        val coveragePercent = coveragePercent(value = offer.price, exactPremium = exactPremium)
        val nextInsurance = AssetInsurance(insured = insurance, coveragePercent = coveragePercent)
        val balance = if (insurance) {
            MoneyMath.normalize(balanceAfterPurchase.subtract(premium))
        } else {
            balanceAfterPurchase
        }
        val owned = OwnedAsset(
            key = offer.key,
            value = offer.price,
            insurance = nextInsurance,
        )

        return accepted(
            session.copy(
                player = session.player.copy(balance = balance),
                estate = estate.withAsset(asset = asset, owned = owned),
            ),
        )
    }

    /** Предложение снимка вместе с категорией актива, определённой списком предложений. */
    private data class ResolvedOffer(
        val asset: LevelAsset,
        val offer: AssetOffer,
    )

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
        val owned = estate.owned(asset)
        if (owned.key == null) {
            return rejected(session, EstateTradeRejectionReason.ASSET_ABSENT)
        }
        val credit = owned.value
        return accepted(
            session.copy(
                player = session.player.copy(
                    balance = MoneyMath.normalize(session.player.balance + credit),
                ),
                estate = estate.clearAsset(asset),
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

    private fun Estate.owned(asset: LevelAsset): OwnedAsset =
        when (asset) {
            LevelAsset.CAR -> car
            LevelAsset.HOUSE -> house
        }

    private fun Estate.value(asset: LevelAsset): BigDecimal = owned(asset).value

    private fun Estate.clearAsset(asset: LevelAsset): Estate =
        when (asset) {
            LevelAsset.CAR -> copy(car = car.copy(key = null, value = ABSENT_VALUE))
            LevelAsset.HOUSE -> copy(house = house.copy(key = null, value = ABSENT_VALUE))
        }

    private fun Estate.withAsset(asset: LevelAsset, owned: OwnedAsset): Estate =
        when (asset) {
            LevelAsset.CAR -> copy(car = owned)
            LevelAsset.HOUSE -> copy(house = owned)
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

    private fun GameSession.resolveOffer(key: String): ResolvedOffer? {
        assetOffers.cars.firstOrNull { offer -> offer.key == key }?.let { offer ->
            return ResolvedOffer(asset = LevelAsset.CAR, offer = offer)
        }
        assetOffers.houses.firstOrNull { offer -> offer.key == key }?.let { offer ->
            return ResolvedOffer(asset = LevelAsset.HOUSE, offer = offer)
        }
        return null
    }

    private fun accepted(session: GameSession): EstateTradeOutcome =
        EstateTradeOutcome(session = session, result = EstateTradeResult.Accepted)

    private fun rejected(
        session: GameSession,
        reason: EstateTradeRejectionReason,
    ): EstateTradeOutcome =
        EstateTradeOutcome(session = session, result = EstateTradeResult.Rejected(reason))
}
