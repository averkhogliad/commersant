package net.averkhoglyad.commersant.core.domain.session

import java.math.BigDecimal

/**
 * Снимок имущества партии после стартовой инициализации.
 *
 * Уровни авто и дома — целые величины в диапазоне `[1..7]`; стоимости — денежные
 * `BigDecimal` со scale 2 (`MoneyMath.MONEY_SCALE`). Запасы нефти (`[150..299]`) и земли
 * (`[50..99]`) — не-денежные величины `Double`, в `BigDecimal` не переводятся
 * (`openspec/changes/add-estate-state/specs/game/estate/spec.md`).
 *
 * Имущество — самостоятельное поле сессии [GameSession.estate]; паспорт и финансы игрока
 * остаются в [Player]. Сама модель геймплеем не меняется: состояние фиксируется на старте
 * этой версии изменения.
 *
 * Источник: `docs/original/2 §3.1.1`, §10; критерии AC-S3..S9.
 */
data class Estate(
    /** Уровень авто, `[1..7]`. */
    val carLevel: Int,
    /** Стоимость авто по таблице уровней, денежная величина scale 2. */
    val carValue: BigDecimal,
    /** Уровень дома, `[1..7]`. */
    val houseLevel: Int,
    /** Стоимость дома по таблице уровней, денежная величина scale 2. */
    val houseValue: BigDecimal,
    /** Запас нефти, `[150..299]`; не-денежная величина. */
    val oil: Double,
    /** Запас земли, `[50..99]`; не-денежная величина. */
    val land: Double,
)
