package com.example.teclado.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView

/**
 * Manages iOS-style floating key preview popups and slide-to-select long-press accent strips.
 */
class KeyPopupController(private val context: Context) {

    private var previewPopup: PopupWindow? = null
    private var previewLabel: TextView? = null

    private var accentPopup: PopupWindow? = null
    private var accentViews: List<TextView> = emptyList()
    private var accentItems: List<String> = emptyList()
    private var selectedAccentIndex: Int = 0
    private var accentAnchorScreenX: Int = 0
    private var accentPopupWidth: Int = 0
    private var currentPalette: IosKeyboardPalette = IosKeyboardTheme.Light

    val isAccentStripShowing: Boolean
        get() = accentPopup?.isShowing == true

    fun showKeyPreview(anchor: View, label: String, palette: IosKeyboardPalette) {
        if (!anchor.isAttachedToWindow) return
        dismissAccentStrip()

        val textView = previewLabel ?: TextView(context).apply {
            gravity = Gravity.CENTER
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false
        }.also { previewLabel = it }

        textView.text = label
        textView.setTextColor(palette.keyText)
        textView.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(10).toFloat()
            setColor(palette.popupFill)
            setStroke(dp(1), palette.popupStroke)
        }

        val width = (anchor.width * 1.35f).toInt().coerceAtLeast(dp(44))
        val height = (anchor.height * 1.25f).toInt().coerceAtLeast(dp(54))

        val popup = previewPopup ?: PopupWindow(
            textView,
            width,
            height,
            false
        ).apply {
            isTouchable = false
            isClippingEnabled = false
            elevation = dp(6).toFloat()
        }.also { previewPopup = it }

        popup.width = width
        popup.height = height

        val loc = IntArray(2)
        anchor.getLocationInWindow(loc)
        val x = loc[0] + (anchor.width - width) / 2
        val y = (loc[1] - height + dp(4)).coerceAtLeast(0)

        if (popup.isShowing) {
            popup.update(x, y, width, height)
        } else {
            popup.showAtLocation(anchor, Gravity.NO_GRAVITY, x, y)
        }
    }

    fun dismissPreview() {
        previewPopup?.let {
            if (it.isShowing) it.dismiss()
        }
    }

    fun showAccentStrip(
        anchor: View,
        variants: List<String>,
        palette: IosKeyboardPalette
    ) {
        if (!anchor.isAttachedToWindow || variants.isEmpty()) return
        dismissPreview()
        dismissAccentStrip()

        currentPalette = palette
        accentItems = variants
        selectedAccentIndex = 0

        val itemWidth = dp(42)
        val itemHeight = dp(48)
        val containerPadding = dp(4)
        val totalWidth = itemWidth * variants.size + containerPadding * 2
        val totalHeight = itemHeight + containerPadding * 2

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(containerPadding, containerPadding, containerPadding, containerPadding)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12).toFloat()
                setColor(palette.popupFill)
                setStroke(dp(1), palette.popupStroke)
            }
        }

        val views = variants.mapIndexed { idx, ch ->
            TextView(context).apply {
                text = ch
                textSize = 20f
                gravity = Gravity.CENTER
                includeFontPadding = false
                layoutParams = LinearLayout.LayoutParams(itemWidth, itemHeight)
                styleAccentItem(this, idx == 0, palette)
            }.also { container.addView(it) }
        }
        accentViews = views

        val popup = PopupWindow(
            container,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            false
        ).apply {
            isTouchable = false
            isClippingEnabled = false
            elevation = dp(10).toFloat()
        }
        accentPopup = popup
        accentPopupWidth = totalWidth

        val loc = IntArray(2)
        anchor.getLocationInWindow(loc)
        val screenWidth = context.resources.displayMetrics.widthPixels
        val desiredX = loc[0] + (anchor.width - totalWidth) / 2
        val clampedX = desiredX.coerceIn(dp(6), (screenWidth - totalWidth - dp(6)).coerceAtLeast(dp(6)))
        val y = (loc[1] - totalHeight - dp(6)).coerceAtLeast(0)

        accentAnchorScreenX = clampedX
        popup.showAtLocation(anchor, Gravity.NO_GRAVITY, clampedX, y)
    }

    /**
     * Updates highlighted accent based on finger raw screen X coordinate.
     */
    fun updateAccentSelection(rawScreenX: Float) {
        if (!isAccentStripShowing || accentItems.isEmpty()) return
        val relX = rawScreenX - accentAnchorScreenX - dp(4)
        val itemWidth = dp(42).toFloat()
        val index = (relX / itemWidth).toInt().coerceIn(0, accentItems.lastIndex)
        if (index != selectedAccentIndex) {
            selectedAccentIndex = index
            accentViews.forEachIndexed { idx, tv ->
                styleAccentItem(tv, idx == selectedAccentIndex, currentPalette)
            }
        }
    }

    fun consumeSelectedAccent(): String? {
        val chosen = accentItems.getOrNull(selectedAccentIndex)
        dismissAccentStrip()
        return chosen
    }

    fun dismissAccentStrip() {
        accentPopup?.let {
            if (it.isShowing) it.dismiss()
        }
        accentViews = emptyList()
        accentItems = emptyList()
    }

    fun dismissAll() {
        dismissPreview()
        dismissAccentStrip()
    }

    private fun styleAccentItem(tv: TextView, selected: Boolean, palette: IosKeyboardPalette) {
        if (selected) {
            tv.setTextColor(palette.popupHighlightText)
            tv.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(8).toFloat()
                setColor(palette.popupHighlightFill)
            }
        } else {
            tv.setTextColor(palette.keyText)
            tv.background = null
        }
    }

    private fun dp(value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
