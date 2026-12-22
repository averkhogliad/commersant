package net.averkhoglyad.commersant.ui.shared.party

import java.math.BigDecimal

/**
 * Модальное сообщение партии единой очереди: отчёт о выплатах месяца, годовое
 * поздравление, сцена годового графика или результат банковской/имущественной
 * операции.
 *
 * Сообщение-отчёт собирается фабрикой [PayoutReportMessages] из payload `MonthClosed`
 * (форма [PayoutReportMessage]); поздравление — из констант `YearGreeting` без чисел
 * и сумм; сцены годового графика — из снимка партии фабрикой [YearChartMessages];
 * результат операции — из фабрик
 * [BankOperationMessages]/[EstateOperationMessages]/[MarketOperationMessages].
 * Верстка получает подписи и суммы отчёта раздельно, заголовок и точки сцены
 * графика — как есть, а строки прочих сообщений — как есть, и не хранит игровые
 * тексты (ADR 0004 §3.4).
 *
 * Формы взаимоисключающие по смыслу: у сообщения-отчёта заполнена [payoutReport], у
 * поздравления — [yearGreeting], у сцены годового графика — [yearChart], у
 * результата операции — [title]/[line]. Конструктор требует ровно одну заполненную
 * форму: сообщение без формы или с несколькими формами невозможно. Прежние формы
 * сохраняют прежнее поведение.
 *
 * @property title канонический заголовок сообщения; `null` — заголовка в оригинале нет
 * (сообщение-отчёт, поздравление, сцена годового графика, успешная операция)
 * @property line готовая строка сообщения результата операции; для отчёта,
 * поздравления и сцены годового графика пустая — их содержание живёт в собственной форме
 * @property yearGreeting части годового баннера; `null` — сообщение-отчёт, сцена
 * годового графика или результат операции
 * @property payoutReport необязательная форма отчёта о выплатах; `null` — сообщение
 * года, сцена графика или результат операции
 * @property yearChart необязательная форма сцены годового графика; `null` —
 * сообщение-отчёт, поздравление или результат операции
 */
data class PartyMessage(
    val title: String?,
    val line: String,
    val yearGreeting: YearGreetingBanner? = null,
    val payoutReport: PayoutReportMessage? = null,
    val yearChart: YearChartMessage? = null,
) {

    init {
        val filledForms = listOf(
            title != null || line.isNotEmpty(),
            yearGreeting != null,
            payoutReport != null,
            yearChart != null,
        ).count { filled -> filled }
        require(filledForms == 1) {
            "PartyMessage must carry exactly one form, got $filledForms"
        }
    }
}

/**
 * Части годового баннера YearGreeting как есть из контент-слоя общего UI-модуля.
 *
 * Склейка и верстка — дело GUI-оверлея (design `add-year-events-ui` §«Константы
 * годового баннера в ядре»); числа года в баннере нет.
 *
 * @property prefix ведущая строка «С Новым » с сохранённым завершающим пробелом
 * @property suffix завершающая строка « Годом!» с сохранённым ведущим пробелом
 */
data class YearGreetingBanner(
    val prefix: String,
    val suffix: String,
)

/**
 * Сцена годового графика: заголовок актива и точки среза истории цен из снимка
 * партии (`game/year-review`, требования «Данные графика из снимка партии» и
 * «Тексты сцен годовых графиков из канонического контент-слоя»).
 *
 * [label] — канонический заголовок актива из контент-слоя общего UI-модуля, те же
 * строки рядов, что у окна биржи (`ExchangeMessages.ROW_OIL`/`ExchangeMessages.ROW_LAND`):
 * «Нефть» или «Земля», без числа года и собственных формулировок.
 * [points] — готовые значения среза последних до 12 записей ряда истории цен в
 * порядке снимка (от старой записи к текущей); подпись месяца — индекс записи среза
 * (1..k, k ≤ 12), значения не пересчитываются и не вычисляются в UI.
 *
 * @property label канонический заголовок актива из контент-слоя общего UI-модуля
 * @property points точки среза истории цен из снимка партии
 */
data class YearChartMessage(
    val label: String,
    val points: List<BigDecimal>,
)
