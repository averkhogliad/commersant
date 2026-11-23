package net.averkhoglyad.commersant.core.ports.random

import kotlin.random.Random

/**
 * Публикуемая прод-реализация [RandomSource] поверх генератора с параметром `seed`.
 *
 * Выбор генератора (LCG против современного) — открытый вопрос B3.5; сид выбирает точка
 * сборки, поэтому замена реализации не затрагивает операцию стартовой инициализации.
 * Два источника с одинаковым `seed` дают одинаковые последовательности.
 * Источник: `docs/2_decision_log.md` B3.5; design `add-game-startup` §3.
 */
class SeededRandomSource(seed: Long) : RandomSource {

    private val random: Random = Random(seed)

    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int =
        random.nextInt(fromInclusive, untilExclusive)

    override fun nextDouble(): Double = random.nextDouble()
}
