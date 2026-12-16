package com.example.teclado.settings

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class KeyboardThemeMode(val id: String, val label: String) {
    AUTO("auto", "Automático"),
    LIGHT("light", "Claro (iOS)"),
    DARK("dark", "Escuro (iOS)");

    companion object {
        fun fromId(id: String?): KeyboardThemeMode =
            entries.firstOrNull { it.id == id } ?: AUTO
    }
}

data class KeyboardConfig(
    val autocorrectEnabled: Boolean = true,
    val suggestionsEnabled: Boolean = true,
    val autoCapitalize: Boolean = true,
    val doubleSpacePeriod: Boolean = true,
    val hapticFeedback: Boolean = true,
    val keyPreviewPopup: Boolean = true,
    val themeMode: KeyboardThemeMode = KeyboardThemeMode.AUTO
)

class KeyboardPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _config = MutableStateFlow(readConfig())
    val config: StateFlow<KeyboardConfig> = _config.asStateFlow()

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        _config.value = readConfig()
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun currentConfig(): KeyboardConfig = _config.value

    fun setAutocorrectEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTOCORRECT, enabled).apply()
    }

    fun setSuggestionsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SUGGESTIONS, enabled).apply()
    }

    fun setAutoCapitalize(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_CAPS, enabled).apply()
    }

    fun setDoubleSpacePeriod(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DOUBLE_SPACE_PERIOD, enabled).apply()
    }

    fun setHapticFeedback(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HAPTIC, enabled).apply()
    }

    fun setKeyPreviewPopup(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_KEY_PREVIEW, enabled).apply()
    }

    fun setThemeMode(mode: KeyboardThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.id).apply()
    }

    fun getUserWords(): Set<String> =
        prefs.getStringSet(KEY_USER_WORDS, emptySet())?.toSet() ?: emptySet()

    fun addUserWord(word: String) {
        val clean = word.trim()
        if (clean.length < 2) return
        val updated = getUserWords().toMutableSet()
        updated.add(clean.lowercase())
        prefs.edit().putStringSet(KEY_USER_WORDS, updated).apply()
    }

    fun clearUserWords() {
        prefs.edit().remove(KEY_USER_WORDS).apply()
    }

    fun release() {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    private fun readConfig(): KeyboardConfig = KeyboardConfig(
        autocorrectEnabled = prefs.getBoolean(KEY_AUTOCORRECT, true),
        suggestionsEnabled = prefs.getBoolean(KEY_SUGGESTIONS, true),
        autoCapitalize = prefs.getBoolean(KEY_AUTO_CAPS, true),
        doubleSpacePeriod = prefs.getBoolean(KEY_DOUBLE_SPACE_PERIOD, true),
        hapticFeedback = prefs.getBoolean(KEY_HAPTIC, true),
        keyPreviewPopup = prefs.getBoolean(KEY_KEY_PREVIEW, true),
        themeMode = KeyboardThemeMode.fromId(prefs.getString(KEY_THEME_MODE, KeyboardThemeMode.AUTO.id))
    )

    companion object {
        private const val PREFS_NAME = "teclado_br_prefs"
        private const val KEY_AUTOCORRECT = "autocorrect_enabled"
        private const val KEY_SUGGESTIONS = "suggestions_enabled"
        private const val KEY_AUTO_CAPS = "auto_capitalize"
        private const val KEY_DOUBLE_SPACE_PERIOD = "double_space_period"
        private const val KEY_HAPTIC = "haptic_feedback"
        private const val KEY_KEY_PREVIEW = "key_preview_popup"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_USER_WORDS = "user_custom_words"
    }
}
