package com.aakash.novafork.core.match

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/** Fuzzy matching of a parsed title against TMDB search results. */
object TitleMatcher {
    /** Below this title similarity a candidate is never accepted. */
    private const val MIN_SIMILARITY = 0.6

    /** A candidate whose year is far off must still score at least this much in total. */
    private const val MIN_SCORE = 0.5

    private const val SAME_YEAR_BOOST = 0.15
    private const val NEAR_YEAR_BOOST = 0.08
    private const val WRONG_YEAR_PENALTY = 0.2
    private const val POPULARITY_WEIGHT = 0.005
    private const val MAX_POPULARITY_BOOST = 0.03

    /** What a title counts for when the query is only its name before the subtitle ("Rogue One"). */
    private const val MAIN_NAME_SIMILARITY = 0.85

    /** Where a subtitle starts: "Rogue One: A Star Wars Story", "Birdman or (The Unexpected Virtue…)". */
    private val SUBTITLE = Regex(":|\\s[-\u2013\u2014]\\s|(?:\\sor)?\\s\\(")

    /** Sequel numbers as films write them; a lone "I" is a word. */
    private val ROMAN_NUMBERS = mapOf(
        "ii" to "2", "iii" to "3", "iv" to "4", "v" to "5", "vi" to "6", "vii" to "7", "viii" to "8", "ix" to "9", "x" to "10",
    )
    private val SEQUEL_NUMBERS = (2..30).map { it.toString() }.toSet()

    private val COMBINING_MARKS = Regex("\\p{Mn}+")
    private val SPACES = Regex("\\s+")
    private val ARTICLES = setOf("the", "a", "an")

    /** Letters that NFKD does not split into base letter + accent. */
    private val FOLDED = mapOf(
        'ß' to "ss", 'æ' to "ae", 'œ' to "oe", 'ø' to "o", 'đ' to "d", 'ð' to "d", 'ł' to "l", 'þ' to "th", 'ı' to "i",
    )
    private val APOSTROPHES = setOf('\'', '’', '‘', '`', '´')

    /** Lower-case, strip accents/punctuation/"the|a|an" prefix, "&"→"and", collapse spaces. */
    fun normalize(title: String): String {
        val decomposed = Normalizer.normalize(title, Normalizer.Form.NFKD).replace(COMBINING_MARKS, "")
        val text = StringBuilder(decomposed.length)
        for (c in decomposed.lowercase(Locale.ROOT)) {
            when {
                c == '&' -> text.append(" and ")
                c in APOSTROPHES -> Unit // "Ocean's" and "Oceans" are the same title
                c.isLetterOrDigit() -> text.append(FOLDED[c] ?: c.toString())
                else -> text.append(' ')
            }
        }
        val words = joinInitials(text.trim().split(SPACES).filter { it.isNotEmpty() })
        val withoutArticle = if (words.size > 1 && words.first() in ARTICLES) words.drop(1) else words
        return withoutArticle.joinToString(" ")
    }

    /** "s w a t" (from "S.W.A.T.") → "swat", so it matches "SWAT". */
    private fun joinInitials(words: List<String>): List<String> {
        val result = ArrayList<String>(words.size)
        var i = 0
        while (i < words.size) {
            var j = i
            while (j < words.size && words[j].length == 1 && words[j][0].isLetter()) j++
            if (j - i >= 2) {
                result += words.subList(i, j).joinToString("")
                i = j
            } else {
                result += words[i]
                i++
            }
        }
        return result
    }

    /** 0.0 … 1.0 similarity of two titles after [normalize] (token + edit-distance based). */
    fun similarity(a: String, b: String): Double = normalizedSimilarity(normalize(a), normalize(b))

