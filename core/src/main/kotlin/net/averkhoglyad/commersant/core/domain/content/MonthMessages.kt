package net.averkhoglyad.commersant.core.domain.content

import net.averkhoglyad.commersant.core.domain.event.TaxKind
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Тексты месячных сообщений — контент ядра дословно (ADR 0004).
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
     * Строка начисления: [CHARGE_PREFIX] и сумма целым числом гроблей.
     *
     * Округление только представления — scale 0, `HALF_UP`, как формат панели
     * статуса; бизнес-вычислений над суммой нет.
     */
    fun chargeLine(amount: BigDecimal): String =
        CHARGE_PREFIX + amount.setScale(0, RoundingMode.HALF_UP).toPlainString()
}
