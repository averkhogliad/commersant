package commersant.buildlogic

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class ForbiddenDependenciesTest {

    @Test
    fun `empty graph has no forbidden coordinates`() {
        assertEquals(emptyList(), forbiddenCoordinates(emptyList()))
    }

    @Test
    fun `skiko is forbidden`() {
        val skiko = DependencyCoordinate("org.jetbrains.skiko", "skiko-awt", "0.150.2")

        assertEquals(listOf(skiko), forbiddenCoordinates(listOf(skiko)))
    }

    @Test
    fun `compose ui is forbidden`() {
        val ui = DependencyCoordinate("org.jetbrains.compose.ui", "ui-desktop", "1.12.2")

        assertEquals(listOf(ui), forbiddenCoordinates(listOf(ui)))
    }

    @Test
    fun `compose foundation is forbidden`() {
        val foundation = DependencyCoordinate("org.jetbrains.compose.foundation", "foundation-desktop", "1.12.2")

        assertEquals(listOf(foundation), forbiddenCoordinates(listOf(foundation)))
    }

    @Test
    fun `only forbidden coordinates are returned`() {
        val runtime = DependencyCoordinate("org.jetbrains.compose.runtime", "runtime", "1.12.2")
        val skiko = DependencyCoordinate("org.jetbrains.skiko", "skiko-awt", "0.150.2")
        val material3 = DependencyCoordinate("org.jetbrains.compose.material3", "material3", "1.12.0-alpha03")

        assertEquals(listOf(skiko, material3), forbiddenCoordinates(listOf(runtime, skiko, material3)))
    }

    @Test
    fun `compose runtime is allowed`() {
        val runtime = DependencyCoordinate("org.jetbrains.compose.runtime", "runtime", "1.12.2")

        assertEquals(emptyList(), forbiddenCoordinates(listOf(runtime)))
    }

    @Test
    fun `compose annotation-internal is allowed`() {
        val annotation = DependencyCoordinate("org.jetbrains.compose.annotation-internal", "annotation", "1.12.2")

        assertEquals(emptyList(), forbiddenCoordinates(listOf(annotation)))
    }

    @Test
    fun `compose collection-internal is allowed`() {
        val collection = DependencyCoordinate("org.jetbrains.compose.collection-internal", "collection", "1.12.2")

        assertEquals(emptyList(), forbiddenCoordinates(listOf(collection)))
    }
}
