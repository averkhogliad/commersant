package net.averkhoglyad.commersant.ui.shared.party

import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.ui.shared.content.AssetNames
import net.averkhoglyad.commersant.ui.shared.content.MarketMessages

/**
 * Шаг окна рынка (F2) в шаг-машине «разделы → подтверждение → страховка → результат»
 * (`game/market-ui`, design `refactor-level-asset-vo` §«Общий UI: рынок, имущество и
 * сообщения по ключу»).
 *
 * Разделы ([Sections]) показывают доступные предложения автомобилей и домов; выбор
 * предложения по строковому ключу открывает подтверждение ([Confirmation]); подтверждение
 * открывает страховочный шаг ([Insurance]). Шаги несут актив, ключ и цену выбранного
 * предложения. Ответ страховочного шага собирает признак страховки, вызывает движок ровно
 * один раз и уходит результатом в единую очередь сообщений, закрывая шаги возвратом к
 * разделам. Закрытие окна или отмена шага очищают шаг. Состояния взаимоисключающие: `when`
 * по этому типу исчерпывающий.
 */
sealed interface MarketStep {

    /** Разделы окна: шаг не открыт. */
    data object Sections : MarketStep

    /** Шаг подтверждения выбранного предложения [key] актива [asset] по цене [price]. */
    data class Confirmation(
        val asset: LevelAsset,
        val key: String,
        val price: String,
    ) : MarketStep

    /**
     * Страховочный шаг покупки: актив [asset], ключ [key] и цена [price] выбранного
     * предложения. Ответ «1 — да» или отказ собирает признак страховки и сразу передаёт
     * движку одну операцию покупки; отдельного сохранённого ответа в шаге нет.
     */
    data class Insurance(
        val asset: LevelAsset,
        val key: String,
        val price: String,
    ) : MarketStep
}

/**
 * Готовая строка предложения раздела окна рынка (`game/market-ui`, требования «Выбор
 * доступного предложения актива», «Детерминированный показ»).
 *
 * [key] — стабильный строковый ключ предложения снимка, [name] — каноническое
 * наименование из контент-слоя ([AssetNames.displayName]), [price] — цена предложения
 * целыми гроблями общим форматтером UI-слоя ([PartyMoneyFormat]). [brokenModel] —
 * признак сломанной модели автомобиля из предложения снимка: метка [brokenLabel] —
 * каноническая строка «Эта машина сломана!», предложение остаётся выбираемым (отказ
 * `BROKEN_CAR_MODEL` выносит движок). Значение [price] — форматированный факт снимка,
 * арифметики зачёта, премии и баланса в состоянии нет.
 *
 * @property key строковый ключ предложения
 * @property name каноническое наименование актива из контент-слоя
 * @property price цена предложения целыми гроблями
 * @property brokenModel признак сломанной модели автомобиля из предложения снимка
 */
data class MarketOfferState(
    val key: String,
    val name: String,
    val price: String,
    val brokenModel: Boolean = false,
) {

    /** Каноническая метка сломанной модели; `null` — модель исправна или это дом. */
    val brokenLabel: String?
        get() = if (brokenModel) MarketMessages.BROKEN_CAR else null
}

/**
 * Раздел окна рынка (`game/market-ui`, требования «Выбор доступного предложения актива»,
 * «Детерминированный показ»): актив, текущие ключ, наименование и стоимость из снимка и
 * доступные предложения снимка.
 *
 * [currentKey], [currentName] и [currentValue] — факты `Estate` снимка для
 * информационной строки раздела: при отсутствии ключа [currentName] равен `null`, а
 * [currentValue] показывает стоимость `0`; при наличии ключа наименование берётся из
 * контент-слоя ([AssetNames.displayName]), стоимость форматируется. Признак страховки
 * читается из `car.insurance.insured` (автомобили) и `house.insurance.insured` (дома) и
 * показывается строкой контент-слоя ([insuranceLabel], [insuranceStatus]) без суммы
 * премии и процента покрытия. Зачёт, премия и итоги не вычисляются; строки состояния
 * страховки адаптер не придумывает.
 *
 * @property asset актив раздела
 * @property currentKey текущий строковый ключ актива игрока; `null` — актива нет
 * @property currentName наименование текущего актива из контент-слоя; `null` — актива нет
 * @property currentValue текущая стоимость актива игрока целыми гроблями; `0` при отсутствии
 * @property offers доступные предложения снимка в порядке снимка
 * @property insured признак оформленной страховки текущего актива из снимка
 */
