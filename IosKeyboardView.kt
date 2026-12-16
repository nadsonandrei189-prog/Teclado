package com.example.teclado.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.teclado.settings.KeyboardConfig
import kotlin.math.abs

interface KeyboardActionListener {
    fun onCommitChar(text: String)
    fun onDeletePress()
    fun onDeleteRepeatTick()
    fun onShiftTap()
    fun onSpaceTap()
    fun onMoveCursor(direction: Int)
    fun onEnterTap()
    fun onSuggestionTap(suggestion: String, index: Int)
    fun onSwitchImeTap()
    fun onOpenSettingsTap()
}

/**
 * High-efficiency iOS-inspired keyboard View hierarchy.
 * Reuses key TextViews across Shift toggles and avoids redundant view inflation.
 */
@SuppressLint("ViewConstructor")
class IosKeyboardView(
    context: Context,
    private val listener: KeyboardActionListener
) : LinearLayout(context) {

    private val handler = Handler(Looper.getMainLooper())
    private val popupController = KeyPopupController(context)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var config: KeyboardConfig = KeyboardConfig()
    private var palette: IosKeyboardPalette = IosKeyboardTheme.Light
    private var currentPage: KeyboardPage = KeyboardPage.LETTERS
    private var shiftState: ShiftState = ShiftState.OFF
    private var imeAction: Int = EditorInfo.IME_ACTION_NONE
    private var supportsImeSwitch: Boolean = true

    private val suggestionContainer: LinearLayout
    private val suggestionSlots = ArrayList<TextView>(3)
    private val bodyContainer: FrameLayout
    private val keysContainer: LinearLayout
    private val emojiContainer: LinearLayout
    private val emojiGrid: GridLayout
    private val emojiCategoryTabs = ArrayList<TextView>()
    private var activeEmojiCategoryIndex = 0

    // Cached references for fast in-place updates (no view rebuild on Shift!)
    private val letterKeyViews = ArrayList<Pair<String, TextView>>(26)
    private var shiftKeyView: TextView? = null
    private var enterKeyView: TextView? = null
    private var bottomPaddingPx: Int = 0

    private var resolvedIsDark: Boolean? = null

    init {
        orientation = VERTICAL
        clipChildren = false
        clipToPadding = false

        // Top QuickType suggestion bar (44dp height for crisp legibility)
        suggestionContainer = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(44))
            setPadding(dp(6), dp(5), dp(6), dp(5))
        }
        addView(suggestionContainer)

        bodyContainer = FrameLayout(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            clipChildren = false
            clipToPadding = false
        }
        addView(bodyContainer)

        keysContainer = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
            setPadding(dp(3), dp(6), dp(3), dp(6))
            clipChildren = false
            clipToPadding = false
        }
        bodyContainer.addView(keysContainer)

        emojiGrid = GridLayout(context).apply {
            columnCount = 8
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }
        emojiContainer = buildEmojiPanel()
        emojiContainer.visibility = View.GONE
        bodyContainer.addView(emojiContainer)

        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.displayCutout()
            )
            bottomPaddingPx = bars.bottom
            applyContainerPadding()
            insets
        }

        palette = IosKeyboardTheme.resolve(context, config.themeMode)
        resolvedIsDark = palette.isDark
        buildSuggestionBar()
        rebuildKeyPages()
    }

    fun applyConfig(newConfig: KeyboardConfig, canSwitchIme: Boolean) {
        val nextPalette = IosKeyboardTheme.resolve(context, newConfig.themeMode)
        val paletteChanged = resolvedIsDark != nextPalette.isDark
        val suggestionsVisChanged = newConfig.suggestionsEnabled != config.suggestionsEnabled

        config = newConfig
        supportsImeSwitch = canSwitchIme
        palette = nextPalette
        resolvedIsDark = nextPalette.isDark

        setBackgroundColor(palette.trayBackground)
        suggestionContainer.visibility = if (config.suggestionsEnabled) View.VISIBLE else View.GONE

        if (paletteChanged || suggestionsVisChanged || keysContainer.childCount == 0 || suggestionSlots.isEmpty()) {
            buildSuggestionBar()
            rebuildKeyPages()
            styleEmojiPanel()
        }
        applyContainerPadding()
    }

    fun updateShiftState(newState: ShiftState) {
        if (shiftState == newState) return
        shiftState = newState
        updateLetterCapsInPlace()
        updateShiftKeyVisual()
    }

    fun updateImeAction(action: Int) {
        imeAction = action
        updateEnterKeyVisual()
    }

    fun updateSuggestions(suggestions: List<String>, hasAutoCorrection: Boolean) {
        if (!config.suggestionsEnabled) return
        for (i in 0 until 3) {
            val tv = suggestionSlots.getOrNull(i) ?: continue
            val text = suggestions.getOrNull(i)
            if (text.isNullOrEmpty()) {
                tv.text = ""
                tv.background = null
                tv.isEnabled = false
            } else {
                tv.text = text
                tv.isEnabled = true
                val isHighlighted = i == 1 && hasAutoCorrection
                if (isHighlighted) {
                    tv.background = IosKeyboardTheme.createPillDrawable(
                        palette.suggestionHighlightBg,
                        dp(7).toFloat()
                    )
                    tv.setTextColor(palette.suggestionHighlightText)
                    tv.typeface = Typeface.DEFAULT_BOLD
                } else {
                    tv.background = null
                    tv.setTextColor(palette.suggestionText)
                    tv.typeface = Typeface.DEFAULT
                }
            }
        }
    }

    fun showPage(page: KeyboardPage) {
        if (currentPage == page) return
        popupController.dismissAll()
        currentPage = page
        if (page == KeyboardPage.EMOJI) {
            keysContainer.visibility = View.GONE
            emojiContainer.visibility = View.VISIBLE
            populateEmojiGrid(activeEmojiCategoryIndex)
        } else {
            emojiContainer.visibility = View.GONE
            keysContainer.visibility = View.VISIBLE
            rebuildKeyPages()
        }
    }

    fun currentPage(): KeyboardPage = currentPage

    fun dismissPopups() {
        popupController.dismissAll()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        handler.removeCallbacksAndMessages(null)
        popupController.dismissAll()
    }

    private fun applyContainerPadding() {
        setPadding(0, 0, 0, bottomPaddingPx)
    }

    private fun buildSuggestionBar() {
        suggestionContainer.removeAllViews()
        suggestionSlots.clear()
        suggestionContainer.setBackgroundColor(palette.suggestionBarBackground)

        for (i in 0 until 3) {
            val slot = TextView(context).apply {
                gravity = Gravity.CENTER
                textSize = 15f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                includeFontPadding = false
                setPadding(dp(8), dp(4), dp(8), dp(4))
                setTextColor(palette.suggestionText)
                setOnClickListener {
                    val label = text?.toString().orEmpty()
                    if (label.isNotEmpty()) {
                        performTapHaptic(this)
                        listener.onSuggestionTap(label, i)
                    }
                }
            }
            suggestionSlots.add(slot)
            suggestionContainer.addView(
                slot,
                LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
            )

            if (i < 2) {
                val divider = View(context).apply {
                    setBackgroundColor(palette.suggestionDivider)
                }
                suggestionContainer.addView(
                    divider,
                    LayoutParams(dp(1), dp(18)).apply {
                        gravity = Gravity.CENTER_VERTICAL
                    }
                )
            }
        }
    }

    private fun rebuildKeyPages() {
        keysContainer.removeAllViews()
        letterKeyViews.clear()
        shiftKeyView = null
        enterKeyView = null

        keysContainer.setBackgroundColor(palette.trayBackground)

        when (currentPage) {
            KeyboardPage.LETTERS -> buildLetterLayout()
            KeyboardPage.SYMBOLS -> buildSymbolLayout(isExtended = false)
            KeyboardPage.EXTENDED_SYMBOLS -> buildSymbolLayout(isExtended = true)
            KeyboardPage.EMOJI -> buildLetterLayout()
        }
    }

    private fun buildLetterLayout() {
        val rows = KeyboardLayouts.letterRows

        // Row 1: q w e r t y u i o p
        keysContainer.addView(createRow().apply {
            rows[0].forEach { key ->
                addView(createCharKey(key, isLetter = true), keyLayoutParams(1f))
            }
        }, rowLayoutParams())

        // Row 2: [0.5 spacer] a s d f g h j k l [0.5 spacer]
        keysContainer.addView(createRow().apply {
            addView(SpaceView(context), keyLayoutParams(0.5f))
            rows[1].forEach { key ->
                addView(createCharKey(key, isLetter = true), keyLayoutParams(1f))
            }
            addView(SpaceView(context), keyLayoutParams(0.5f))
        }, rowLayoutParams())

        // Row 3: [Shift] [gap] z x c v b n m [gap] [Backspace]
        keysContainer.addView(createRow().apply {
            val shiftBtn = createModifierKey("⇧") { listener.onShiftTap() }
            shiftKeyView = shiftBtn
            addView(shiftBtn, keyLayoutParams(1.35f))
            addView(SpaceView(context), keyLayoutParams(0.15f))

            rows[2].forEach { key ->
                addView(createCharKey(key, isLetter = true), keyLayoutParams(1f))
            }

            addView(SpaceView(context), keyLayoutParams(0.15f))
            val delBtn = createBackspaceKey()
            addView(delBtn, keyLayoutParams(1.35f))
        }, rowLayoutParams())

        updateShiftKeyVisual()

        // Row 4: ?123 | 😊/🌐 | espaço | . | Enter
        keysContainer.addView(createBottomRow(modeSwitchLabel = "?123") {
            showPage(KeyboardPage.SYMBOLS)
        }, rowLayoutParams(heightDp = 50))
    }

    private fun buildSymbolLayout(isExtended: Boolean) {
        val rows = if (isExtended) KeyboardLayouts.extendedSymbolRows else KeyboardLayouts.symbolRows

        // Row 1 (10 keys)
        keysContainer.addView(createRow().apply {
            rows[0].forEach { key ->
                addView(createCharKey(key, isLetter = false), keyLayoutParams(1f))
            }
        }, rowLayoutParams())

        // Row 2 (10 keys)
        keysContainer.addView(createRow().apply {
            rows[1].forEach { key ->
                addView(createCharKey(key, isLetter = false), keyLayoutParams(1f))
            }
        }, rowLayoutParams())

        // Row 3: [#+= or 123] . , ? ! ' [Backspace]
        keysContainer.addView(createRow().apply {
            val subSwitchLabel = if (isExtended) "123" else "#+="
            val subSwitch = createModifierKey(subSwitchLabel, textSizeSp = 15f) {
                showPage(if (isExtended) KeyboardPage.SYMBOLS else KeyboardPage.EXTENDED_SYMBOLS)
            }
            addView(subSwitch, keyLayoutParams(1.45f))
            addView(SpaceView(context), keyLayoutParams(0.12f))

            rows[2].forEach { key ->
                addView(createCharKey(key, isLetter = false), keyLayoutParams(1f))
            }

            addView(SpaceView(context), keyLayoutParams(0.12f))
            addView(createBackspaceKey(), keyLayoutParams(1.45f))
        }, rowLayoutParams())

        // Row 4: ABC | 😊 | espaço | . | Enter
        keysContainer.addView(createBottomRow(modeSwitchLabel = "ABC") {
            showPage(KeyboardPage.LETTERS)
        }, rowLayoutParams(heightDp = 50))
    }

    private fun createBottomRow(modeSwitchLabel: String, onModeSwitch: () -> Unit): LinearLayout {
        return createRow().apply {
            val modeBtn = createModifierKey(modeSwitchLabel, textSizeSp = 15f, onClick = onModeSwitch)
            addView(modeBtn, keyLayoutParams(1.45f))

            val emojiBtn = createModifierKey("☺", textSizeSp = 19f) {
                showPage(KeyboardPage.EMOJI)
            }
            emojiBtn.setOnLongClickListener {
                if (supportsImeSwitch) {
                    performTapHaptic(it)
                    listener.onSwitchImeTap()
                    true
                } else {
                    false
                }
            }
            addView(emojiBtn, keyLayoutParams(1.0f))

            addView(createSpacebarKey(), keyLayoutParams(4.2f))

            addView(createCharKey(".", isLetter = false), keyLayoutParams(0.95f))

            val enterBtn = createEnterKey()
            enterKeyView = enterBtn
            addView(enterBtn, keyLayoutParams(1.65f))
            updateEnterKeyVisual()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createCharKey(baseKey: String, isLetter: Boolean): TextView {
        val tv = createKeyTextView().apply {
            text = formatKeyDisplay(baseKey, isLetter)
            textSize = if (baseKey.length > 1) 15f else 21f
            setTextColor(palette.keyText)
            background = createRegularKeyBg()
        }

        if (isLetter) {
            letterKeyViews.add(baseKey to tv)
        }

        val variants = KeyboardLayouts.longPressAccents[baseKey]
        var longPressTriggered = false
        var downX = 0f
        var downY = 0f
        var longPressRunnable: Runnable? = null

        tv.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    longPressTriggered = false
                    downX = event.x
                    downY = event.y
                    v.isPressed = true
                    performTapHaptic(v)

                    val displayChar = tv.text.toString()
                    if (config.keyPreviewPopup) {
                        popupController.showKeyPreview(v, displayChar, palette)
                    }

                    if (!variants.isNullOrEmpty()) {
                        val casedVariants = if (isLetter && shiftState != ShiftState.OFF) {
                            variants.map { it.uppercase() }
                        } else {
                            variants
                        }
                        val runnable = Runnable {
                            longPressTriggered = true
                            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            popupController.showAccentStrip(v, casedVariants, palette)
                        }
                        longPressRunnable = runnable
                        handler.postDelayed(runnable, 340L)
                    }
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (longPressTriggered) {
                        popupController.updateAccentSelection(event.rawX)
                    } else if (abs(event.x - downX) > touchSlop * 2.2f || abs(event.y - downY) > touchSlop * 2.2f) {
                        longPressRunnable?.let { handler.removeCallbacks(it) }
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    longPressRunnable?.let { handler.removeCallbacks(it) }
                    v.isPressed = false
                    if (longPressTriggered) {
                        val accent = popupController.consumeSelectedAccent()
                        if (accent != null) {
                            listener.onCommitChar(accent)
                        }
                    } else {
                        popupController.dismissPreview()
                        val inside = event.x >= -dp(12) && event.x <= v.width + dp(12) &&
                            event.y >= -dp(18) && event.y <= v.height + dp(14)
                        if (inside) {
                            listener.onCommitChar(tv.text.toString())
                        }
                    }
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    longPressRunnable?.let { handler.removeCallbacks(it) }
                    v.isPressed = false
                    popupController.dismissAll()
                    true
                }

                else -> false
            }
        }

        return tv
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createBackspaceKey(): TextView {
        val tv = createKeyTextView().apply {
            text = "⌫"
            textSize = 19f
            setTextColor(palette.modifierText)
            background = createModifierKeyBg()
        }

        var repeatRunnable: Runnable? = null
        var repeatCount = 0

        tv.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    repeatCount = 0
                    performTapHaptic(v)
                    listener.onDeletePress()

                    val r = object : Runnable {
                        override fun run() {
                            repeatCount++
                            listener.onDeleteRepeatTick()
                            val interval = if (repeatCount > 18) 34L else 55L
                            handler.postDelayed(this, interval)
                        }
                    }
                    repeatRunnable = r
                    handler.postDelayed(r, 380L)
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    repeatRunnable?.let { handler.removeCallbacks(it) }
                    repeatRunnable = null
                    true
                }

                else -> false
            }
        }

        return tv
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createSpacebarKey(): TextView {
        val tv = createKeyTextView().apply {
            text = "espaço"
            textSize = 14f
            setTextColor(palette.hintText)
            background = createRegularKeyBg()
        }

        var downX = 0f
        var lastTrackX = 0f
        var isTrackpadMode = false
        val stepPx = dp(14).toFloat()
        val activationPx = dp(18).toFloat()

        tv.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    downX = event.x
                    lastTrackX = event.x
                    isTrackpadMode = false
                    performTapHaptic(v)
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val totalDx = event.x - downX
                    if (!isTrackpadMode && abs(totalDx) > activationPx) {
                        isTrackpadMode = true
                        lastTrackX = event.x
                        tv.text = "◀   cursor   ▶"
                        tv.setTextColor(palette.suggestionHighlightText)
                    }
                    if (isTrackpadMode) {
                        val delta = event.x - lastTrackX
                        if (abs(delta) >= stepPx) {
                            val steps = (delta / stepPx).toInt()
                            val dir = if (steps > 0) 1 else -1
                            repeat(abs(steps)) {
                                listener.onMoveCursor(dir)
                            }
                            lastTrackX += steps * stepPx
                            performTapHaptic(v)
                        }
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    v.isPressed = false
                    if (isTrackpadMode) {
                        tv.text = "espaço"
                        tv.setTextColor(palette.hintText)
                    } else {
                        listener.onSpaceTap()
                    }
                    isTrackpadMode = false
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    tv.text = "espaço"
                    tv.setTextColor(palette.hintText)
                    isTrackpadMode = false
                    true
                }

                else -> false
            }
        }

        return tv
    }

    private fun createEnterKey(): TextView =
        createKeyTextView().apply {
            setOnClickListener {
                performTapHaptic(this)
                listener.onEnterTap()
            }
        }

    private fun createModifierKey(
        label: String,
        textSizeSp: Float = 18f,
        onClick: () -> Unit
    ): TextView = createKeyTextView().apply {
        text = label
        textSize = textSizeSp
        setTextColor(palette.modifierText)
        background = createModifierKeyBg()
        setOnClickListener {
            performTapHaptic(this)
            onClick()
        }
    }

    private fun updateLetterCapsInPlace() {
        val upper = shiftState != ShiftState.OFF
        for ((base, tv) in letterKeyViews) {
            tv.text = if (upper) base.uppercase() else base
        }
    }

    private fun updateShiftKeyVisual() {
        val btn = shiftKeyView ?: return
        when (shiftState) {
            ShiftState.OFF -> {
                btn.text = "⇧"
                btn.setTextColor(palette.modifierText)
                btn.background = createModifierKeyBg()
            }
            ShiftState.SINGLE -> {
                btn.text = "⬆"
                btn.setTextColor(palette.shiftActiveText)
                btn.background = IosKeyboardTheme.createKeyDrawable(
                    fillColor = palette.shiftActiveFill,
                    pressedColor = palette.keyPressedFill,
                    shadowColor = palette.keyShadow,
                    cornerRadiusPx = dp(6).toFloat(),
                    shadowDepthPx = dp(1)
                )
            }
            ShiftState.CAPS_LOCK -> {
                btn.text = "⇪"
                btn.setTextColor(palette.suggestionHighlightText)
                btn.background = IosKeyboardTheme.createKeyDrawable(
                    fillColor = palette.shiftActiveFill,
                    pressedColor = palette.keyPressedFill,
                    shadowColor = palette.keyShadow,
                    cornerRadiusPx = dp(6).toFloat(),
                    shadowDepthPx = dp(1)
                )
            }
        }
    }

    private fun updateEnterKeyVisual() {
        val btn = enterKeyView ?: return
        val (label, isPrimary) = when (imeAction) {
            EditorInfo.IME_ACTION_SEARCH -> "Buscar" to true
            EditorInfo.IME_ACTION_SEND -> "Enviar" to true
            EditorInfo.IME_ACTION_GO -> "Ir" to true
            EditorInfo.IME_ACTION_NEXT -> "Próx." to true
            EditorInfo.IME_ACTION_DONE -> "OK" to true
            else -> "↵" to false
        }
        btn.text = label
        btn.textSize = if (isPrimary) 15f else 20f
        if (isPrimary) {
            btn.setTextColor(palette.actionText)
            btn.typeface = Typeface.DEFAULT_BOLD
            btn.background = IosKeyboardTheme.createKeyDrawable(
                fillColor = palette.actionFill,
                pressedColor = palette.actionPressedFill,
                shadowColor = palette.keyShadow,
                cornerRadiusPx = dp(6).toFloat(),
                shadowDepthPx = dp(1)
            )
        } else {
            btn.setTextColor(palette.modifierText)
            btn.typeface = Typeface.DEFAULT
            btn.background = createModifierKeyBg()
        }
    }

    private fun buildEmojiPanel(): LinearLayout {
        val root = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dp(218)
            )
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }

        val scroll = ScrollView(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
            isVerticalScrollBarEnabled = false
        }
        scroll.addView(emojiGrid)
        root.addView(scroll)

        // Bottom emoji toolbar: ABC | Category Tabs | Settings | Backspace
        val bar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(42))
            setPadding(0, dp(4), 0, 0)
        }

        val abcBtn = createModifierKey("ABC", textSizeSp = 14f) {
            showPage(KeyboardPage.LETTERS)
        }
        bar.addView(abcBtn, keyLayoutParams(1.4f))

        emojiCategoryTabs.clear()
        KeyboardLayouts.emojiCategories.forEachIndexed { idx, cat ->
            val tab = TextView(context).apply {
                text = cat.icon
                textSize = 18f
                gravity = Gravity.CENTER
                setOnClickListener {
                    performTapHaptic(this)
                    activeEmojiCategoryIndex = idx
                    populateEmojiGrid(idx)
                    updateEmojiTabHighlights()
                }
            }
            emojiCategoryTabs.add(tab)
            bar.addView(tab, keyLayoutParams(1f))
        }

        val settingsBtn = createModifierKey("⚙", textSizeSp = 17f) {
            listener.onOpenSettingsTap()
        }
        bar.addView(settingsBtn, keyLayoutParams(1f))
        bar.addView(createBackspaceKey(), keyLayoutParams(1.4f))

        root.addView(bar)
        return root
    }

    private fun styleEmojiPanel() {
        emojiContainer.setBackgroundColor(palette.trayBackground)
        updateEmojiTabHighlights()
    }

    private fun updateEmojiTabHighlights() {
        emojiCategoryTabs.forEachIndexed { idx, tab ->
            if (idx == activeEmojiCategoryIndex) {
                tab.background = IosKeyboardTheme.createPillDrawable(palette.suggestionHighlightBg, dp(8).toFloat())
            } else {
                tab.background = null
            }
        }
    }

    private fun populateEmojiGrid(categoryIdx: Int) {
        emojiGrid.removeAllViews()
        val category = KeyboardLayouts.emojiCategories.getOrNull(categoryIdx) ?: return
        val cellSize = dp(42)

        category.emojis.forEach { emoji ->
            val tv = TextView(context).apply {
                text = emoji
                textSize = 24f
                gravity = Gravity.CENTER
                setPadding(dp(2), dp(4), dp(2), dp(4))
                setOnClickListener {
                    performTapHaptic(this)
                    listener.onCommitChar(emoji)
                }
            }
            val params = GridLayout.LayoutParams().apply {
                width = 0
                height = cellSize
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            }
            emojiGrid.addView(tv, params)
        }
    }

    private fun formatKeyDisplay(base: String, isLetter: Boolean): String =
        if (isLetter && shiftState != ShiftState.OFF) base.uppercase() else base

    private fun createRow(): LinearLayout = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        clipChildren = false
        clipToPadding = false
    }

    private fun rowLayoutParams(heightDp: Int = 52): LayoutParams =
        LayoutParams(LayoutParams.MATCH_PARENT, dp(heightDp))

    private fun keyLayoutParams(weight: Float): LayoutParams =
        LayoutParams(0, LayoutParams.MATCH_PARENT, weight).apply {
            setMargins(dp(2.5f), dp(4), dp(2.5f), dp(4))
        }

    private fun createKeyTextView(): TextView = TextView(context).apply {
        gravity = Gravity.CENTER
        includeFontPadding = false
        minWidth = 0
        minimumWidth = 0
        minHeight = 0
        minimumHeight = 0
        setPadding(0, 0, 0, dp(1))
        isAllCaps = false
        setSingleLine(true)
    }

    private fun createRegularKeyBg() = IosKeyboardTheme.createKeyDrawable(
        fillColor = palette.keyFill,
        pressedColor = palette.keyPressedFill,
        shadowColor = palette.keyShadow,
        cornerRadiusPx = dp(6).toFloat(),
        shadowDepthPx = dp(1.2f)
    )

    private fun createModifierKeyBg() = IosKeyboardTheme.createKeyDrawable(
        fillColor = palette.modifierFill,
        pressedColor = palette.modifierPressedFill,
        shadowColor = palette.keyShadow,
        cornerRadiusPx = dp(6).toFloat(),
        shadowDepthPx = dp(1.2f)
    )

    private fun performTapHaptic(view: View) {
        if (config.hapticFeedback) {
            view.performHapticFeedback(
                HapticFeedbackConstants.KEYBOARD_TAP,
                HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING
            )
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun dp(value: Float): Int =
        (value * resources.displayMetrics.density).toInt()

    private class SpaceView(context: Context) : View(context) {
        init {
            setBackgroundColor(Color.TRANSPARENT)
            isClickable = false
            isFocusable = false
        }
    }
}
