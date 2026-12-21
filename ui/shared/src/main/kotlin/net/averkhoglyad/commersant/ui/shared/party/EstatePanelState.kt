package net.averkhoglyad.commersant.ui.shared.party

import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.OwnedAsset
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import net.averkhoglyad.commersant.ui.shared.content.AssetNames

/**
 * Актив панели имущества: авто/дом ([CAR], [HOUSE]) или запасной ([OIL], [LAND]).
 *
 * Непустой актив в [EstatePanelState.asset] означает открытый шаг продажи этого актива;
 * `when` по этому перечислению в [EstatePanelState.toIntent] исчерпывающий: новый актив
 * ломает компиляцию, а не остаётся без интента (design `add-estate-trade-ui` §2,
 * `polish-estate-bank-panels` §1).
 */
enum class EstateAsset {

    /** Авто: актив [LevelAsset.CAR]. */
    CAR,

    /** Дом: актив [LevelAsset.HOUSE]. */
    HOUSE,

    /** Нефть: запасной актив [StockAsset.OIL]. */
    OIL,

    /** Земля: запасной актив [StockAsset.LAND]. */
    LAND,
}

/**
 * Готовая строка авто или дома для панели имущества (`game/estate-trade-ui`,
 * требование «Действия продажи в списке имущества по ключу»): строковый ключ, наименование
 * из контент-слоя и стоимость целыми гроблями.
 *
 * @property key строковый ключ актива из снимка; `null` — актива нет
 * @property name каноническое наименование из контент-слоя; `null` — актива нет
 * @property value стоимость целыми гроблями; `0` при отсутствии актива
 */
data class EstateAssetRowState(
    val key: String?,
    val name: String?,
    val value: String,
)

/**
 * Проекция строки авто или дома панели имущества из актива снимка ([OwnedAsset]).
 *
 * При наличии ключа наименование берётся из контент-слоя ([AssetNames.displayName]), при
 * отсутствии ключа имени нет; стоимость форматируется общим форматтером UI-слоя
 * ([PartyMoneyFormat]) и равна `0` при отсутствии актива. Бизнес-правила и вычисления
 * остаются у движка.
 */
fun estateAssetRow(owned: OwnedAsset): EstateAssetRowState =
    EstateAssetRowState(
        key = owned.key,
        name = owned.key?.let { key -> AssetNames.displayName(key) },
        value = PartyMoneyFormat.formatGrobels(owned.value),
    )

/**
 * Состояние панели имущества партии: открытый шаг продажи и текст количества.
 *
 * [asset] — единственное кодирование шага: `null` — шаг продажи не открыт, значение —
 * открытый шаг продажи выбранного актива. Направления сделки нет: GUI предлагает только
 * продажу, покупка остаётся контрактом движка и из состояния недоступна
 * (design `polish-estate-bank-panels` §1). Значения имущества, баланса и цен — не копия,
 * а снапшот `PartyComponent.state`: панель читает их из снапшота, источник истины один.
 * Бизнес-правила (баланс, наличие и стоимость активов, достаточность запаса) остаются у
 * движка.
 *
 * Поле [amount] — текст поля количества, а не величина: промежуточные состояния
 * («пусто», «abc», «1.5») обязаны быть представимы, разбор выполняется свойством
 * [parsedQuantity] без `NumberFormat`/`Locale`: `trim()`, только десятичные цифры,
 * `toLongOrNull()`, положительность. `-5`, `+5`, `1.5`, `1,5` и переполнение не
 * разбираются; `0` положительным не является (design `add-estate-trade-ui` §3).
 *
 * Подтверждение [canConfirm] доступно для авто и дома без количества; для запасных
 * активов ещё и при разобранном положительном количестве. Продажа авто или дома передаёт
 * актив целиком (`SellLevelAsset`), количества не несёт; ключ и стоимость из снимка после
 * сделки панелью не вычисляются. [toIntent] строит только `SellLevelAsset` или
 * `SellStockAsset` и возвращает `null` при недоступном подтверждении: UI не проверяет
 * наличие актива, баланс, стоимость и достаточность запаса — эти правила остаются движку
 * (design §3; delta `game/estate-trade-ui` «Действия продажи в списке имущества по
 * ключу», «Шаг продажи актива по ключу целиком»).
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
