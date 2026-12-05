package net.averkhoglyad.commersant.ui.shared.startup

import net.averkhoglyad.commersant.core.domain.content.MonthMessages
import net.averkhoglyad.commersant.core.domain.event.PayoutDirection
import net.averkhoglyad.commersant.core.domain.event.PayoutItem
import net.averkhoglyad.commersant.core.domain.event.PayoutReport

/**
 * Форма сообщения-отчёта о выплатах закрытого месяца в единой очереди партии.
 *
 * Заголовок и подписи пунктов — готовые строки контента ядра (`MonthMessages`); строки
 * пунктов и итога уже содержат знак направления и целую сумму гроблей, поэтому вёрстка
 * рисует их как есть, не хранит игровые тексты и не вычисляет суммы (ADR 0004 §3.4;
 * design `add-month-payout-report` §«Одно сообщение-отчёт в общей очереди UI»).
 *
 * @property title канонический заголовок отчёта из контента ядра
 * @property items строки «подпись — сумма» в порядке payload отчёта
 * @property total готовая строка итога «Итого — сумма»; знак итога — как в payload
 */
data class PayoutReportMessage(
    val title: String,
    val items: List<String>,
    val total: String,
)

/**
 * Фабрика единственного сообщения-отчёта из отчёта payload `MonthClosed`.
 *
 * Подписи читаются из контента ядра ([MonthMessages.payoutLabel]); суммы только
 * форматируются целым числом гроблей ([PartyMoneyFormat]). Направление пункта
 * ([PayoutDirection]) выбирает форму знака: у списания минус приходит в знаковой сумме
 * payload, поступлению добавляется плюс; итог выводится как есть. Арифметики над
 * суммами и итогом нет — состав и значения приходят из payload (spec
 * `game/month-messages`, ADDED «Тексты отчёта из контента ядра»).
 */
object PayoutReportMessages {

    /** Разделитель подписи и суммы в форме отчёта. */
    private const val SEPARATOR: String = " — "

    /**
     * Собирает сообщение-отчёт; `null` — отчёт пуст, значит ни сообщения, ни паузы.
     *
     * Пункты не додумываются из прежних полей события: пустой `payoutReport` молчит,
     * даже если `taxes` или `bankUpdate` непустые (spec `game/month-messages`,
     * MODIFIED «Отображение только из payload»).
     *
     * @param report отчёт о выплатах из payload закрытого месяца
     */
    fun from(report: PayoutReport): PartyMessage? {
        if (report.items.isEmpty()) {
            return null
        }

        return PartyMessage(
            title = null,
            line = "",
            payoutReport = PayoutReportMessage(
                title = MonthMessages.REPORT_TITLE,
                items = report.items.map(::itemLine),
                total = totalLine(report),
            ),
        )
    }

    /**
     * Строка пункта «подпись — сумма со знаком направления».
     *
     * Знаковая сумма приходит из payload: у списания она отрицательная и формат
     * печатает минус; у поступления формат печатает величину без знака, поэтому
     * плюс добавляется по явному направлению пункта. Арифметики над суммой нет.
     */
    private fun itemLine(item: PayoutItem): String {
        val amount = PartyMoneyFormat.formatGrobels(item.amount)
        val signed = when (item.direction) {
            PayoutDirection.WRITE_OFF -> amount
            PayoutDirection.RECEIPT -> "+$amount"
        }
        return MonthMessages.payoutLabel(item.kind) + SEPARATOR + signed
    }

    /** Строка итога «Итого — сумма»: итог payload выводится как есть. */
    private fun totalLine(report: PayoutReport): String =
        MonthMessages.TOTAL_TITLE + SEPARATOR + PartyMoneyFormat.formatGrobels(report.total)
}
