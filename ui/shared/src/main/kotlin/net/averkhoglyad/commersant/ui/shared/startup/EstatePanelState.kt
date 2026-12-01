package net.averkhoglyad.commersant.ui.shared.startup

import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.StockAsset

/**
 * Актив панели имущества: уровневый ([CAR], [HOUSE]) или запасной ([OIL], [LAND]).
 *
 * Матрица «актив × направление» даёт все четыре операции движка без дублирования правил
 * (design `add-estate-trade-ui` §2). `when` по этому перечислению в [EstatePanelState]
 * исчерпывающий: новый актив ломает компиляцию, а не остаётся без интента.
 */
enum class EstateAsset {

    /** Авто: уровневый актив [LevelAsset.CAR]. */
    CAR,

    /** Дом: уровневый актив [LevelAsset.HOUSE]. */
    HOUSE,

    /** Нефть: запасной актив [StockAsset.OIL]. */
    OIL,

    /** Земля: запасной актив [StockAsset.LAND]. */
    LAND,
}

/**
 * Направление сделки панели имущества: покупка или продажа.
 *
 * `when` по этому перечислению в [EstatePanelState.toIntent] исчерпывающий: новое
 * направление ломает компиляцию.
 */
enum class EstateTradeDirection {

    /** Покупка актива. */
    BUY,

    /** Продажа актива. */
    SELL,
}

/**
 * Состояние панели имущества партии.
 *
 * Хранит только выбор актива, направление сделки и текст количества. Значения
 * имущества, баланса и цен — не копия, а снапшот `PartyComponent.state`: панель читает
 * их из снапшота, источник истины один. Бизнес-правила (баланс, границы уровней и
 * достаточность запаса) остаются у движка.
 *
 * Поле [amount] — текст поля количества, а не величина: промежуточные состояния
 * («пусто», «abc», «1.5») обязаны быть представимы, разбор выполняется свойством
 * [parsedQuantity] без `NumberFormat`/`Locale`: `trim()`, только десятичные цифры,
 * `toLongOrNull()`, положительность. `-5`, `+5`, `1.5`, `1,5` и переполнение не
 * разбираются; `0` положительным не является (design `add-estate-trade-ui` §3).
 *
 * Подтверждение [canConfirm] доступно только при выбранном активе; для запасных
 * операций ещё и при разобранном положительном количестве. Уровневая операция меняет
 * уровень на ±1, количества не несёт. [toIntent] возвращает `null` при недоступном
 * подтверждении: UI не проверяет баланс, границы уровней и достаточность запаса — эти
 * правила остаются движку (design §3; delta `game/estate-trade-ui` «Ввод количества
 * запасов»).
 *
 * @property asset выбранный актив; `null` — актив не выбран (по умолчанию)
 * @property direction выбранное направление; по умолчанию покупка
 * @property amount текст поля количества как его ввёл игрок
 */
data class EstatePanelState(
    val asset: EstateAsset? = null,
    val direction: EstateTradeDirection = EstateTradeDirection.BUY,
    val amount: String = "",
) {

    /** Запасной ли выбранный актив: количество имеет смысл только для нефти и земли. */
    val isStock: Boolean
        get() = asset == EstateAsset.OIL || asset == EstateAsset.LAND

    /**
     * Разобранное положительное целое количество; `null` — текст не является
     * положительным целым: пусто, нецифровой текст, знак, дробная часть или переполнение.
     */
    val parsedQuantity: Long?
        get() {
            val text = amount.trim()
            if (text.isEmpty() || !text.all { it.isDigit() }) {
                return null
            }
            return text.toLongOrNull()?.takeIf { it > 0 }
        }

    /** Подтверждение доступно при выбранном активе; для запасных — ещё и с количеством. */
    val canConfirm: Boolean
        get() = when (asset) {
            null -> false
            EstateAsset.CAR, EstateAsset.HOUSE -> true
            EstateAsset.OIL, EstateAsset.LAND -> parsedQuantity != null
        }

    /**
     * Интент движка по текущему состоянию; `null` — подтверждение недоступно
     * ([canConfirm] равен `false`). Разобранное количество передаётся движку как
     * не-денежная величина `Double`; бизнес-арифметика остаётся в движке.
     */
    fun toIntent(): EstateTradeIntent? {
        if (!canConfirm) {
            return null
        }
        val asset = asset ?: return null
        return when (asset) {
            EstateAsset.CAR -> levelIntent(LevelAsset.CAR)
            EstateAsset.HOUSE -> levelIntent(LevelAsset.HOUSE)
            EstateAsset.OIL -> stockIntent(StockAsset.OIL)
            EstateAsset.LAND -> stockIntent(StockAsset.LAND)
        }
    }

    private fun levelIntent(asset: LevelAsset): EstateTradeIntent =
        when (direction) {
            EstateTradeDirection.BUY -> EstateTradeIntent.BuyLevelAsset(asset)
            EstateTradeDirection.SELL -> EstateTradeIntent.SellLevelAsset(asset)
        }

    private fun stockIntent(asset: StockAsset): EstateTradeIntent {
        val quantity = checkNotNull(parsedQuantity) {
            "stock intent requires a parsed positive quantity"
        }.toDouble()
        return when (direction) {
            EstateTradeDirection.BUY -> EstateTradeIntent.BuyStockAsset(asset, quantity)
            EstateTradeDirection.SELL -> EstateTradeIntent.SellStockAsset(asset, quantity)
        }
    }
}
