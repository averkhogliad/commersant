package net.averkhoglyad.commersant.ui.shared.startup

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
 * Состояние банковской панели партии: открытый шаг операции и текст суммы.
 *
 * [operation] — единственное кодирование шага: `null` — операция не выбрана, поле суммы
 * и подтверждение недоступны; значение — открытый шаг выбранной операции. Явный `null`
 * фиксирует требование «поле только после выбора операции» на уровне модели, а не только
 * вёрстки (design `polish-estate-bank-panels` §2).
 *
 * Поле суммы — текст поля ввода, а не денежная величина: промежуточные состояния
 * («`,`, `-`, `0.`») обязаны быть представимы, разбор выполняется на границе
 * подтверждения. [parsedAmount] разбирает без `NumberFormat`/`Locale`: `trim()`,
 * запятая приводится к точке, затем `BigDecimal`; нечисловой текст даёт `null`.
 * Разобранная сумма нормализуется [MoneyMath.normalize] к scale 2, поэтому `0.001`
 * даёт `0.00`. [canConfirm] выводится из [toIntent]: подтверждение доступно только при
 * выбранной операции и разобранной положительной сумме
 * (design `add-bank-mechanics-ui` §2; delta `game/bank-ui` «Проверка суммы ввода»).
 *
 * @property operation выбранная операция; `null` — операция не выбрана (по умолчанию)
 * @property amount текст поля суммы как его ввёл игрок
 */
data class BankPanelState(
    val operation: BankOperationKind? = null,
    val amount: String = "",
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

    /** Подтверждение доступно, только когда построен интент операции. */
    val canConfirm: Boolean
        get() = toIntent() != null

    /**
     * Интент движка по текущему состоянию; `null` — операция не выбрана или сумма не
     * разобрана либо не положительна. Сумма передаётся движку нормализованной к scale 2;
     * бизнес-правила баланса и лимита заёма остаются движку.
     */
    fun toIntent(): BankOperation? {
        val operation = operation ?: return null
        val amount = parsedAmount?.takeIf { it.signum() > 0 } ?: return null
        return when (operation) {
            BankOperationKind.DEPOSIT -> BankOperation.OpenDeposit(amount)
            BankOperationKind.LOAN -> BankOperation.TakeLoan(amount)
        }
    }

    private companion object {
        /** Разделитель дробной части, принятый полем ввода. */
        const val COMMA: Char = ','

        /** Канонический разделитель дробной части [BigDecimal]. */
        const val DOT: Char = '.'
    }
}
