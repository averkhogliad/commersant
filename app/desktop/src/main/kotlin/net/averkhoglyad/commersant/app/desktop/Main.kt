package net.averkhoglyad.commersant.app.desktop

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.extensions.compose.lifecycle.LifecycleController
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference
import javax.swing.SwingUtilities
import net.averkhoglyad.commersant.ui.gui.screens.CommersantApp
import net.averkhoglyad.commersant.ui.gui.startup.RootComponent

/**
 * Точка входа GUI: root-компонент запуска ведёт стек
 * «Меню → Новая игра → Партия» (change `add-gui-layout`).
 */
fun main() {
    val lifecycle = LifecycleRegistry()

    // Root-компонент (Decompose) создаётся вне Compose на UI-потоке.
    val exitApp = AtomicReference<() -> Unit> { }
    val root = runOnUiThread {
        RootComponent(
            componentContext = DefaultComponentContext(lifecycle = lifecycle),
            exitApplication = { exitApp.get().invoke() },
        )
    }

    application {
        val windowState = rememberWindowState(width = 1280.dp, height = 800.dp)

        // Замыкание закрывания окна подставляется внутрь root-компонента из scope приложения.
        exitApp.set { exitApplication() }

        LifecycleController(lifecycleRegistry = lifecycle, windowState = windowState)

        Window(
            onCloseRequest = ::exitApplication,
            state = windowState,
            title = "Коммерсантъ",
        ) {
            CommersantApp(root)
        }
    }
}

/** Root-компонент Decompose обязан создаваться на UI-потоке. */
private fun <T> runOnUiThread(block: () -> T): T {
    if (SwingUtilities.isEventDispatchThread()) {
        return block()
    }
    val result = AtomicReference<Result<T>?>(null)
    val latch = CountDownLatch(1)
    SwingUtilities.invokeLater {
        result.set(runCatching(block))
        latch.countDown()
    }
    latch.await()
    return result.get()!!.getOrThrow()
}
