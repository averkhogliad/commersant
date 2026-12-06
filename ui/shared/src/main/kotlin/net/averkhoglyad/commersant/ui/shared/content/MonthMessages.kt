package net.averkhoglyad.commersant.ui.shared.content

import net.averkhoglyad.commersant.core.domain.event.PayoutKind
import net.averkhoglyad.commersant.core.domain.event.TaxKind
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Тексты месячных сообщений и отчёта о выплатах — контент-слой общего UI-модуля дословно.
 *
 * Источник: корпус контента `docs/original/9_content_catalog.md` §13, CS `0000`
 * (CP866 — UTF-8, без нормализации; внутренние пробелы сохранены как в дампе):
 * `0000:01DD` «Счет за дом», `0000:01F4` «Счет за землю», `0000:01E9` «Вы должны ».
 */
object MonthMessages {

    /** Заголовок счёта за дом: `0000:01DD`. */
    const val HOUSE_TITLE: String = "Счет за дом"

    /** Заголовок счёта за землю: `0000:01F4`. */
    const val LAND_TITLE: String = "Счет за землю"

    /** Префикс строки начисления: `0000:01E9`; завершающий пробел сохранён. */
    const val CHARGE_PREFIX: String = "Вы должны "

    /**
     * Заголовок отчёта о выплатах: `0000:0189`.
     *
     * Строка корпуса «С Вас за прошлый месяц - » сознательно не сохраняется дословно:
     * по утверждённой постановке для контент-слоя общего UI-модуля дефис и
     * завершающий пробел убраны, заголовок ровно «С Вас за прошлый месяц».
     */
    const val REPORT_TITLE: String = "С Вас за прошлый месяц"

    /** Подпись налогового пункта отчёта (подоходный налог): `0000:01A3`. */
    const val INCOME_TAX_TITLE: String = "Налоговая инспекция"

    /**
     * Подпись пункта выплаты вклада. В корпусе `docs/original/9_content_catalog.md`
     * такой строки нет: новая минимальная константа контент-слоя общего UI-модуля, не текст UI.
     */
    const val DEPOSIT_PAYOUT_TITLE: String = "Выплата вклада"

    /** Подпись пункта погашения кредита; в корпусе строки нет — новая константа контент-слоя общего UI-модуля. */
    const val LOAN_REPAYMENT_TITLE: String = "Погашение кредита"

    /** Подпись строки итога отчёта; в корпусе строки нет — новая константа контент-слоя общего UI-модуля. */
    const val TOTAL_TITLE: String = "Итого"

    /**
     * Канонический заголовок сообщения для вида начисления [kind].
     *
     * `null` — в оригинале заголовка для вида нет (подоходный налог), сообщение
     * показывает только строку начисления. `when` исчерпывающий: новый вид
     * начисления ломает компиляцию.
     */
    fun title(kind: TaxKind): String? = when (kind) {
        TaxKind.INCOME -> null
        TaxKind.HOUSE -> HOUSE_TITLE
        TaxKind.LAND -> LAND_TITLE
    }

    /**
     * Подпись пункта отчёта о выплатах для вида статьи [kind].
     *
     * Налоговые подписи — канонические строки корпуса; для счёта за дом и счёт за землю
     * используются существующие [HOUSE_TITLE]/[LAND_TITLE]; подписи банковских пунктов
     * и итога — новые константы. `when` исчерпывающий: новый вид статьи ломает
     * компиляцию.
     */
    fun payoutLabel(kind: PayoutKind): String = when (kind) {
        PayoutKind.INCOME_TAX -> INCOME_TAX_TITLE
        PayoutKind.HOUSE_BILL -> HOUSE_TITLE
        PayoutKind.LAND_BILL -> LAND_TITLE
        PayoutKind.DEPOSIT_PAYOUT -> DEPOSIT_PAYOUT_TITLE
        PayoutKind.LOAN_REPAYMENT -> LOAN_REPAYMENT_TITLE
    }

    /**
     * Строка начисления: [CHARGE_PREFIX] и сумма целым числом гроблей.
     *
     * Округление только представления — scale 0, `HALF_UP`, как формат панели
     * статуса; бизнес-вычислений над суммой нет.
     */
    fun chargeLine(amount: BigDecimal): String =
        CHARGE_PREFIX + amount.setScale(0, RoundingMode.HALF_UP).toPlainString()
}
