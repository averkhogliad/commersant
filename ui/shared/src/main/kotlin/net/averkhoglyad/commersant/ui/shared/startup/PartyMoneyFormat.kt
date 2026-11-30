package net.averkhoglyad.commersant.ui.shared.startup

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Формат денежных величин ядра для UI-адаптера: целые гробли.
 *
 * Единая точка представления сумм для панели партии и сообщений операций: дробной
 * части в интерфейсе нет, округляется только представление — бизнес-вычислений над
 * значением нет (ADR 0008; design `add-bank-mechanics-ui` §4).
 */
object PartyMoneyFormat {

    /**
     * Целое представление денежной суммы со scale 0 и округлением `HALF_UP`:
     * `400.00` → `400`, `1000.50` → `1001`, `999.49` → `999`.
     */
    fun formatGrobels(value: BigDecimal): String =
        value.setScale(0, RoundingMode.HALF_UP).toPlainString()
}
