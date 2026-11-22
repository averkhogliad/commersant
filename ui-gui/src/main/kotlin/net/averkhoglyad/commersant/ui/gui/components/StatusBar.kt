package net.averkhoglyad.commersant.ui.gui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Верхняя панель состояния. Всегда видна (docs/1 §3).
 * Значения появятся, когда ядро отдаст модель партии.
 */
@Composable
fun StatusBar(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        StatusItem("ДАТА", "—")
        StatusItem("БАЛАНС", "—")
        StatusItem("ДОЛГИ", "—")
        StatusItem("ПРИБЫЛЬ", "—")
        StatusItem("ЗАМЕТНОСТЬ", "—")
        StatusItem("ВРЕМЯ", "—")
    }
}

@Composable
private fun StatusItem(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
