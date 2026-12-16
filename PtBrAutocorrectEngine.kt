package com.example.teclado.autocorrect

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.min

data class SuggestionResult(
    val suggestions: List<String>,
    val autoCorrection: String?
)

/**
 * Fast on-device Brazilian Portuguese autocorrect & prediction engine.
 * Combines:
 * 1) Direct typo & unambiguous accent restoration (e.g. "voce" -> "você", "nao" -> "não").
 * 2) Weighted Damerau-Levenshtein fuzzy matching using QWERTY key proximity.
 * 3) Prefix completion & bigram next-word prediction.
 */
class PtBrAutocorrectEngine {

    private val wordRankMap: Map<String, Int>
    private val validWords: Set<String>
    private val asciiFoldIndex: Map<String, List<String>>
    private val prefixBuckets: Map<Char, List<String>>

    // QWERTY coordinates (row, col) for proximity-weighted typo scoring
    private val keyCoords: Map<Char, Pair<Float, Float>> = buildMap {
        val rows = listOf(
            "qwertyuiop" to 0f,
            "asdfghjklç" to 0.5f,
            "zxcvbnm" to 1.5f
        )
        rows.forEachIndexed { rowIdx, (chars, offset) ->
            chars.forEachIndexed { colIdx, ch ->
                put(ch, rowIdx.toFloat() to (colIdx + offset))
            }
        }
    }

    init {
        val rankMap = HashMap<String, Int>(PtBrDictionary.rankedWords.size * 2)
        val valid = HashSet<String>(PtBrDictionary.rankedWords.size * 2)
        val foldMap = HashMap<String, MutableList<String>>()
        val buckets = HashMap<Char, MutableList<String>>()

        PtBrDictionary.rankedWords.forEachIndexed { idx, raw ->
            val word = raw.lowercase()
            if (!rankMap.containsKey(word)) {
                rankMap[word] = idx
            }
            valid.add(word)
            val folded = foldAccents(word)
            foldMap.getOrPut(folded) { mutableListOf() }.add(word)
            if (folded.isNotEmpty()) {
                buckets.getOrPut(folded[0]) { mutableListOf() }.add(word)
            }
        }

        // Also include accented targets from autoAccentMap as valid words
        PtBrDictionary.autoAccentMap.values.forEach { accented ->
            val w = accented.lowercase()
            if (valid.add(w)) {
                val folded = foldAccents(w)
                foldMap.getOrPut(folded) { mutableListOf() }.add(w)
                if (folded.isNotEmpty()) {
                    buckets.getOrPut(folded[0]) { mutableListOf() }.add(w)
                }
                rankMap.putIfAbsent(w, PtBrDictionary.rankedWords.size)
            }
        }

        wordRankMap = rankMap
        validWords = valid
        asciiFoldIndex = foldMap
        prefixBuckets = buckets
    }

    /**
     * Computes up to 3 QuickType suggestions and an optional auto-correction for [currentWord].
     */
    fun analyzeCurrentWord(
        currentWord: String,
        userWords: Set<String> = emptySet(),
        autocorrectEnabled: Boolean = true
    ): SuggestionResult {
        if (currentWord.isBlank()) {
            return SuggestionResult(PtBrDictionary.defaultStarters, null)
        }

        val lower = currentWord.lowercase()
        val isAllCaps = currentWord.length > 1 && currentWord.all { !it.isLetter() || it.isUpperCase() }
        val isCapitalized = currentWord.firstOrNull()?.isUpperCase() == true

        fun matchCase(word: String): String = when {
            isAllCaps -> word.uppercase()
            isCapitalized -> word.replaceFirstChar { it.uppercaseChar() }
            else -> word
        }

        // 1) User learned words are always respected and never overwritten
        if (userWords.contains(lower)) {
            val completions = findPrefixCompletions(lower, limit = 2).map(::matchCase)
            return SuggestionResult(
                suggestions = (listOf(currentWord) + completions).distinct().take(3),
                autoCorrection = null
            )
        }

        // 2) Unambiguous accent / common typo map
        val directCorrection = PtBrDictionary.commonTypos[lower]
            ?: PtBrDictionary.autoAccentMap[lower]

        if (directCorrection != null && directCorrection != lower) {
            val correctedCased = matchCase(directCorrection)
            val extra = findPrefixCompletions(foldAccents(directCorrection), limit = 2)
                .filter { it != directCorrection }
                .map(::matchCase)
            val pills = buildList {
                add("\"$currentWord\"")
                add(correctedCased)
                extra.firstOrNull()?.let { add(it) }
            }.take(3)
            return SuggestionResult(
                suggestions = pills,
                autoCorrection = if (autocorrectEnabled) correctedCased else null
            )
        }

        // 3) Ambiguous valid short words (e.g., "esta" -> offer "está", "vc" -> offer "você")
        val alts = PtBrDictionary.suggestionAlternatives[lower]
        if (alts != null) {
            val pills = (listOf(currentWord) + alts.map(::matchCase)).distinct().take(3)
            return SuggestionResult(suggestions = pills, autoCorrection = null)
        }

        // 4) Already a valid Portuguese word -> show prefix completions
        if (validWords.contains(lower)) {
            val completions = findPrefixCompletions(lower, limit = 3)
                .filter { it != lower }
                .map(::matchCase)
            val pills = (listOf(currentWord) + completions).distinct().take(3)
            return SuggestionResult(suggestions = pills, autoCorrection = null)
        }

        // 5) Check accent-folded exact matches (words in rankedWords missing accents)
        val foldedInput = foldAccents(lower)
        val accentMatches = asciiFoldIndex[foldedInput].orEmpty()
            .filter { it != lower }
            .sortedBy { wordRankMap[it] ?: Int.MAX_VALUE }

        if (accentMatches.isNotEmpty()) {
            val best = matchCase(accentMatches.first())
            val pills = buildList {
                add("\"$currentWord\"")
                add(best)
                accentMatches.getOrNull(1)?.let { add(matchCase(it)) }
            }.take(3)
            return SuggestionResult(
                suggestions = pills,
                autoCorrection = if (autocorrectEnabled) best else null
            )
        }

        // 6) Prefix matches + fuzzy edit-distance correction
        val prefixMatches = findPrefixCompletions(foldedInput, limit = 3).map(::matchCase)
        val fuzzyMatches = if (lower.length >= 2) {
            findFuzzyMatches(foldedInput, limit = 2).map(::matchCase)
        } else {
            emptyList()
        }

        val closePrefixAuto = if (
            lower.length >= 4 &&
            prefixMatches.size == 1 &&
            prefixMatches.first().length <= lower.length + 2
        ) {
            prefixMatches.first()
        } else {
            null
        }

        val bestCandidate = fuzzyMatches.firstOrNull() ?: closePrefixAuto
        val shouldAutoCorrect = autocorrectEnabled &&
            bestCandidate != null &&
            lower.length >= 3 &&
            (prefixMatches.isEmpty() || closePrefixAuto != null)

        val pills = buildList {
            if (shouldAutoCorrect) {
                add("\"$currentWord\"")
                add(bestCandidate!!)
                fuzzyMatches.firstOrNull { it != bestCandidate }?.let { add(it) }
                prefixMatches.firstOrNull { it != bestCandidate && !contains(it) }?.let { add(it) }
            } else {
                add(currentWord)
                prefixMatches.forEach { if (it != currentWord) add(it) }
                fuzzyMatches.forEach { if (it != currentWord && !contains(it)) add(it) }
            }
        }.distinct().take(3)

        return SuggestionResult(
            suggestions = pills,
            autoCorrection = if (shouldAutoCorrect) bestCandidate else null
        )
    }

