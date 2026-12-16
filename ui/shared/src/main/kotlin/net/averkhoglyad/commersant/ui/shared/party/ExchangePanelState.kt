package net.averkhoglyad.commersant.ui.shared.party

import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import net.averkhoglyad.commersant.ui.shared.content.ExchangeMessages

/**
 * Готовая запись среза истории цен окна биржи (`game/exchange-ui`, требования
 * «Срез истории по месяцам» и «Проекция таблицы из снимка»).
 *
 * [month] — подпись месяца из контент-слоя ([net.averkhoglyad.commersant.ui.shared.content.ExchangeMessages.monthLabel])
 * по индексу записи в срезе (1..k, k ≤ 12): календарные месяцы и даты UI не вычисляет.
 * [price] — цена записи полного ряда истории снимка целыми гроблями общим форматтером
 * UI-слоя ([PartyMoneyFormat]); значения не пересчитываются и не додумываются.
 */
data class ExchangeHistoryRecordState(
    val month: String,
    val price: String,
)

/**
 * Готовый ряд таблицы истории по активу (`game/exchange-ui`, требование «Срез истории
 * по месяцам»): подпись ряда из контент-слоя и записи среза «последние до 12» полной
 * истории снимка. Короткая история показывает имеющиеся записи — синтетических строк
 * за пределами снимка нет.
 */
data class ExchangeHistoryRowState(
    val label: String,
    val records: List<ExchangeHistoryRecordState>,
)

/**
 * Информационная строка текущих цен окна биржи (отдельно от таблицы; `game/exchange-ui`,
 * требование «Информационная строка текущей цены»).
 *
 * Значения — текущие цены снимка `World.globalOilPrice` / `World.landPrice` целыми
 * гроблями общим форматтером UI-слоя ([PartyMoneyFormat]); по инварианту снимка они
 * равны последним записям среза истории.
 */
data class ExchangeCurrentPriceState(
    val oil: String,
    val land: String,
)

/**
 * Состояние открытого окна биржи партии (F3) — модальной сцены экрана партии
 * (`game/exchange-ui`, design `add-exchange-ui` §«Компонент окна» и §«Отображение
 * истории (срез)»).
 *
 * Непустое значение в [PartyComponent.exchangePanel] означает открытое окно. Окно —
 * чистая проекция снимка: таблица истории нефти и земли (срез последних до 12 записей
 * полных рядов снимка) и информационная строка текущей цены строятся из снимка партии;
 * бизнес-правила сделки остаются у движка. История не хранится в компоненте между
 * публикациями: состояние пересобирается из снимка при открытии и на каждой публикации
 * и очищается при закрытии.
 *
 * Шаг покупки (`game/exchange-ui`, требование «Шаг покупки»): [purchaseAsset] —
 * единственное кодирование шага, `null` — шаг не открыт, значение — открыт ровно один
 * шаг покупки выбранного запасного актива. [amount] — текст поля количества, а не
 * величина: промежуточные состояния («пусто», «abc», «1.5») обязаны быть представимы,
 * разбор выполняется свойством [parsedQuantity] без `NumberFormat`/`Locale`: `trim()`,
 * только десятичные цифры, `toLongOrNull()`, положительность. `0`, `-5`, `+5`, `1.5`,
 * `1,5` и переполнение не разбираются. Подтверждение [canConfirm] доступно только при
 * построенном интенте [toIntent] — `BuyStockAsset(asset, amount)`; продаж в окне нет,
 * а баланс и достаточность средств UI не проверяет: правила сделки остаются движку.
 *
 * @property oilHistory ряд таблицы истории цен нефти
 * @property landHistory ряд таблицы истории цен земли
 * @property currentPrices информационная строка текущих цен
 * @property purchaseAsset выбранный для покупки актив; `null` — шаг покупки не открыт
 * @property amount текст поля количества как его ввёл игрок
 */
data class ExchangePanelState(
    val oilHistory: ExchangeHistoryRowState,
    val landHistory: ExchangeHistoryRowState,
    val currentPrices: ExchangeCurrentPriceState,
    val purchaseAsset: StockAsset? = null,
    val amount: String = "",
) {

    /**
     * Канонический вопрос количества открытого шага покупки из контент-слоя общего
     * UI-модуля ([ExchangeMessages.ASK_BARRELS] для нефти, [ExchangeMessages.ASK_ACRES]
     * для земли); `null` — шаг не открыт. Собственных текстов адаптера нет.
     */
    val purchaseQuestion: String?
        get() = when (purchaseAsset) {
            null -> null
            StockAsset.OIL -> ExchangeMessages.ASK_BARRELS
            StockAsset.LAND -> ExchangeMessages.ASK_ACRES
        }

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

    /** Подтверждение доступно при построенном интенте покупки. */
    val canConfirm: Boolean
        get() = toIntent() != null

    /**
     * Интент покупки по текущему состоянию шага; `null` — шаг не открыт или количество
     * не разобрано. Строится только [EstateTradeIntent.BuyStockAsset] (продаж в окне нет);
     * разобранное количество передаётся движку как не-денежная величина `Double`.
     */
    fun toIntent(): EstateTradeIntent? {
        val asset = purchaseAsset ?: return null
        val quantity = parsedQuantity ?: return null
        return EstateTradeIntent.BuyStockAsset(asset, quantity.toDouble())
    }
}
