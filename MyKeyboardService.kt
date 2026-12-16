package com.example.teclado

import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import com.example.MainActivity
import com.example.teclado.autocorrect.PtBrAutocorrectEngine
import com.example.teclado.settings.KeyboardPreferences
import com.example.teclado.ui.IosKeyboardView
import com.example.teclado.ui.KeyboardActionListener
import com.example.teclado.ui.KeyboardPage
import com.example.teclado.ui.ShiftState

/**
 * Brazilian Portuguese (pt-BR) InputMethodService with iOS-inspired layout,
 * zero-lag composing-text autocorrection, QuickType predictions, and trackpad spacebar.
 */
class MyKeyboardService : InputMethodService(), KeyboardActionListener {

    private lateinit var prefs: KeyboardPreferences
    private val autocorrectEngine = PtBrAutocorrectEngine()
    private var keyboardView: IosKeyboardView? = null

    private val composingWord = StringBuilder()
    private var lastCommittedWord: String? = null

    private var shiftState: ShiftState = ShiftState.OFF
    private var lastShiftTapTime: Long = 0L
    private var lastSpaceTapTime: Long = 0L
    private var expectedSelectionPos: Int = -1
    private var pendingSentenceEnd: Boolean = false
    private var justEndedSentence: Boolean = false

    private var currentAutoCorrection: String? = null
    private var lastUndoRecord: UndoAutoCorrectRecord? = null

    private data class UndoAutoCorrectRecord(
        val originalWord: String,
        val correctedWithSuffix: String
    )