data class MarketSectionState(
    val asset: LevelAsset,
    val currentKey: String?,
    val currentName: String?,
    val currentValue: String,
    val offers: List<MarketOfferState>,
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
 * Актив, ключ, наименование и цена выбранного предложения — отдельные значения снимка;
 * текущие ключ, наименование и стоимость актива игрока — отдельная строка фактов.
 * Будущий баланс, сумма зачёта, премия и достаточность средств не вычисляются и в
 * состоянии отсутствуют.
 *
 * @property asset актив покупки
 * @property targetKey ключ выбранного предложения
 * @property targetName наименование выбранного предложения из контент-слоя
 * @property targetPrice цена выбранного предложения целыми гроблями
 * @property currentKey текущий ключ актива игрока из снимка; `null` — актива нет
 * @property currentName текущее наименование актива игрока; `null` — актива нет
 * @property currentValue текущая стоимость актива игрока целыми гроблями
 */
data class MarketConfirmationState(
    val asset: LevelAsset,
    val targetKey: String,
    val targetName: String,
    val targetPrice: String,
    val currentKey: String?,
    val currentName: String?,
    val currentValue: String,
)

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
 * @property targetKey ключ выбранного предложения
 * @property targetName наименование выбранного предложения из контент-слоя
 * @property targetPrice цена выбранного предложения целыми гроблями
 */
data class MarketInsuranceState(
    val asset: LevelAsset,
    val targetKey: String,
    val targetName: String,
    val targetPrice: String,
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
}

/**
 * Состояние открытого окна рынка (F2) — модальной сцены экрана партии
 * (`game/market-ui`, design `refactor-level-asset-vo` §«Общий UI: рынок, имущество и
 * сообщения по ключу»).
 *
 * Непустое значение в [PartyComponent.marketPanel] означает открытое окно. [sections] —
 * готовая проекция снимка: разделы автомобилей и домов с доступными предложениями из
 * `assetOffers`, наименованиями из контент-слоя, ценами, метками сломанных моделей,
 * текущими ключами/наименованиями/стоимостями имущества и признаком страховки из
 * `estate.car.insurance.insured` / `estate.house.insurance.insured`. [step] —
 * единственное кодирование шага: разделы, подтверждение выбранного предложения или
 * страховка; факты подтверждения доступны отдельно через [confirmation], пока открыт
 * этот шаг, а канонические тексты страховочного шага — через [insurance].
 *
 * Состояние хранит только факты снимка и выбранное предложение: окно не вычисляет
 * зачёт, премию, достаточность средств и итоговый баланс, не запрашивает справочные
 * суммы у ядра и не меняет снимок до вызова движка. Полномочие проверять доступность
 * предложения, сломанную модель и средства остаётся движку; признак страховки
 * собирается ответом на страховочном шаге и передаётся в единственную операцию
 * покупки.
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

    /** Ключ выбранного предложения открытого шага; `null` — открыты разделы. */
    val targetKey: String?
        get() = when (val current = step) {
            MarketStep.Sections -> null
            is MarketStep.Confirmation -> current.key
            is MarketStep.Insurance -> current.key
        }

    /** Открыт ли шаг поверх разделов: выбор предложения доступен только без открытого шага. */
    val hasOpenStep: Boolean
        get() = step != MarketStep.Sections

    /**
     * Факты шага подтверждения из снимка; `null` — шаг подтверждения не открыт.
     * Наименование и цена выбранного предложения и текущие ключ/наименование/стоимость
     * актива — отдельные строки фактов.
     */
    val confirmation: MarketConfirmationState?
        get() {
            val current = step as? MarketStep.Confirmation ?: return null
            val section = sections.section(current.asset)
            val offer = section.offers.firstOrNull { it.key == current.key }
            return MarketConfirmationState(
                asset = current.asset,
                targetKey = current.key,
                targetName = offer?.name ?: AssetNames.displayName(current.key),
                targetPrice = offer?.price ?: current.price,
                currentKey = section.currentKey,
                currentName = section.currentName,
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
            val section = sections.section(current.asset)
            val offer = section.offers.firstOrNull { it.key == current.key }
            return MarketInsuranceState(
                asset = current.asset,
                targetKey = current.key,
                targetName = offer?.name ?: AssetNames.displayName(current.key),
                targetPrice = offer?.price ?: current.price,
            )
        }
}
