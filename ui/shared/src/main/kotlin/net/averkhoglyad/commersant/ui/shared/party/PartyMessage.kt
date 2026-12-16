package net.averkhoglyad.commersant.ui.shared.party

/**
 * Модальное сообщение партии единой очереди: отчёт о выплатах месяца, годовое
 * поздравление или результат банковской/имущественной операции.
 *
 * Сообщение-отчёт собирается фабрикой [PayoutReportMessages] из payload `MonthClosed`
 * (форма [PayoutReportMessage]); поздравление — из констант `YearGreeting` без чисел
 * и сумм, результат операции — из фабрик
 * [BankOperationMessages]/[EstateOperationMessages]/[MarketOperationMessages].
 * Верстка получает подписи и суммы отчёта раздельно, а строки прочих сообщений — как
 * есть, и не хранит игровые тексты (ADR 0004 §3.4).
 *
 * Формы взаимоисключающие по смыслу: у сообщения-отчёта заполнена [payoutReport], у
 * поздравления — [yearGreeting], у результата операции — [title]/[line]. Прежние формы
 * сохраняют прежнее поведение.
 *
 * @property title канонический заголовок сообщения; `null` — заголовка в оригинале нет
 * (сообщение-отчёт, поздравление, успешная операция)
 * @property line готовая строка сообщения результата операции; для отчёта и
 * поздравления пустая — их текст живёт в собственной форме
 * @property yearGreeting части годового баннера; `null` — сообщение-отчёт или
 * результат операции
 * @property payoutReport необязательная форма отчёта о выплатах; `null` — сообщение
 * года или результата операции
 */
data class PartyMessage(
    val title: String?,
    val line: String,
    val yearGreeting: YearGreetingBanner? = null,
    val payoutReport: PayoutReportMessage? = null,
)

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
