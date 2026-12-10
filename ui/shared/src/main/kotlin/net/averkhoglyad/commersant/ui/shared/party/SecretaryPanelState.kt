package net.averkhoglyad.commersant.ui.shared.party

import java.time.LocalDate
import net.averkhoglyad.commersant.ui.shared.content.SecretaryMessages

/**
 * Вид строки таблицы журнала обязательств (`game/secretary-ui` R9).
 *
 * `when` по этому перечислению в построении строк исчерпывающий: новый вид ломает
 * компиляцию, а не молча остаётся без подписи контент-слоя.
 */
enum class SecretaryRowKind {

    /** Погашение кредита. */
    LOAN,

    /** Выплата вклада. */
    DEPOSIT,

    /** День рождения игрока. */
    BIRTHDAY,

    /** Сезонное отопление — повторяющаяся строка. */
    HEATING,
}

/**
 * Готовое обозначение срока строки журнала (`game/secretary-ui` R9).
 *
 * Обозначения приходят из контент-слоя ([SecretaryMessages]): «через N мес.» для
 * банковских строк, «сегодня»/«в течение года» для дня рождения, «ежемесячно» для
 * отопления. Месяцы и даты не вычисляются UI: число месяцев — из проекции ядра,
 * дата — из снимка.
 */
sealed interface SecretaryDeadline {

    /** Готовая подпись срока из контент-слоя. */
    val label: String

    /**
     * Срок банковской строки: готовая подпись «через N мес.» по числу месяцев из
     * проекции ядра.
     */
    data class Months(override val label: String) : SecretaryDeadline

    /**
     * День рождения: обозначение срока контент-слоя и ближайшая дата.
     *
     * [date] — готовое значение снимка; форматирование даты — слой рендеринга GUI
     * (design `add-secretary-ui` §«Горизонт журнала — 12 месяцев»).
     */
    data class Birthday(
        override val label: String,
        val date: LocalDate,
    ) : SecretaryDeadline

    /** Повторяющийся срок отопления: «ежемесячно». */
    data object Monthly : SecretaryDeadline {
        override val label: String
            get() = SecretaryMessages.DEADLINE_MONTHLY
    }
}

/**
 * Готовая сводка партии для окна Секретаря (`game/secretary-ui` R8).
 *
 * Поля — значения текущего снимка без вычислений: имя игрока, баланс (отрицательный —
 * со знаком), стоимости дома и машины, запасы нефти и земли, дата партии. Денежные
 * величины уже представлены целыми гроблями общим форматтером UI-слоя
 * ([PartyMoneyFormat]); запасы — целым представлением, как в шапке экрана партии.
 * [date] — готовое значение снимка; форматирование даты — слой рендеринга GUI
 * (ADR 0011; design `add-secretary-ui` §«Компонент и GUI-хром»).
 */
data class SecretarySummaryState(
    val name: String,
    val balance: String,
    val houseValue: String,
    val carValue: String,
    val oil: String,
    val land: String,
    val date: LocalDate,
)

/**
 * Готовая строка таблицы журнала обязательств (`game/secretary-ui` R9).
 *
 * [title] — подпись вида из контент-слоя, [deadline] — готовое обозначение срока,
 * [amount] — сумма целыми гроблями общим форматтером UI-слоя; `null` — у строки нет
 * денежной суммы (день рождения). Верстка размещает готовые значения и не вычисляет
 * ни сумм, ни сроков, ни дат, ни подписей.
 */
data class SecretaryRowState(
    val kind: SecretaryRowKind,
    val title: String,
    val deadline: SecretaryDeadline,
    val amount: String?,
)

/**
 * Состояние окна Секретаря (`game/secretary-ui` R6–R9).
 *
 * Окно информационное: состояние несёт только сводку снимка и строки журнала ядра.
 * Шагов, операций и полей ввода нет — окно событий не запускает и фокус не забирает
 * (в отличие от панелей с шагом суммы или количества).
 *
 * [rows] приходят в порядке проекции ядра; пустой список — явное пустое состояние
 * таблицы, подпись которого отдаёт [emptyState]. Реальный снимок всегда содержит
 * строки дня рождения и отопления (spec `game/secretary` R2), поэтому пустой журнал
 * достижим только на синтетической пустой проекции — на ней и проверяется сценарий
 * «Пустой журнал» спеки UI.
 *
 * @property summary готовая сводка партии
 * @property rows готовые строки журнала в порядке отображения
 */
data class SecretaryPanelState(
    val summary: SecretarySummaryState,
    val rows: List<SecretaryRowState>,
) {

    /** Журнал пуст: таблица показывает явное пустое состояние. */
    val isJournalEmpty: Boolean
        get() = rows.isEmpty()

    /** Готовая подпись пустого состояния; `null` — строки есть. */
    val emptyState: String?
        get() = if (isJournalEmpty) SecretaryMessages.EMPTY_STATE else null
}
