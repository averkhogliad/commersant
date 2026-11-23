package commersant.buildlogic

/**
 * Координата модуля из разрешённого графа зависимостей.
 */
data class DependencyCoordinate(
    val group: String,
    val name: String,
    val version: String?,
) {
    override fun toString(): String = listOfNotNull(group, name, version).joinToString(":")
}

/**
 * Группы, которые недопустимы в терминальном приложении: графический стек Compose UI
 * и его нативная часть Skiko (см. ADR 0005, решение об изоляции терминального адаптера).
 *
 * `org.jetbrains.compose.runtime`, `annotation-internal` и `collection-internal` не
 * запрещены: их тянет Mosaic, графикой они не являются.
 */
private val FORBIDDEN_GROUPS = listOf(
    "org.jetbrains.skiko",
    "org.jetbrains.compose.ui",
    "org.jetbrains.compose.foundation",
    "org.jetbrains.compose.material3",
    "org.jetbrains.compose.desktop",
    "org.jetbrains.compose.components",
    "org.jetbrains.compose.animation",
)

/**
 * Возвращает координаты, попавшие в запрещённый для терминального приложения графический стек.
 * Пустой результат означает, что графики в графе нет.
 */
fun forbiddenCoordinates(coordinates: List<DependencyCoordinate>): List<DependencyCoordinate> =
    coordinates.filter { coordinate -> coordinate.group in FORBIDDEN_GROUPS }
