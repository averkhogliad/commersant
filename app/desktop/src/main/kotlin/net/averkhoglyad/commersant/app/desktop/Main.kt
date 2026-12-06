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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import net.averkhoglyad.commersant.ui.gui.screens.CommersantApp
import net.averkhoglyad.commersant.ui.shared.party.RootComponent

/**
 * Точка входа GUI: root-компонент запуска ведёт стек
 * «Меню → Новая игра → Партия» (change `add-gui-layout`).
 *
 * Scope движка подаётся точкой сборки явно (design `refactor-party-machinery` §D4):
 * эквивалент прежнего дефолта компонента — `SupervisorJob` на диспетчере UI-потока.
 */
fun main() {
    val lifecycle = LifecycleRegistry()

    // Root-компонент (Decompose) создаётся вне Compose на UI-потоке.
    lateinit var exitApp: () -> Unit
    val root = runOnUiThread {
        RootComponent(
            componentContext = DefaultComponentContext(lifecycle = lifecycle),
            exitApplication = { exitApp() },
            engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main),
        )
    }

    application {
        val windowState = rememberWindowState(width = 1280.dp, height = 800.dp)

        // Замыкание закрывания окна подставляется внутрь root-компонента из scope приложения.
        exitApp = { exitApplication() }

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
