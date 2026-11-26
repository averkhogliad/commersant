package net.averkhoglyad.commersant.core.domain.event

/**
 * Вид месячного начисления.
 *
 * Заглушка `MonthClose` использует все три вида; enum расширяется с возвратом формул §9.
 */
enum class TaxKind {

    /** Подоходный налог. */
    INCOME,

    /** Счёт за дом. */
    HOUSE,

    /** Счёт за землю. */
    LAND,
}
