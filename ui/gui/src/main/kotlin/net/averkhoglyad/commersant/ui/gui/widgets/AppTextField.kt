package net.averkhoglyad.commersant.ui.gui.widgets

import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import net.averkhoglyad.commersant.ui.gui.theme.CommersantNumber
import net.averkhoglyad.commersant.ui.gui.theme.commersantPalette

/**
 * Однострочное текстовое поле с общей темой вёрстки: моноширинный стиль цифр
 * ([CommersantNumber.medium]), фон `bg0`, курсор и граница фокуса — акцент,
 * граница покоя — `borderStrong`.
 *
 * Контрол — хром адаптера; правила значения живут у вызывающего: числовой фильтр
 * ([digitsOnly]) и гейт подтверждения применяются в [onValueChange] до поднятия
 * значения в состояние.
 *
 * @param value показываемый текст
 * @param onValueChange правка текста как есть; фильтрация и разбор — у вызывающего
 */
@Composable
internal fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = commersantPalette()
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = CommersantNumber.medium,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = p.bg0,
            unfocusedContainerColor = p.bg0,
            focusedTextColor = p.fg,
            unfocusedTextColor = p.fg,
            cursorColor = p.accent,
            focusedBorderColor = p.accent,
            unfocusedBorderColor = p.borderStrong,
        ),
        modifier = modifier,
    )
}