    private fun normalizedSimilarity(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.isEmpty() || b.isEmpty()) return 0.0
        return max(jaccard(a, b), levenshteinRatio(a, b))
    }

    private fun jaccard(a: String, b: String): Double {
        val left = a.split(' ').toSet()
        val right = b.split(' ').toSet()
        val union = (left + right).size
        return if (union == 0) 0.0 else (left intersect right).size.toDouble() / union
    }

    private fun levenshteinRatio(a: String, b: String): Double {
        val longest = max(a.length, b.length)
        return if (longest == 0) 1.0 else 1.0 - levenshtein(a, b).toDouble() / longest
    }

    private fun levenshtein(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = min(min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost)
            }
            val swap = previous
            previous = current
            current = swap
        }
        return previous[b.length]
    }

    /**
     * Picks the best candidate for [query] or null when nothing is convincing.
     * Score = title similarity (best of title/original title), boosted when the year matches
     * (±1 allowed), lightly boosted by popularity; reject below ~0.6 similarity. The name before
     * a candidate's subtitle is enough, as is another way to write its number; another part of the
     * same series never is, unless the year says so.
     */
    fun <T> best(
        query: String,
        year: Int?,
        candidates: List<T>,
        title: (T) -> String,
        originalTitle: (T) -> String?,
        candidateYear: (T) -> Int?,
        popularity: (T) -> Double,
    ): T? {
        val wanted = comparable(query)
        if (wanted.isEmpty()) return null
        fun isMainName(candidate: T) = wanted == mainName(title(candidate)) || wanted == originalTitle(candidate)?.let { mainName(it) }
        // "CSI" alone could be any of its series; a year tells them apart.
        val mainNames = if (year == null) candidates.count { isMainName(it) } == 1 else true
        var bestCandidate: T? = null
        var bestScore = Double.NEGATIVE_INFINITY
        for (candidate in candidates) {
            val names = listOfNotNull(title(candidate), originalTitle(candidate)).map { comparable(it) }
            val sameYear = year != null && year == candidateYear(candidate)
            var similarity = names.maxOf { if (sameYear || !isAnotherPart(wanted, it)) normalizedSimilarity(wanted, it) else 0.0 }
            if (mainNames && similarity < MAIN_NAME_SIMILARITY && isNearYear(year, candidateYear(candidate)) && isMainName(candidate)) {
                similarity = MAIN_NAME_SIMILARITY
            }
            if (similarity < MIN_SIMILARITY) continue
            val score = similarity + yearScore(year, candidateYear(candidate)) + popularityBoost(popularity(candidate))
            if (score < MIN_SCORE) continue
            if (score > bestScore) {
                bestScore = score
                bestCandidate = candidate
            }
        }
        return bestCandidate
    }

    /** The same name, whatever its case, accents or way of writing sequel numbers. */
    fun isSameTitle(a: String, b: String): Boolean = comparable(a).let { it.isNotEmpty() && it == comparable(b) }

    /** True when both years are known and at most one apart, or one of them isn't known. */
    fun isNearYear(a: Int?, b: Int?): Boolean = a == null || b == null || abs(a - b) <= 1

    /** [normalize], with sequel numbers in digits: "Rocky IV" and "Rocky 4" are one film. */
    private fun comparable(title: String): String =
        normalize(title).split(' ').mapIndexed { i, word -> if (i > 0) ROMAN_NUMBERS[word] ?: word else word }.joinToString(" ")

    /** The name before the subtitle; null when [title] has none. */
    private fun mainName(title: String): String? =
        SUBTITLE.find(title)?.let { comparable(title.substring(0, it.range.first)) }?.takeIf { it.isNotEmpty() }

    /** "Bad Boys 4" is neither "Bad Boys II" nor "Bad Boys", however alike the names are. */
    private fun isAnotherPart(wanted: String, name: String): Boolean {
        val wantedWords = wanted.split(' ')
        val wantedNumbers = wantedWords.filter { word -> word.all { it.isDigit() } }
        val numbers = name.split(' ').filter { word -> word.isNotEmpty() && word.all { it.isDigit() } }
        if (wantedNumbers.isEmpty()) return false
        if (numbers.isNotEmpty()) return wantedNumbers.none { it in numbers }
        return wantedWords.size > 1 && wantedWords.last() in SEQUEL_NUMBERS && name == wantedWords.dropLast(1).joinToString(" ")
    }

    private fun yearScore(wanted: Int?, actual: Int?): Double {
        if (wanted == null || actual == null) return 0.0
        return when (abs(wanted - actual)) {
            0 -> SAME_YEAR_BOOST
            1 -> NEAR_YEAR_BOOST
            else -> -WRONG_YEAR_PENALTY
        }
    }

    /** Only a tiebreak: ln(1 + popularity) keeps a blockbuster from beating a better title match. */
    private fun popularityBoost(popularity: Double): Double =
        if (popularity.isNaN() || popularity <= 0.0) 0.0 else min(ln(1.0 + popularity) * POPULARITY_WEIGHT, MAX_POPULARITY_BOOST)
}
