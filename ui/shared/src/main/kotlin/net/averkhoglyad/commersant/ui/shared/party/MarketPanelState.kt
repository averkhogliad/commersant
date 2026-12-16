package net.averkhoglyad.commersant.ui.shared.party

import net.averkhoglyad.commersant.core.domain.session.AssetPrices
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.ui.shared.content.MarketMessages

/**
 * Шаг окна рынка (F2) в шаг-машине «разделы → подтверждение → страховка → результат»
 * (`game/market-ui`, design `add-market-purchase-ui` §«Шаг-машина покупки и страховки»).
 *
 * Разделы ([Sections]) показывают автомобили и дома; выбор целевого уровня открывает
 * подтверждение ([Confirmation]); подтверждение открывает страховочный шаг ([Insurance]).
 * Ответ страховочного шага собирает признак страховки, вызывает движок ровно один раз и
 * уходит результатом в единую очередь сообщений, закрывая шаги возвратом к разделам.
 * Закрытие окна или отмена шага очищают шаг. Состояния взаимоисключающие: `when` по этому
 * типу исчерпывающий.
 */
sealed interface MarketStep {

    /** Разделы окна: шаг не открыт. */
    data object Sections : MarketStep

    /** Шаг подтверждения выбранного целевого уровня [targetLevel] актива [asset]. */
    data class Confirmation(val asset: LevelAsset, val targetLevel: Int) : MarketStep

    /**
     * Страховочный шаг покупки: актив [asset] и целевой уровень [targetLevel]. Ответ
     * «1 — да» или отказ собирает признак страховки и сразу передаёт движку одну операцию
     * покупки; отдельного сохранённого ответа в шаге нет.
     */
    data class Insurance(val asset: LevelAsset, val targetLevel: Int) : MarketStep
}

/**
 * Готовая строка уровня раздела окна рынка (`game/market-ui`, требования «Выбор товара и
 * целевого уровня», «Детерминированный показ»).
 *
 * [price] — цена уровня из таблицы `AssetPrices` снимка целыми гроблями общим форматтером
 * UI-слоя ([PartyMoneyFormat]); у уровня с нулевой ценой вместо цены прочерк
 * [MarketPanelState.UNAVAILABLE_PRICE], строка приглушается версткой и шаг не открывает
 * ([selectable] = false). [brokenModel] — флаг сломанной модели авто из мира снимка: метка
 * [brokenLabel] — каноническая строка «Эта машина сломана!», уровень остаётся выбираемым
 * (отказ `BROKEN_CAR_MODEL` выносит движок). Значение [price] — форматированный факт
 * снимка, арифметики зачёта, премии и баланса в состоянии нет.
 *
 * @property level номер уровня 1..11
 * @property price цена уровня целыми гроблями либо прочерк при нулевой цене
 * @property selectable признак «строка открывает шаг»: цена уровня положительна
 * @property brokenModel флаг сломанной модели авто из `World.brokenCarModels`
 */
data class MarketLevelState(
    val level: Int,
    val price: String,
    val selectable: Boolean,
    val brokenModel: Boolean = false,
) {

    /** Числовая подпись уровня; фрагмент «-комн. -» не восстанавливается. */
    val label: String
        get() = level.toString()

    /** Каноническая метка сломанной модели; `null` — модель исправна или это дом. */
    val brokenLabel: String?
        get() = if (brokenModel) MarketMessages.BROKEN_CAR else null
}

/**
 * Раздел окна рынка (`game/market-ui`, требования «Выбор товара и целевого уровня»,
 * «Детерминированный показ»): актив, его текущий уровень и стоимость из снимка и строки
 * уровней 1..11 с ценами из таблицы снимка.
 *
 * [currentLevel], [currentValue] и [insured] — факты `Estate` снимка для
 * информационной строки раздела; признак страховки читается из `carInsurance.insured`
 * (автомобили) и `houseInsurance.insured` (дома) и показывается строкой контент-слоя
 * ([insuranceLabel], [insuranceStatus]) без суммы премии и процента покрытия. Зачёт,
 * премия и итоги не вычисляются; строк состояния страховки адаптер не придумывает.
 *
 * @property asset актив раздела
 * @property currentLevel текущий уровень актива игрока из снимка
 * @property currentValue текущая стоимость актива игрока целыми гроблями
 * @property levels готовые строки уровней 1..11 в порядке возрастания
 * @property insured признак оформленной страховки текущего актива из снимка
 */