    /**
     * Suggests likely next words based on the previous committed word.
     */
    fun predictNextWords(previousWord: String?): List<String> {
        val clean = previousWord?.trim()?.lowercase()?.trimEnd('.', ',', '!', '?', ';', ':')
        if (clean.isNullOrEmpty()) return PtBrDictionary.defaultStarters
        return PtBrDictionary.nextWordPredictions[clean] ?: PtBrDictionary.defaultStarters
    }

    private fun findPrefixCompletions(foldedPrefix: String, limit: Int): List<String> {
        if (foldedPrefix.isEmpty()) return emptyList()
        val bucket = prefixBuckets[foldedPrefix[0]] ?: return emptyList()
        val results = ArrayList<String>(limit)
        for (candidate in bucket) {
            if (foldAccents(candidate).startsWith(foldedPrefix)) {
                results.add(candidate)
                if (results.size >= limit) break
            }
        }
        return results
    }

    private fun findFuzzyMatches(foldedInput: String, limit: Int): List<String> {
        val len = foldedInput.length
        val maxCost = if (len <= 4) 1.35f else 2.2f

        val scored = ArrayList<Pair<String, Float>>()
        for (candidate in PtBrDictionary.rankedWords) {
            val foldedCandidate = foldAccents(candidate)
            if (abs(foldedCandidate.length - len) > 2) continue
            // Quick filter: share first or second char when short
            if (len <= 3 && foldedCandidate.firstOrNull() != foldedInput.firstOrNull()) continue

            val dist = weightedDamerauLevenshtein(foldedInput, foldedCandidate)
            if (dist <= maxCost) {
                val freqBonus = (wordRankMap[candidate] ?: 1000) * 0.0005f
                scored.add(candidate to (dist + freqBonus))
            }
        }

        return scored
            .sortedBy { it.second }
            .map { it.first }
            .distinct()
            .take(limit)
    }

    private fun weightedDamerauLevenshtein(a: String, b: String): Float {
        val m = a.length
        val n = b.length
        val dp = Array(m + 1) { FloatArray(n + 1) }

        for (i in 0..m) dp[i][0] = i.toFloat()
        for (j in 0..n) dp[0][j] = j.toFloat()

        for (i in 1..m) {
            for (j in 1..n) {
                val ca = a[i - 1]
                val cb = b[j - 1]
                val subCost = if (ca == cb) 0f else substitutionCost(ca, cb)

                var best = min(
                    min(dp[i - 1][j] + 1f, dp[i][j - 1] + 1f),
                    dp[i - 1][j - 1] + subCost
                )

                // Adjacent transposition (e.g. "vcoe" -> "voce")
                if (i > 1 && j > 1 && ca == b[j - 2] && a[i - 2] == cb) {
                    best = min(best, dp[i - 2][j - 2] + 0.75f)
                }

                dp[i][j] = best
            }
        }
        return dp[m][n]
    }

    private fun substitutionCost(a: Char, b: Char): Float {
        val pa = keyCoords[a] ?: return 1f
        val pb = keyCoords[b] ?: return 1f
        val dx = pa.first - pb.first
        val dy = pa.second - pb.second
        val distSq = dx * dx + dy * dy
        return when {
            distSq <= 1.25f -> 0.55f // directly adjacent key on QWERTY
            distSq <= 2.5f -> 0.8f
            else -> 1f
        }
    }

    companion object {
        fun foldAccents(input: String): String {
            val normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
            val sb = StringBuilder(normalized.length)
            for (ch in normalized) {
                if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) {
                    sb.append(ch)
                }
            }
            return sb.toString()
        }
    }
}
