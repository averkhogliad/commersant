package net.averkhoglyad.commersant.core.application.estate

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.AssetPrices
import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.EstateTradeRejectionReason
import net.averkhoglyad.commersant.core.domain.session.EstateTradeResult
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import java.math.BigDecimal

/**
 * Результат применения торгового интента: снимок после применения и явный результат.
 *
 * Паттерн `BankOperationOutcome` / `MonthCloseResult`: [session] — источник истины,
 * [result] лишь описывает переход. При отказе [session] тождественно равен входному
 * снимку (баланс, уровни, стоимости и запасы не тронуты).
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
 * Правила цен, границ и отказов — в KDoc [apply].
 */
object EstateTrade {

    /** Нижняя граница уровней авто и дома (дельта `game/estate`). */
    private const val MIN_LEVEL: Int = 1

    /** Верхняя граница уровней авто и дома (дельта `game/estate`). */
    private const val MAX_LEVEL: Int = 7

    /**
     * Применяет интент [intent] к снимку [session] и сообщает явный результат.
     *
     * Функция не мутирует входной снимок, не создаёт источник случайности и не
     * расходует розыгрыши партии: результат определяется только снимком и интентом
     * (`openspec/changes/add-estate-trade/specs/game/estate-trade/spec.md`,
     * «Детерминированные цены без источника случайности»).
     *
     * Порядок проверок фиксирован: тип актива → величина (для запасных) → границы →
     * средства. Цена целевого уровня вычисляется только после проверки границы, поэтому
     * обращений к таблице [AssetPrices] за пределы `[MIN_LEVEL..MAX_LEVEL]` нет.
     *
     * Покупка уровневого актива ([EstateTradeIntent.BuyLevelAsset]):
     * - уровень [MAX_LEVEL] → отказ [EstateTradeRejectionReason.LEVEL_BOUNDS];
     * - цена — `prices.carValue(level + 1)` / `houseValue(level + 1)` из таблицы;
     * - `balance < price` → отказ [EstateTradeRejectionReason.INSUFFICIENT_FUNDS];
     *   граница включительная — покупка ровно на весь баланс применяется;
     * - при успехе: уровень +1, стоимость актива равна цене целевого уровня,
     *   `balance := normalize(balance − price)`.
     *
     * Продажа уровневого актива ([EstateTradeIntent.SellLevelAsset]):
     * - уровень [MIN_LEVEL] → отказ [EstateTradeRejectionReason.LEVEL_BOUNDS];
     * - зачисление равно стоимости текущего уровня входного снимка
     *   ([Estate.carValue] / [Estate.houseValue]);
     * - при успехе: уровень −1, стоимость актива равна цене нижележащего уровня из
     *   таблицы, `balance := normalize(balance + зачисление)`.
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
     * @return снимок после применения и явный результат; при отказе — входной снимок
     */
    fun apply(intent: EstateTradeIntent, session: GameSession): EstateTradeOutcome =
        when (intent) {
            is EstateTradeIntent.BuyLevelAsset -> buyLevelAsset(intent.asset, session)
            is EstateTradeIntent.SellLevelAsset -> sellLevelAsset(intent.asset, session)
            is EstateTradeIntent.BuyStockAsset -> buyStockAsset(intent.asset, intent.amount, session)
            is EstateTradeIntent.SellStockAsset -> sellStockAsset(intent.asset, intent.amount, session)
        }

    private fun buyLevelAsset(asset: LevelAsset, session: GameSession): EstateTradeOutcome {
        val level = session.estate.level(asset)
        if (level >= MAX_LEVEL) {
            return rejected(session, EstateTradeRejectionReason.LEVEL_BOUNDS)
        }
        val price = session.prices.levelValue(asset, level + 1)
        if (!hasFunds(session, price)) {
            return rejected(session, EstateTradeRejectionReason.INSUFFICIENT_FUNDS)
        }
        return accepted(
            session.copy(
                player = session.player.copy(
                    balance = MoneyMath.normalize(session.player.balance - price),
                ),
                estate = session.estate.withLevel(asset, level + 1, price),
            ),
        )
    }

    private fun sellLevelAsset(asset: LevelAsset, session: GameSession): EstateTradeOutcome {
        val estate = session.estate
        val level = estate.level(asset)
        if (level <= MIN_LEVEL) {
            return rejected(session, EstateTradeRejectionReason.LEVEL_BOUNDS)
        }
        val credit = estate.value(asset)
        val nextValue = session.prices.levelValue(asset, level - 1)
        return accepted(
            session.copy(
                player = session.player.copy(
                    balance = MoneyMath.normalize(session.player.balance + credit),
                ),
                estate = estate.withLevel(asset, level - 1, nextValue),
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
