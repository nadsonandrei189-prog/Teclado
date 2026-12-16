package com.example.teclado.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import com.example.teclado.settings.KeyboardThemeMode

data class IosKeyboardPalette(
    val isDark: Boolean,
    val trayBackground: Int,
    val suggestionBarBackground: Int,
    val suggestionDivider: Int,
    val suggestionText: Int,
    val suggestionHighlightBg: Int,
    val suggestionHighlightText: Int,
    val keyFill: Int,
    val keyPressedFill: Int,
    val keyShadow: Int,
    val keyText: Int,
    val modifierFill: Int,
    val modifierPressedFill: Int,
    val modifierText: Int,
    val shiftActiveFill: Int,
    val shiftActiveText: Int,
    val actionFill: Int,
    val actionPressedFill: Int,
    val actionText: Int,
    val popupFill: Int,
    val popupStroke: Int,
    val popupHighlightFill: Int,
    val popupHighlightText: Int,
    val hintText: Int
)

object IosKeyboardTheme {

    val Light = IosKeyboardPalette(
        isDark = false,
        trayBackground = Color.rgb(209, 213, 219),          // #D1D5DB iOS light tray
        suggestionBarBackground = Color.rgb(225, 228, 233), // #E1E4E9
        suggestionDivider = Color.rgb(190, 195, 204),
        suggestionText = Color.rgb(28, 28, 30),
        suggestionHighlightBg = Color.rgb(255, 255, 255),
        suggestionHighlightText = Color.rgb(0, 122, 255),   // iOS Blue
        keyFill = Color.rgb(255, 255, 255),
        keyPressedFill = Color.rgb(229, 232, 238),
        keyShadow = Color.rgb(137, 138, 141),               // classic iOS bottom lip
        keyText = Color.rgb(17, 17, 19),
        modifierFill = Color.rgb(172, 179, 191),            // #ACB3BF
        modifierPressedFill = Color.rgb(148, 156, 170),
        modifierText = Color.rgb(22, 22, 24),
        shiftActiveFill = Color.rgb(255, 255, 255),
        shiftActiveText = Color.rgb(17, 17, 19),
        actionFill = Color.rgb(0, 122, 255),                // iOS Blue #007AFF
        actionPressedFill = Color.rgb(0, 98, 204),
        actionText = Color.WHITE,
        popupFill = Color.rgb(255, 255, 255),
        popupStroke = Color.rgb(205, 210, 218),
        popupHighlightFill = Color.rgb(0, 122, 255),
        popupHighlightText = Color.WHITE,
        hintText = Color.rgb(110, 114, 122)
    )

    val Dark = IosKeyboardPalette(
        isDark = true,
        trayBackground = Color.rgb(28, 28, 30),             // #1C1C1E iOS dark tray
        suggestionBarBackground = Color.rgb(38, 38, 41),
        suggestionDivider = Color.rgb(64, 64, 68),
        suggestionText = Color.rgb(245, 245, 247),
        suggestionHighlightBg = Color.rgb(68, 68, 72),
        suggestionHighlightText = Color.rgb(10, 132, 255),
        keyFill = Color.rgb(92, 92, 96),                    // #5C5C60 iOS dark keycap
        keyPressedFill = Color.rgb(122, 122, 128),
        keyShadow = Color.rgb(15, 15, 17),
        keyText = Color.WHITE,
        modifierFill = Color.rgb(58, 58, 62),               // #3A3A3E
        modifierPressedFill = Color.rgb(80, 80, 86),
        modifierText = Color.rgb(245, 245, 247),
        shiftActiveFill = Color.rgb(218, 218, 224),
        shiftActiveText = Color.rgb(24, 24, 26),
        actionFill = Color.rgb(10, 132, 255),               // iOS Dark Blue #0A84FF
        actionPressedFill = Color.rgb(0, 104, 212),
        actionText = Color.WHITE,
        popupFill = Color.rgb(72, 72, 76),
        popupStroke = Color.rgb(98, 98, 104),
        popupHighlightFill = Color.rgb(10, 132, 255),
        popupHighlightText = Color.WHITE,
        hintText = Color.rgb(174, 174, 178)
    )

    fun resolve(context: Context, mode: KeyboardThemeMode): IosKeyboardPalette {
        val nightMask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val systemDark = nightMask == Configuration.UI_MODE_NIGHT_YES
        return when (mode) {
            KeyboardThemeMode.LIGHT -> Light
            KeyboardThemeMode.DARK -> Dark
            KeyboardThemeMode.AUTO -> if (systemDark) Dark else Light
        }
    }

    /**
     * Creates an iOS-style rounded keycap drawable with a crisp 1.2dp bottom shadow lip
     * and an automatic pressed state.
     */
    fun createKeyDrawable(
        fillColor: Int,
        pressedColor: Int,
        shadowColor: Int,
        cornerRadiusPx: Float,
        shadowDepthPx: Int
    ): Drawable {
        val normal = createLayeredKey(fillColor, shadowColor, cornerRadiusPx, shadowDepthPx)
        val pressed = createLayeredKey(pressedColor, shadowColor, cornerRadiusPx, shadowDepthPx)

        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
    }

    fun createPillDrawable(fillColor: Int, cornerRadiusPx: Float): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setColor(fillColor)
        }

    private fun createLayeredKey(
        faceColor: Int,
        shadowColor: Int,
        cornerRadiusPx: Float,
        shadowDepthPx: Int
    ): Drawable {
        val shadow = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setColor(shadowColor)
        }
        val face = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setColor(faceColor)
        }
        return LayerDrawable(arrayOf(shadow, face)).apply {
            setLayerInset(1, 0, 0, 0, shadowDepthPx)
        }
    }
}
