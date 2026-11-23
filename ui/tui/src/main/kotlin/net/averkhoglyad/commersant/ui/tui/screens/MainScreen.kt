package net.averkhoglyad.commersant.ui.tui.screens

import androidx.compose.runtime.Composable
import com.jakewharton.mosaic.ui.Text

/**
 * Каркас TUI-адаптера. Экраны разделов появятся на этапе v2 (ADR 0001).
 */
@Composable
fun CommersantTui() {
    Text(
        "КОММЕРСАНТЪ · TUI\n" +
            "Каркас. Экраны разделов появятся на этапе v2.",
    )
}
