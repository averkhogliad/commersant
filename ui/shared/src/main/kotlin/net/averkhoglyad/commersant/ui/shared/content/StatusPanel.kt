package net.averkhoglyad.commersant.ui.shared.content

import kotlin.math.roundToInt

/**
 * Тексты панели статуса — контент-слой общего UI-модуля дословно.
 *
 * Источник: корпус контента `docs/original/9_content_catalog.md` §13 «Панель статуса»,
 * CS `0000` (внутренние пробелы сохранены как в дампе; CP866 — UTF-8, без нормализации).
 * Подписи активов («Машина», «Дом», «Нефть», «Земля») в §13 отсутствуют — минимальные
 * наименования для верстки панели решения `add-gui-layout`.
 */
object StatusPanel {

    /** Шапка даты: `0000:10E3`. */
    const val TODAY: String = "Сегодня :"

    /** Баланс: `0000:1106`. */
    const val ON_ACCOUNT: String = "У Вас на счету:"

    /** Обязательства игрока (займы): `0000:1116`. */
    const val YOU_OWE: String = "Вы должны     :"

    /** Обязательства банка (вклады): `0000:1126`. */
    const val OWED_TO_YOU: String = "Вам должны    :"

    /** Налог на дом: `0000:116B`. */
    const val HOUSE_PAYMENT: String = "Плата за дом :"

    /** Налог на землю: `0000:117A`. */
    const val LAND_PAYMENT: String = "Плата за землю :"

    /** Кредитная ставка: `0000:118B`. */
    const val CREDIT_INTEREST: String = "Процент под кредит:"

    /** Долговая ставка: `0000:119F`. */
    const val DEBT_INTEREST: String = "Процент под долг  :"

    /** Доходный налог: `0000:11B3`. */
    const val INCOME_TAX: String = "Подоходный налог:"

    /** Персональная заметность (`oil_price[active]` оригинала): `0000:11C5`. */
    const val NOTABILITY: String = "BC:"

    /** Подписи активов — в корпусе §13 отсутствуют, минимальные наименования. */
    const val CAR: String = "Машина"
    const val HOUSE: String = "Дом"
    const val OIL: String = "Нефть"
    const val LAND: String = "Земля"

    /**
     * Цена земли — минимальное наименование для верстки панели: в корпусе §13 подписи
     * цен отсутствуют (прецедент [CAR]/[HOUSE]/[OIL]/[LAND]). Значение строки —
     * `World.landPrice` полного снапшота.
     */
    const val LAND_PRICE: String = "Цена земли"

    /**
     * Мировая цена нефти — `World.globalOilPrice`, а не персональная заметность
     * ([NOTABILITY], `BC:`) и не `oil_price[P]` оригинала. В корпусе §13 подписи нет —
     * минимальное наименование (прецедент [CAR]/[HOUSE]/[OIL]/[LAND]).
     */
    const val OIL_PRICE: String = "Цена нефти"

    /** Процентная интерпретация доли мировой константы: `0.07 → 7` (округление представления). */
    fun fractionPercent(fraction: Double): Int = (fraction * 100).roundToInt()

    /** Процентные пункты как есть: `2.0 → 2` (доходный налог и ставки оригинала хранятся в пунктах). */
    fun percentPoints(points: Double): Int = points.roundToInt()
}