    override fun onCreate() {
        super.onCreate()
        prefs = KeyboardPreferences(this)
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateInputView(): View {
        val view = IosKeyboardView(this, this)
        view.applyConfig(prefs.currentConfig(), canSwitchIme())
        keyboardView = view
        refreshSuggestionsAndCaps()
        return view
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        composingWord.clear()
        currentAutoCorrection = null
        lastUndoRecord = null
        lastCommittedWord = null
        pendingSentenceEnd = false
        justEndedSentence = false
        expectedSelectionPos = info?.initialSelStart ?: -1

        val view = keyboardView ?: return
        view.applyConfig(prefs.currentConfig(), canSwitchIme())
        view.showPage(KeyboardPage.LETTERS)
        view.updateImeAction(resolvePrimaryImeAction(info))
        refreshSuggestionsAndCaps()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        if (composingWord.isNotEmpty()) {
            currentInputConnection?.finishComposingText()
            composingWord.clear()
        }
        keyboardView?.dismissPopups()
        lastUndoRecord = null
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        super.onUpdateSelection(
            oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd
        )

        // Detect external cursor jump (user tapped elsewhere in the text field)
        val isExternalMove = newSelStart != expectedSelectionPos &&
            absDiff(oldSelStart, newSelStart) > 1 &&
            candidatesStart == -1 &&
            candidatesEnd == -1

        if (isExternalMove) {
            if (composingWord.isNotEmpty()) {
                composingWord.clear()
                currentAutoCorrection = null
            }
            lastUndoRecord = null
            pendingSentenceEnd = false
            justEndedSentence = false
            refreshSuggestionsAndCaps()
        }
        expectedSelectionPos = newSelStart
    }

    override fun onDestroy() {
        super.onDestroy()
        prefs.release()
    }

    override fun onCommitChar(text: String) {
        val ic = currentInputConnection ?: return
        lastUndoRecord = null

        val allowComposing = !isSensitiveOrNumericField()
        val isWordChar = text.length == 1 && (text[0].isLetter() || text[0] == '\'')
        val isWordBoundaryPunctuation = text in listOf(".", ",", "!", "?", ";", ":", ")", "\"", "\n")

        if (allowComposing && isWordChar) {
            pendingSentenceEnd = false
            justEndedSentence = false
            composingWord.append(text)
            ic.setComposingText(composingWord.toString(), 1)
            expectedSelectionPos = (expectedSelectionPos.takeIf { it >= 0 } ?: 0) + text.length
        } else if (isWordBoundaryPunctuation) {
            pendingSentenceEnd = text in listOf(".", "!", "?")
            justEndedSentence = text == "\n"
            commitComposingWithAutocorrect(suffix = text)
        } else {
            pendingSentenceEnd = false
            justEndedSentence = false
            if (composingWord.isNotEmpty()) {
                ic.finishComposingText()
                lastCommittedWord = composingWord.toString()
                composingWord.clear()
            }
            ic.commitText(text, 1)
            expectedSelectionPos = -1
        }

        if (shiftState == ShiftState.SINGLE && text.any { it.isLetter() }) {
            shiftState = ShiftState.OFF
            keyboardView?.updateShiftState(shiftState)
        }

        refreshSuggestionsAndCaps()
    }

    override fun onSpaceTap() {
        val ic = currentInputConnection ?: return
        val cfg = prefs.currentConfig()
        val now = SystemClock.uptimeMillis()

        // Double-space -> ". " when no word is currently composing
        if (cfg.doubleSpacePeriod && composingWord.isEmpty() && now - lastSpaceTapTime < 350L) {
            val before = ic.getTextBeforeCursor(3, 0)?.toString().orEmpty()
            if (before.endsWith(" ") && before.length >= 2 && before[before.length - 2].isLetterOrDigit()) {
                ic.deleteSurroundingText(1, 0)
                ic.commitText(". ", 1)
                justEndedSentence = true
                lastSpaceTapTime = 0L
                lastUndoRecord = null
                refreshSuggestionsAndCaps()
                return
            }
        }
        lastSpaceTapTime = now

        // Preserve sentence-end state if space immediately follows '.', '!', or '?'
        val beforeSpace = ic.getTextBeforeCursor(3, 0)?.toString().orEmpty()
        val lastNonSpace = beforeSpace.trimEnd().lastOrNull()
        justEndedSentence = composingWord.isEmpty() &&
            (pendingSentenceEnd || (lastNonSpace != null && lastNonSpace in charArrayOf('.', '!', '?')))
        pendingSentenceEnd = false

        commitComposingWithAutocorrect(suffix = " ")
        refreshSuggestionsAndCaps()
    }

    override fun onDeletePress() {
        val ic = currentInputConnection ?: return
        justEndedSentence = false

        // Undo most recent autocorrect if user immediately taps Backspace
        val undo = lastUndoRecord
        if (undo != null && composingWord.isEmpty()) {
            val before = ic.getTextBeforeCursor(undo.correctedWithSuffix.length, 0)?.toString()
            if (before == undo.correctedWithSuffix) {
                ic.beginBatchEdit()
                ic.deleteSurroundingText(undo.correctedWithSuffix.length, 0)
                composingWord.clear()
                composingWord.append(undo.originalWord)
                ic.setComposingText(undo.originalWord, 1)
                ic.endBatchEdit()
                prefs.addUserWord(undo.originalWord)
                lastUndoRecord = null
                refreshSuggestionsAndCaps()
                return
            }
            lastUndoRecord = null
        }

        deleteOneStep()
        refreshSuggestionsAndCaps()
    }

    override fun onDeleteRepeatTick() {
        lastUndoRecord = null
        justEndedSentence = false
        deleteOneStep()
        refreshSuggestionsAndCaps()
    }

    override fun onShiftTap() {
        val now = SystemClock.uptimeMillis()
        shiftState = when (shiftState) {
            ShiftState.OFF -> ShiftState.SINGLE
            ShiftState.SINGLE -> if (now - lastShiftTapTime < 320L) ShiftState.CAPS_LOCK else ShiftState.OFF
            ShiftState.CAPS_LOCK -> ShiftState.OFF
        }
        lastShiftTapTime = now
        keyboardView?.updateShiftState(shiftState)
    }

    override fun onMoveCursor(direction: Int) {
        justEndedSentence = false
        if (composingWord.isNotEmpty()) {
            currentInputConnection?.finishComposingText()
            composingWord.clear()
            currentAutoCorrection = null
        }
        val keyCode = if (direction < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        sendDownUpKeyEvents(keyCode)
        refreshSuggestionsAndCaps()
    }

    override fun onEnterTap() {
        val ic = currentInputConnection ?: return
        lastUndoRecord = null

        val info = currentInputEditorInfo
        val action = resolvePrimaryImeAction(info)
        if (action != EditorInfo.IME_ACTION_NONE) {
            justEndedSentence = false
            commitComposingWithAutocorrect(suffix = "")
            ic.performEditorAction(action)
        } else {
            justEndedSentence = true
            commitComposingWithAutocorrect(suffix = "\n")
        }
        refreshSuggestionsAndCaps()
    }

    override fun onSuggestionTap(suggestion: String, index: Int) {
        val ic = currentInputConnection ?: return
        lastUndoRecord = null
        justEndedSentence = false

        val isQuotedOverride = suggestion.startsWith("\"") && suggestion.endsWith("\"") && suggestion.length >= 2
        val chosen = if (isQuotedOverride) suggestion.substring(1, suggestion.length - 1) else suggestion

        if (isQuotedOverride) {
            prefs.addUserWord(chosen)
        }

        ic.beginBatchEdit()
        if (composingWord.isNotEmpty()) {
            ic.commitText("$chosen ", 1)
            composingWord.clear()
        } else {
            ic.commitText("$chosen ", 1)
        }
        ic.endBatchEdit()

        lastCommittedWord = chosen
        currentAutoCorrection = null
        expectedSelectionPos = -1

        if (shiftState == ShiftState.SINGLE) {
            shiftState = ShiftState.OFF
            keyboardView?.updateShiftState(shiftState)
        }
        refreshSuggestionsAndCaps()
    }

    override fun onSwitchImeTap() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (!switchToNextInputMethod(false)) {
                showPicker()
            }
        } else {
            showPicker()
        }
    }

