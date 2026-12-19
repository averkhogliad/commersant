package net.averkhoglyad.commersant.ui.shared.party

import java.math.BigDecimal
import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.BankOperation

/**
 * Операция банковской панели: вклад или заём.
 *
 * `when` по этому перечислению в [BankPanelState.toIntent] исчерпывающий: новая операция
 * ломает компиляцию, а не молча остаётся без интента движку
 * (design `add-bank-mechanics-ui` §2, `polish-estate-bank-panels` §2).
 */
enum class BankOperationKind {

    /** Вклад: сумма списывается с баланса игрока. */
    DEPOSIT,

    /** Заём: сумма зачисляется на баланс игрока. */
    LOAN,
}

/**
 * Состояние банковской панели партии: открытый шаг операции, текст суммы и выбранный
 * срок операции.
 *
 * [operation] — единственное кодирование шага: `null` — операция не выбрана, поле суммы
 * и подтверждение недоступны; значение — открытый шаг выбранной операции. Явный `null`
 * фиксирует требование «поля только после выбора операции» на уровне модели, а не только
 * вёрстки (design `polish-estate-bank-panels` §2).
 *
 * [amount] — текст поля ввода, а не денежная величина: промежуточные состояния
 * («`,`, `-`, `0.`») обязаны быть представимы, разбор выполняется на границе
 * подтверждения. [parsedAmount] разбирает без `NumberFormat`/`Locale`: `trim()`,
 * запятая приводится к точке, затем `BigDecimal`; нечисловой текст даёт `null`.
 * Разобранная сумма нормализуется [MoneyMath.normalize] к scale 2.
 *
 * Поле суммы принимает целые гробли: [parsedWholeAmount] допускает только положительное
 * целое (дробная форма `0.01`/`400,50`, включая нулевую после нормализации, отсекается);
 * гейт целости — часть подтверждения, бизнес-правила баланса и лимита остаются движку
 * (решение заказчика 2026-12-19; дельта `game/bank-ui` «Проверка суммы ввода»).
 *
 * [term] — выбранный срок операции в месяцах; `null` — срок не выбран (по умолчанию).
 * Значение приходит из шагового контрола окна ([GUI]) и уже лежит в диапазоне
 * [BankOperation.MIN_TERM_MONTHS]/[MAX_TERM_MONTHS] (зажим делает [BankPanelComponent]);
 * [toIntent] повторно проверяет диапазон — защита контракта для не-UI вызывающих.
 * Гейт целости суммы и выбор срока независимы: подтверждение доступно, только когда
 * построен интент.
 *
 * @property operation выбранная операция; `null` — операция не выбрана (по умолчанию)
 * @property amount текст поля суммы как его ввёл игрок
 * @property term выбранный срок операции в месяцах; `null` — срок не выбран
 */
data class BankPanelState(
    val operation: BankOperationKind? = null,
    val amount: String = "",
    val term: Int? = null,
) {

    /** Разобранная и нормализованная сумма; `null` — текст не является числом. */
    val parsedAmount: BigDecimal?
        get() {
            val text = amount.trim().replace(COMMA, DOT)
            if (text.isEmpty()) {
                return null
            }
            return try {
                MoneyMath.normalize(BigDecimal(text))
            } catch (_: NumberFormatException) {
                null
            }
        }

    /**
     * Разобранная положительная целая сумма; `null` — сумма не разобрана, не
     * положительна или имеет дробную часть (`0.00`, `0.005`, `400,50`).
     */
    val parsedWholeAmount: BigDecimal?
        get() = parsedAmount
            ?.takeIf { it.signum() > 0 }
            ?.takeIf { it.stripTrailingZeros().scale() <= 0 }

    /** Подтверждение доступно, только когда построен интент операции. */
    val canConfirm: Boolean
        get() = toIntent() != null

    /**
     * Интент движка по текущему состоянию; `null` — операция не выбрана, срок не выбран
     * или вне 1..11, сумма не разобрана либо не положительное целое. Сумма передаётся
     * движку нормализованной к scale 2, срок — целым числом месяцев; бизнес-правила
     * баланса и лимита заёма остаются движку.
     */
    fun toIntent(): BankOperation? {
        val operation = operation ?: return null
        val term = term
            ?.takeIf { it in BankOperation.MIN_TERM_MONTHS..BankOperation.MAX_TERM_MONTHS }
            ?: return null
        val amount = parsedWholeAmount ?: return null
        return when (operation) {
            BankOperationKind.DEPOSIT -> BankOperation.OpenDeposit(amount, term)
            BankOperationKind.LOAN -> BankOperation.TakeLoan(amount, term)
        }
    }

    private companion object {
        /** Разделитель дробной части, принятый полем ввода. */
        const val COMMA: Char = ','

        /** Канонический разделитель дробной части [BigDecimal]. */
        const val DOT: Char = '.'
    }
}
