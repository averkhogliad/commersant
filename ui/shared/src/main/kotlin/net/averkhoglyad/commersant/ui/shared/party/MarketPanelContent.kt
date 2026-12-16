package net.averkhoglyad.commersant.ui.shared.party

import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.LevelAsset

/**
 * Построение готового состояния окна рынка из полного снимка партии (`game/market-ui`,
 * требования «Выбор товара и целевого уровня», «Шаг подтверждения покупки»,
 * «Детерминированный показ»; design `add-market-purchase-ui` §«Детерминированный показ на
 * доме и в шагах»).
 *
 * Единственная точка преобразования фактов снимка в представление: уровни 1..11 с ценами
 * `AssetPrices` (нулевая цена — прочерк и строка шаг не открывает), метка сломанной модели
 * авто из `World.brokenCarModels`, текущие уровень и стоимость актива и признак страховки
 * (`carInsurance.insured` / `houseInsurance.insured`) из `Estate`. Процент покрытия и
 * сумма премии не читаются и не показываются. Цены и стоимости только форматируются общим
 * форматтером UI-слоя ([PartyMoneyFormat]); арифметики зачёта, премии, достаточности
 * средств и итогового баланса нет, справочных запросов к ядру нет — читаются только поля
 * снимка.
 */
internal object MarketPanelContent {

    /** Собирает состояние окна на разделах из текущего снимка партии. */
    fun state(session: GameSession): MarketPanelState =
        MarketPanelState(sections = sections(session))

    /** Готовые разделы окна: автомобили и дома. */
    private fun sections(session: GameSession): MarketSectionsState =
        MarketSectionsState(
            car = section(session, LevelAsset.CAR),
            house = section(session, LevelAsset.HOUSE),
        )

    /**
     * Раздел актива: текущие уровень, стоимость и признак страховки из снимка и строки
     * уровней 1..11.
     */
    private fun section(session: GameSession, asset: LevelAsset): MarketSectionState {
        val estate = session.estate
        return when (asset) {
            LevelAsset.CAR -> MarketSectionState(
                asset = asset,
                currentLevel = estate.carLevel,
                currentValue = PartyMoneyFormat.formatGrobels(estate.carValue),
                levels = levels(session, asset),
                insured = estate.carInsurance.insured,
            )

            LevelAsset.HOUSE -> MarketSectionState(
                asset = asset,
                currentLevel = estate.houseLevel,
                currentValue = PartyMoneyFormat.formatGrobels(estate.houseValue),
                levels = levels(session, asset),
                insured = estate.houseInsurance.insured,
            )
        }
    }

    /** Уровни 1..11 раздела в порядке возрастания. */
    private fun levels(session: GameSession, asset: LevelAsset): List<MarketLevelState> =
        MarketPanelState.LEVELS.map { level -> levelState(session, asset, level) }

    /**
     * Готовая строка уровня: цена из таблицы снимка (нулевая — прочерк, строка не
     * открывает шаг) и метка сломанной модели авто из мира снимка.
     */
    private fun levelState(session: GameSession, asset: LevelAsset, level: Int): MarketLevelState {
        val price = when (asset) {
            LevelAsset.CAR -> session.prices.carValue(level)
            LevelAsset.HOUSE -> session.prices.houseValue(level)
        }
        val selectable = price.signum() > 0
        return MarketLevelState(
            level = level,
            price = if (selectable) {
                PartyMoneyFormat.formatGrobels(price)
            } else {
                MarketPanelState.UNAVAILABLE_PRICE
            },
            selectable = selectable,
            brokenModel = asset == LevelAsset.CAR && session.world.brokenCarModels[level],
        )
    }
}
