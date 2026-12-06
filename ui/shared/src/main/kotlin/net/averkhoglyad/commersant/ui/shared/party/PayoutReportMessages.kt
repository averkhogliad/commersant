package net.averkhoglyad.commersant.ui.shared.party

import net.averkhoglyad.commersant.core.domain.event.PayoutItem
import net.averkhoglyad.commersant.core.domain.event.PayoutReport
import net.averkhoglyad.commersant.ui.shared.content.MonthMessages

/**
 * Строка отчёта о расходах: подпись статьи и готовая сумма раздельно.
 *
 * Обе части — готовые строки для верстки: подпись приходит из контент-слоя общего UI-модуля, сумма —
 * положительное целое число гроблей с разделителем тысяч. Верстка размещает их по
 * колонкам и не хранит игровые тексты, не вычисляет суммы и итог (design
 * `polish-month-report` §«Сообщение-отчёт как структурированные строки»).
 *
 * @property label подпись статьи из контент-слоя общего UI-модуля
 * @property amount готовая сумма без знака: положительные целые гробли с разделителем
 */
data class PayoutReportLine(
    val label: String,
    val amount: String,
)

/**
 * Форма сообщения-отчёта о расходах закрытого месяца в единой очереди партии.
 *
 * Заголовок, подписи статей и подпись итога — готовые строки контент-слоя общего UI-модуля
 * (`MonthMessages`); суммы уже положительные целые гробли с разделителем тысяч.
 * Верстка получает подписи и суммы раздельно и рисует их как есть, не хранит игровые
 * тексты и не вычисляет суммы (ADR 0004 §3.4; design `polish-month-report`
 * §«Сообщение-отчёт как структурированные строки»).
 *
 * @property title канонический заголовок отчёта из контент-слоя общего UI-модуля
 * @property items строки отчёта в порядке payload: подпись статьи и сумма
 * @property total строка итога: подпись «Итого» и абсолютное значение итога payload
 */
data class PayoutReportMessage(
    val title: String,
    val items: List<PayoutReportLine>,
    val total: PayoutReportLine,
)

/**
 * Фабрика единственного сообщения-отчёта из отчёта payload `MonthClosed`.
 *
 * Подписи читаются из контент-слоя общего UI-модуля ([MonthMessages.payoutLabel]);
 * суммы только форматируются положительным целым числом гроблей с разделителем тысяч
 * ([PartyMoneyFormat]). Арифметики над суммами и итогом нет — состав и значения
 * приходят из payload (spec `game/month-messages`
 * «Тексты и суммы отчёта из канонического контент-слоя UI»).
 */
object PayoutReportMessages {

    /** Готовая сумма, означающая строку, которая после округления равна нулю. */
    private const val ZERO_AMOUNT: String = "0"

    /**
     * Собирает сообщение-отчёт; `null` — отчёт пуст или все его строки округляются до
     * нуля, значит ни сообщения, ни паузы.
     *
     * Пункты не додумываются из прежних полей события: пустой `payoutReport` молчит,
     * даже если `taxes` или `bankUpdate` непустые, а строки выплаты вклада и погашения
     * кредита в отчёт не добавляются (spec `game/month-messages`, ADDED «Единственное
     * сообщение из payload закрытия месяца»).
     *
     * @param report отчёт о расходах из payload закрытого месяца
     */
    fun from(report: PayoutReport): PartyMessage? {
        val items = report.items
            .map(::itemLine)
            .filter { line -> line.amount != ZERO_AMOUNT }
        if (items.isEmpty()) {
            return null
        }

        return PartyMessage(
            title = null,
            line = "",
            payoutReport = PayoutReportMessage(
                title = MonthMessages.REPORT_TITLE,
                items = items,
                total = PayoutReportLine(
                    label = MonthMessages.TOTAL_TITLE,
                    amount = PartyMoneyFormat.formatGrobelsGrouped(report.total),
                ),
            ),
        )
    }

    /**
     * Строка пункта: подпись статьи из контент-слоя общего UI-модуля и абсолютная сумма.
     *
     * Знак направления не печатается; пункт, округляющийся до нуля, отбрасывается
     * фильтром [from] — защита от расхождения с ядром, где такие пункты уже исключены.
     */
    private fun itemLine(item: PayoutItem): PayoutReportLine =
        PayoutReportLine(
            label = MonthMessages.payoutLabel(item.kind),
            amount = PartyMoneyFormat.formatGrobelsGrouped(item.amount),
        )
}
