package net.averkhoglyad.comersant.gui.util

import javafx.event.Event
import javafx.stage.Window
import javafx.stage.WindowEvent

fun Window.consumeCloseRequest(op: () -> Unit) {
    setOnCloseRequest {
        it.consume()
        op()
    }
}

fun Window.requestClose() {
    Event.fireEvent(this, WindowEvent(this, WindowEvent.WINDOW_CLOSE_REQUEST))
}
