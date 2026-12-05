package net.averkhoglyad.commersant.ui.shared.startup

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Формат денежных величин ядра для UI-адаптера: целые гробли.
 *
 * Единая точка представления сумм для панели партии и сообщений операций: дробной
 * части в интерфейсе нет, округляется только представление — бизнес-вычислений над
 * значением нет (ADR 0008; design `add-bank-mechanics-ui` §4). Для отчёта о расходах
 * есть отдельный метод с группировкой разрядов; остальные формы используют
 * [formatGrobels] без изменений (design `polish-month-report` §«Формат сумм»).
 */
object PartyMoneyFormat {

    /**
     * Целое представление денежной суммы со scale 0 и округлением `HALF_UP`:
     * `400.00` → `400`, `1000.50` → `1001`, `999.49` → `999`.
     */
    fun formatGrobels(value: BigDecimal): String =
        value.setScale(0, RoundingMode.HALF_UP).toPlainString()

    /**
     * Положительное целое представление денежной суммы с группировкой разрядов
     * пробелом: `1000` → `1 000`, `1234567` → `1 234 567`.
     *
     * Знак отбрасывается, округление — scale 0, `HALF_UP`, как у [formatGrobels];
     * разделитель вставляется по три цифры вручную, поэтому формат не зависит от
     * локали JVM. Применяется только в отчёте о расходах; панель и сообщения операций
     * продолжают использовать [formatGrobels] (design `polish-month-report`
     * §«Формат сумм»).
     */
    fun formatGrobelsGrouped(value: BigDecimal): String {
        val digits = value.abs().setScale(0, RoundingMode.HALF_UP).toPlainString()
        return groupThousands(digits)
    }

    /** Вставка пробела перед каждой группой из трёх цифр, начиная с конца. */
    private fun groupThousands(digits: String): String = buildString {
        digits.forEachIndexed { index, digit ->
            if (index > 0 && (digits.length - index) % 3 == 0) {
                append(' ')
            }
            append(digit)
        }
    }
}
