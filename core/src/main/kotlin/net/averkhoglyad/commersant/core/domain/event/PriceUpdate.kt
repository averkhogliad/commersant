package net.averkhoglyad.commersant.core.domain.event

import java.math.BigDecimal

/**
 * Обновление цены актива за закрытый месяц.
 *
 * @property asset обновлённый актив
 * @property previous цена до месячного расчёта
 * @property current цена после месячного расчёта
 */
data class PriceUpdate(
    val asset: PriceAsset,
    val previous: BigDecimal,
    val current: BigDecimal,
)