    override fun onOpenSettingsTap() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
    }

    private fun commitComposingWithAutocorrect(suffix: String) {
        val ic = currentInputConnection ?: return
        val cfg = prefs.currentConfig()

        if (composingWord.isEmpty()) {
            if (suffix.isNotEmpty()) {
                ic.commitText(suffix, 1)
            }
            expectedSelectionPos = -1
            return
        }

        val rawWord = composingWord.toString()
        val correction = currentAutoCorrection
        val shouldReplace = cfg.autocorrectEnabled &&
            !isSensitiveOrNumericField() &&
            !correction.isNullOrEmpty() &&
            correction != rawWord

        val finalWord = if (shouldReplace) correction!! else rawWord

        ic.beginBatchEdit()
        ic.commitText(finalWord + suffix, 1)
        ic.endBatchEdit()

        if (shouldReplace) {
            lastUndoRecord = UndoAutoCorrectRecord(
                originalWord = rawWord,
                correctedWithSuffix = finalWord + suffix
            )
        }

        lastCommittedWord = finalWord
        composingWord.clear()
        currentAutoCorrection = null
        expectedSelectionPos = -1
    }

    private fun deleteOneStep() {
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
            composingWord.clear()
            return
        }

        if (composingWord.isNotEmpty()) {
            composingWord.deleteCharAt(composingWord.length - 1)
            if (composingWord.isNotEmpty()) {
                ic.setComposingText(composingWord.toString(), 1)
            } else {
                ic.commitText("", 1)
            }
            expectedSelectionPos = -1
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            ic.deleteSurroundingTextInCodePoints(1, 0)
        } else {
            ic.deleteSurroundingText(1, 0)
        }
        expectedSelectionPos = -1
    }

    private fun refreshSuggestionsAndCaps() {
        val ic = currentInputConnection
        val cfg = prefs.currentConfig()
        val activeWord = composingWord.toString()

        if (activeWord.isNotEmpty() && !isSensitiveOrNumericField()) {
            val result = autocorrectEngine.analyzeCurrentWord(
                currentWord = activeWord,
                userWords = prefs.getUserWords(),
                autocorrectEnabled = cfg.autocorrectEnabled
            )
            currentAutoCorrection = result.autoCorrection
            keyboardView?.updateSuggestions(
                suggestions = result.suggestions,
                hasAutoCorrection = result.autoCorrection != null
            )
        } else {
            currentAutoCorrection = null
            if (isSensitiveOrNumericField()) {
                keyboardView?.updateSuggestions(emptyList(), hasAutoCorrection = false)
            } else {
                val prev = lastCommittedWord ?: extractPreviousWordFromIc()
                val nextPredictions = autocorrectEngine.predictNextWords(prev)
                keyboardView?.updateSuggestions(
                    suggestions = nextPredictions,
                    hasAutoCorrection = false
                )
            }
        }

        // Auto-capitalize at start of field, after newline, or after '.', '!', '?'
        if (cfg.autoCapitalize && shiftState != ShiftState.CAPS_LOCK && activeWord.isEmpty() && !isSensitiveOrNumericField()) {
            val shouldCap = computeShouldAutoCapitalize(ic)
            val targetShift = if (shouldCap) ShiftState.SINGLE else ShiftState.OFF
            if (shiftState != targetShift) {
                shiftState = targetShift
                keyboardView?.updateShiftState(shiftState)
            }
        }
    }

    private fun computeShouldAutoCapitalize(ic: android.view.inputmethod.InputConnection?): Boolean {
        if (ic == null) return true
        val inputType = currentInputEditorInfo?.inputType ?: InputType.TYPE_CLASS_TEXT
        val capMask = inputType or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        if (ic.getCursorCapsMode(capMask) != 0) {
            return true
        }
        if (justEndedSentence) {
            return true
        }
        val before = ic.getTextBeforeCursor(24, 0)?.toString() ?: return true
        if (before.isEmpty()) return true
        if (before.endsWith("\n")) return true
        val trimmed = before.trimEnd(' ')
        if (trimmed.isEmpty()) return true
        // Require at least one space after '.', '!', '?' (or immediately after newline)
        val hasTrailingSpace = before.length > trimmed.length
        return hasTrailingSpace && trimmed.last() in charArrayOf('.', '!', '?')
    }

    private fun extractPreviousWordFromIc(): String? {
        val ic = currentInputConnection ?: return null
        val before = ic.getTextBeforeCursor(40, 0)?.toString()?.trimEnd() ?: return null
        if (before.isEmpty()) return null
        val lastSpace = before.lastIndexOfAny(charArrayOf(' ', '\n', '\t'))
        return if (lastSpace >= 0) before.substring(lastSpace + 1) else before
    }

    private fun resolvePrimaryImeAction(info: EditorInfo?): Int {
        if (info == null) return EditorInfo.IME_ACTION_NONE
        if ((info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) {
            return EditorInfo.IME_ACTION_NONE
        }
        val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
        return if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            action
        } else {
            EditorInfo.IME_ACTION_NONE
        }
    }

    private fun isSensitiveOrNumericField(): Boolean {
        val inputType = currentInputEditorInfo?.inputType ?: return false
        val klass = inputType and InputType.TYPE_MASK_CLASS
        if (klass == InputType.TYPE_CLASS_NUMBER || klass == InputType.TYPE_CLASS_PHONE) {
            return true
        }
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
            variation == InputType.TYPE_TEXT_VARIATION_URI
    }

    private fun canSwitchIme(): Boolean {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager ?: return false
        return imm.enabledInputMethodList.size > 1
    }

    private fun showPicker() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showInputMethodPicker()
    }

    private fun absDiff(a: Int, b: Int): Int = if (a > b) a - b else b - a
}
