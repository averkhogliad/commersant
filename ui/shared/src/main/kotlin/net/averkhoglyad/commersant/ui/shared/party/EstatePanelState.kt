package net.averkhoglyad.commersant.ui.shared.party

import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.StockAsset

/**
 * Актив панели имущества: уровневый ([CAR], [HOUSE]) или запасной ([OIL], [LAND]).
 *
 * Непустой актив в [EstatePanelState.asset] означает открытый шаг продажи этого актива;
 * `when` по этому перечислению в [EstatePanelState.toIntent] исчерпывающий: новый актив
 * ломает компиляцию, а не остаётся без интента (design `add-estate-trade-ui` §2,
 * `polish-estate-bank-panels` §1).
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
 * Состояние панели имущества партии: открытый шаг продажи и текст количества.
 *
 * [asset] — единственное кодирование шага: `null` — шаг продажи не открыт, значение —
 * открытый шаг продажи выбранного актива. Направления сделки нет: GUI предлагает только
 * продажу, покупка остаётся контрактом движка и из состояния недоступна
 * (design `polish-estate-bank-panels` §1). Значения имущества, баланса и цен — не копия,
 * а снапшот `PartyComponent.state`: панель читает их из снапшота, источник истины один.
 * Бизнес-правила (баланс, наличие и доступность уровней, стоимости и достаточность запаса)
 * остаются у движка.
 *
 * Поле [amount] — текст поля количества, а не величина: промежуточные состояния
 * («пусто», «abc», «1.5») обязаны быть представимы, разбор выполняется свойством
 * [parsedQuantity] без `NumberFormat`/`Locale`: `trim()`, только десятичные цифры,
 * `toLongOrNull()`, положительность. `-5`, `+5`, `1.5`, `1,5` и переполнение не
 * разбираются; `0` положительным не является (design `add-estate-trade-ui` §3).
 *
 * Подтверждение [canConfirm] доступно для авто и дома без количества; для запасных
 * активов ещё и при разобранном положительном количестве. Уровневая продажа передаёт
 * продажу актива целиком (`SellLevelAsset`), количества не несёт; уровень 0 и стоимость 0
 * приходят из снапшота после сделки и панелью не вычисляются. [toIntent] строит только
 * `SellLevelAsset` или `SellStockAsset` и возвращает `null` при недоступном
 * подтверждении: UI не проверяет наличие актива, баланс, уровень, стоимость и
 * достаточность запаса — эти правила остаются движку (design §3; delta
 * `game/estate-trade-ui` «Шаг продажи уровневого актива целиком», «Действия продажи в
 * списке имущества»).
 *
 * @property asset выбранный актив; `null` — шаг продажи не открыт (по умолчанию)
 * @property amount текст поля количества как его ввёл игрок
 */
data class EstatePanelState(
    val asset: EstateAsset? = null,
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

    /** Подтверждение доступно при построенном интенте продажи. */
    val canConfirm: Boolean
        get() = toIntent() != null

    /**
     * Интент продажи по текущему состоянию; `null` — шаг не открыт или для запасного
     * актива количество не разобрано. Разобранное количество передаётся движку как
     * не-денежная величина `Double`; бизнес-арифметика остаётся в движке.
     */
    fun toIntent(): EstateTradeIntent? =
        when (asset) {
            null -> null
            EstateAsset.CAR -> EstateTradeIntent.SellLevelAsset(LevelAsset.CAR)
            EstateAsset.HOUSE -> EstateTradeIntent.SellLevelAsset(LevelAsset.HOUSE)
            EstateAsset.OIL -> stockIntent(StockAsset.OIL)
            EstateAsset.LAND -> stockIntent(StockAsset.LAND)
        }

    private fun stockIntent(asset: StockAsset): EstateTradeIntent? {
        val quantity = parsedQuantity ?: return null
        return EstateTradeIntent.SellStockAsset(asset, quantity.toDouble())
    }
}
