package com.example.teclado.settings

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.lifecycle.AndroidViewModel
import com.example.teclado.MyKeyboardService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class KeyboardSetupUiState(
    val isEnabled: Boolean = false,
    val isSelected: Boolean = false,
    val config: KeyboardConfig = KeyboardConfig(),
    val learnedWordsCount: Int = 0
)

class KeyboardSetupViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = KeyboardPreferences(application)
    private val _uiState = MutableStateFlow(KeyboardSetupUiState())
    val uiState: StateFlow<KeyboardSetupUiState> = _uiState.asStateFlow()

    init {
        refreshStatus()
    }

    fun refreshStatus() {
        val ctx = getApplication<Application>()
        val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        val targetComponent = ComponentName(ctx, MyKeyboardService::class.java)

        val enabled = imm?.enabledInputMethodList?.any {
            it.component == targetComponent || it.packageName == ctx.packageName
        } == true

        val defaultIme = Settings.Secure.getString(
            ctx.contentResolver,
            Settings.Secure.DEFAULT_INPUT_METHOD
        ).orEmpty()
        val selected = defaultIme == targetComponent.flattenToShortString() ||
            defaultIme == targetComponent.flattenToString() ||
            defaultIme.startsWith("${ctx.packageName}/")

        _uiState.update {
            it.copy(
                isEnabled = enabled,
                isSelected = selected,
                config = prefs.currentConfig(),
                learnedWordsCount = prefs.getUserWords().size
            )
        }
    }

    fun setAutocorrectEnabled(enabled: Boolean) {
        prefs.setAutocorrectEnabled(enabled)
        refreshStatus()
    }

    fun setSuggestionsEnabled(enabled: Boolean) {
        prefs.setSuggestionsEnabled(enabled)
        refreshStatus()
    }

    fun setAutoCapitalize(enabled: Boolean) {
        prefs.setAutoCapitalize(enabled)
        refreshStatus()
    }

    fun setDoubleSpacePeriod(enabled: Boolean) {
        prefs.setDoubleSpacePeriod(enabled)
        refreshStatus()
    }

    fun setKeyPreviewPopup(enabled: Boolean) {
        prefs.setKeyPreviewPopup(enabled)
        refreshStatus()
    }

    fun setHapticFeedback(enabled: Boolean) {
        prefs.setHapticFeedback(enabled)
        refreshStatus()
    }

    fun setThemeMode(mode: KeyboardThemeMode) {
        prefs.setThemeMode(mode)
        refreshStatus()
    }

    fun clearLearnedWords() {
        prefs.clearUserWords()
        refreshStatus()
    }

    override fun onCleared() {
        super.onCleared()
        prefs.release()
    }
}
