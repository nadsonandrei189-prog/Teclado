package com.example.teclado.ui

enum class KeyboardPage {
    LETTERS,
    SYMBOLS,
    EXTENDED_SYMBOLS,
    EMOJI
}

enum class ShiftState {
    OFF,
    SINGLE,
    CAPS_LOCK
}

object KeyboardLayouts {

    val letterRows: List<List<String>> = listOf(
        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
        listOf("z", "x", "c", "v", "b", "n", "m")
    )

    val symbolRows: List<List<String>> = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("-", "/", ":", ";", "(", ")", "R$", "&", "@", "\""),
        listOf(".", ",", "?", "!", "'")
    )

    val extendedSymbolRows: List<List<String>> = listOf(
        listOf("[", "]", "{", "}", "#", "%", "^", "*", "+", "="),
        listOf("_", "\\", "|", "~", "<", ">", "€", "£", "¥", "•"),
        listOf(".", ",", "?", "!", "'")
    )

    /**
     * Long-press accent & variant characters (Portuguese pt-BR prioritized first).
     */
    val longPressAccents: Map<String, List<String>> = mapOf(
        "a" to listOf("á", "ã", "â", "à", "ä", "ª"),
        "e" to listOf("é", "ê", "è", "ë"),
        "i" to listOf("í", "î", "ì", "ï"),
        "o" to listOf("ó", "õ", "ô", "ò", "ö", "º"),
        "u" to listOf("ú", "ü", "û", "ù"),
        "c" to listOf("ç", "ć", "č"),
        "n" to listOf("ñ"),
        "s" to listOf("ß", "ś", "š"),
        "y" to listOf("ý", "ÿ"),
        "." to listOf(",", "?", "!", "'", ":", ";", "-", "@", "…"),
        "0" to listOf("°", "º", "ª"),
        "1" to listOf("¹"),
        "2" to listOf("²"),
        "3" to listOf("³"),
        "-" to listOf("–", "—", "•"),
        "\"" to listOf("«", "»", "“", "”"),
        "'" to listOf("`", "‘", "’"),
        "R$" to listOf("$", "€", "£", "¥"),
        "?" to listOf("¿"),
        "!" to listOf("¡")
    )

    data class EmojiCategory(
        val icon: String,
        val label: String,
        val emojis: List<String>
    )

    val emojiCategories: List<EmojiCategory> = listOf(
        EmojiCategory(
            icon = "😀",
            label = "Rostos",
            emojis = listOf(
                "😀", "😃", "😄", "😁", "😅", "😂", "🤣", "😊",
                "😇", "🙂", "😉", "😍", "🥰", "😘", "😋", "😜",
                "🤪", "😎", "🤩", "🥳", "😏", "😒", "😞", "😔",
                "😢", "😭", "😤", "😠", "🤯", "😳", "🥺", "😱",
                "🤔", "🤫", "🤭", "😴", "🤮", "🤧", "🤒", "🤠"
            )
        ),
        EmojiCategory(
            icon = "👍",
            label = "Gestos",
            emojis = listOf(
                "👍", "👎", "👏", "🙌", "🫶", "🤝", "🙏", "💪",
                "✌️", "🤞", "🤟", "🤘", "👌", "🤌", "👋", "🤚",
                "☝️", "👆", "👇", "👈", "👉", "🫡", "🫂", "✍️"
            )
        ),
        EmojiCategory(
            icon = "❤️",
            label = "Corações",
            emojis = listOf(
                "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍",
                "🩷", "🩵", "❤️‍🔥", "💔", "💖", "✨", "🔥", "⭐",
                "🌟", "💫", "🎉", "🎊", "💯", "✅", "❌", "⚡"
            )
        ),
        EmojiCategory(
            icon = "☕",
            label = "Dia a dia",
            emojis = listOf(
                "☕", "🍕", "🍔", "🍟", "🍺", "🥂", "🍰", "🍫",
                "🏠", "🚗", "✈️", "📱", "💻", "🎧", "🎵", "📸",
                "⚽", "🇧🇷", "☀️", "🌧️", "🌈", "⏰", "📅", "📌"
            )
        )
    )
}
