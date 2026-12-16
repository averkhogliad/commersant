package net.averkhoglyad.commersant.core.domain.session

/**
 * Страховочное состояние уровневого актива имущества.
 *
 * Флаг [insured] показывает, оформлена ли страховка; [coveragePercent] — целый процент
 * покрытия в диапазоне `[50..104]`. На старте флаг равен `false`, процент берётся из
 * мировых параметров (`World.carPayoutRoll` для авто, `World.insurancePercent` для дома);
 * при покупке с оформлением страховки процент перезаписывается рассчитанным значением
 * (`openspec/changes/add-estate-market/specs/game/estate/spec.md`, требование
 * «Страховочное состояние уровневого актива»).
 *
 * Модель не содержит текстов, подписей и ссылок на UI.
 */
data class AssetInsurance(
    /** Признак оформленной страховки актива. */
    val insured: Boolean,
    /** Процент покрытия, целое число в диапазоне `[50..104]`. */
    val coveragePercent: Int,
) {
    init {
        require(coveragePercent in MIN_COVERAGE_PERCENT..MAX_COVERAGE_PERCENT) {
            "coveragePercent must be in $MIN_COVERAGE_PERCENT..$MAX_COVERAGE_PERCENT, was $coveragePercent"
        }
    }
}

/** Нижняя граница процента покрытия. */
private const val MIN_COVERAGE_PERCENT: Int = 50

/** Верхняя граница процента покрытия. */
private const val MAX_COVERAGE_PERCENT: Int = 104