data class MarketSectionState(
    val asset: LevelAsset,
    val currentLevel: Int,
    val currentValue: String,
    val levels: List<MarketLevelState>,
    val insured: Boolean = false,
) {

    /** Подпись признака страховки в фактах раздела: строка контент-слоя общего UI-модуля. */
    val insuranceLabel: String
        get() = MarketMessages.INSURANCE_FACT_LABEL

    /** Признак страховки текущего актива из снимка: строка контент-слоя общего UI-модуля. */
    val insuranceStatus: String
        get() = if (insured) {
            MarketMessages.INSURANCE_INSURED
        } else {
            MarketMessages.INSURANCE_UNINSURED
        }
}

/** Два раздела окна рынка: автомобили ([car]) и дома ([house]). */
data class MarketSectionsState(
    val car: MarketSectionState,
    val house: MarketSectionState,
) {

    /** Раздел актива [asset]; `when` исчерпывающий. */
    fun section(asset: LevelAsset): MarketSectionState =
        when (asset) {
            LevelAsset.CAR -> car
            LevelAsset.HOUSE -> house
        }
}

/**
 * Факты шага подтверждения покупки из снимка (`game/market-ui`, требования «Шаг
 * подтверждения покупки», «Детерминированный показ»).
 *
 * Актив и целевой уровень — выбранная позиция; цена целевого уровня и текущая стоимость
 * актива игрока — отдельные значения снимка. Будущий баланс, сумма зачёта, премия и
 * достаточность средств не вычисляются и в состоянии отсутствуют.
 *
 * @property asset актив покупки
 * @property targetLevel целевой уровень 1..11
 * @property targetPrice цена целевого уровня целыми гроблями либо прочерк при нулевой цене
 * @property currentLevel текущий уровень актива игрока из снимка
 * @property currentValue текущая стоимость актива игрока целыми гроблями
 */
data class MarketConfirmationState(
    val asset: LevelAsset,
    val targetLevel: Int,
    val targetPrice: String,
    val currentLevel: Int,
    val currentValue: String,
) {

    /** Числовая подпись целевого уровня. */
    val targetLevelLabel: String
        get() = targetLevel.toString()
}

/**
 * Факты страховочного шага покупки (`game/market-ui`, требования «Страховка в операции
 * покупки», «Тексты окна рынка»).
 *
 * Вопрос страхования применяется без суммы: премия до применения недетерминирована
 * (design `add-market-purchase-ui`, решение A5). Заголовок «Страховое агенство»,
 * вопросы машины/дома и завершение ответа « [1- да]» — канонические строки
 * контент-слоя общего UI-модуля; сумма премии и итоговый баланс в состоянии
 * отсутствуют.
 *
 * @property asset актив покупки
 * @property targetLevel целевой уровень 1..11
 */
data class MarketInsuranceState(
    val asset: LevelAsset,
    val targetLevel: Int,
) {

    /** Заголовок страхового раздела: каноническая строка «Страховое агенство». */
    val title: String
        get() = MarketMessages.INSURANCE_TITLE

    /** Вопрос страхования актива без суммы: каноническая строка контент-слоя. */
    val question: String
        get() = when (asset) {
            LevelAsset.CAR -> MarketMessages.INSURANCE_CAR_QUESTION
            LevelAsset.HOUSE -> MarketMessages.INSURANCE_HOUSE_QUESTION
        }

    /** Завершение ответа: каноническая строка « [1- да]» с ведущим пробелом. */
    val answerSuffix: String
        get() = MarketMessages.INSURANCE_ANSWER_SUFFIX

    /** Полная строка вопроса с каноническим завершением ответа « [1- да]». */
    val prompt: String
        get() = question + answerSuffix

    /** Числовая подпись целевого уровня. */
    val targetLevelLabel: String
        get() = targetLevel.toString()
}

