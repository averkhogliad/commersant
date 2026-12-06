package net.averkhoglyad.commersant.ui.shared.party

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import net.averkhoglyad.commersant.core.domain.session.PlayerName
import net.averkhoglyad.commersant.ui.shared.content.PlayerNameDefaults

/**
 * Состояние диалога ввода имени.
 *
 * [isConfirmEnabled] выражает блокировку пустого подтверждения: пустое имя не запускает
 * инициализацию партии.
 */
data class NameInputState(
    val value: String,
) {
    val isConfirmEnabled: Boolean
        get() = PlayerName.isValid(value)
}

/**
 * Компонент ввода имени: поле с префиллом «Игрок», правка до [PlayerName.MAX_LENGTH]
 * символов и подтверждение.
 *
 * Источник: `docs/original/2 §10.1`; spec `game/startup` — «State ввода имени».
 */
class NameInputComponent(
    private val onConfirm: (String) -> Unit,
) {

    private val _state = MutableStateFlow(NameInputState(value = PlayerNameDefaults.DEFAULT))

    val state: StateFlow<NameInputState> = _state.asStateFlow()

    fun onNameChange(value: String) {
        _state.value = NameInputState(value = value.take(PlayerName.MAX_LENGTH))
    }

    fun onConfirm() {
        val name = _state.value.value
        if (PlayerName.isValid(name)) {
            onConfirm(name)
        }
    }
}
