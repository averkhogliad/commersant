package net.averkhoglyad.commersant.core.domain.content

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Конвертация процентных величин панели статуса в ядре (design `add-gui-layout`):
 * вёрстка вычислений не выполняет — только форматирует готовые значения.
 */
class StatusPanelTest {

    // Доли налогов оригинала: дом [0.07..0.21], земля [0.01..0.07]

    @Test
    fun `fraction percent converts house tax bounds`() {
        assertEquals(7, StatusPanel.fractionPercent(0.07))
        assertEquals(21, StatusPanel.fractionPercent(0.21))
    }

    @Test
    fun `fraction percent converts land tax bounds`() {
        assertEquals(1, StatusPanel.fractionPercent(0.01))
        assertEquals(7, StatusPanel.fractionPercent(0.07))
    }

    // Доходный налог и ставки оригинала хранятся в процентных пунктах: [1..3], [8..17]

    @Test
    fun `percent points pass through income tax bounds`() {
        assertEquals(1, StatusPanel.percentPoints(1.0))
        assertEquals(3, StatusPanel.percentPoints(3.0))
    }

    @Test
    fun `percent points pass through interest bounds`() {
        assertEquals(8, StatusPanel.percentPoints(8.0))
        assertEquals(17, StatusPanel.percentPoints(17.0))
    }
}