/**
 * Состояние открытого окна рынка (F2) — модальной сцены экрана партии
 * (`game/market-ui`, design `add-market-purchase-ui` §«Состав и сборка окна»,
 * §«Шаг-машина покупки и страховки», §«Детерминированный показ на доме и в шагах»).
 *
 * Непустое значение в [PartyComponent.marketPanel] означает открытое окно. [sections] —
 * готовая проекция снимка: разделы автомобилей и домов с уровнями 1..11, ценами из
 * `prices`, пометками сломанных моделей из `world.brokenCarModels`, текущими
 * уровнями/стоимостями имущества и признаком страховки из `estate.carInsurance.insured` /
 * `estate.houseInsurance.insured`. [step] — единственное кодирование шага: разделы,
 * подтверждение выбранного уровня или страховка; факты подтверждения доступны отдельно
 * через [confirmation], пока открыт этот шаг, а канонические тексты страховочного шага —
 * через [insurance].
 *
 * Состояние хранит только факты снимка и выбранную позицию: окно не вычисляет зачёт,
 * премию, достаточность средств и итоговый баланс, не запрашивает справочные суммы у
 * ядра и не меняет снимок до вызова движка. Полномочие проверять доступность уровня,
 * сломанную модель и средства остаётся движку; признак страховки собирается ответом на
 * страховочном шаге и передаётся в единственную операцию покупки.
 *
 * @property sections готовая проекция разделов из снимка
 * @property step текущий шаг окна; по умолчанию разделы
 */
data class MarketPanelState(
    val sections: MarketSectionsState,
    val step: MarketStep = MarketStep.Sections,
) {

    /** Каноническое меню разделов из контент-слоя общего UI-модуля. */
    val menu: String
        get() = MarketMessages.MENU

    /** Выбранный актив открытого шага; `null` — открыты разделы. */
    val selectedAsset: LevelAsset?
        get() = when (val current = step) {
            MarketStep.Sections -> null
            is MarketStep.Confirmation -> current.asset
            is MarketStep.Insurance -> current.asset
        }

    /** Целевой уровень открытого шага; `null` — открыты разделы. */
    val targetLevel: Int?
        get() = when (val current = step) {
            MarketStep.Sections -> null
            is MarketStep.Confirmation -> current.targetLevel
            is MarketStep.Insurance -> current.targetLevel
        }

    /** Открыт ли шаг поверх разделов: выбор уровня доступен только без открытого шага. */
    val hasOpenStep: Boolean
        get() = step != MarketStep.Sections

    /**
     * Факты шага подтверждения из снимка; `null` — шаг подтверждения не открыт.
     * Цена целевого уровня и текущая стоимость актива — отдельные строки фактов.
     */
    val confirmation: MarketConfirmationState?
        get() {
            val current = step as? MarketStep.Confirmation ?: return null
            val section = sections.section(current.asset)
            val level = section.levels.firstOrNull { it.level == current.targetLevel } ?: return null
            return MarketConfirmationState(
                asset = current.asset,
                targetLevel = current.targetLevel,
                targetPrice = level.price,
                currentLevel = section.currentLevel,
                currentValue = section.currentValue,
            )
        }

    /**
     * Факты страховочного шага; `null` — страховочный шаг не открыт.
     * Заголовок, вопрос без суммы и завершение ответа — канонические строки контент-слоя.
     */
    val insurance: MarketInsuranceState?
        get() {
            val current = step as? MarketStep.Insurance ?: return null
            return MarketInsuranceState(
                asset = current.asset,
                targetLevel = current.targetLevel,
            )
        }

    companion object {

        /**
         * Диапазон уровней разделов: 1..11 по таблицам цен снимка. Уровень с нулевой
         * ценой показывает прочерк и шаг не открывает ([MarketLevelState.selectable]).
         */
        val LEVELS: IntRange = 1..AssetPrices.LEVELS_COUNT

        /** Прочерк вместо цены уровня с нулевой ценой таблицы снимка. */
        const val UNAVAILABLE_PRICE: String = "—"
    }
}
