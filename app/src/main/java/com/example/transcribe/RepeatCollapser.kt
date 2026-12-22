package com.example.transcribe

/**
 * Removes the speech model's loops: back-to-back copies of the same phrase.
 * "Okay. Okay. Okay." -> "Okay."   "I'll pay. I'll pay." -> "I'll pay."
 * Comparison ignores case and punctuation; the first copy is kept as written.
 */
object RepeatCollapser {
    private const val MAX_PHRASE_WORDS = 12
    private val SPACES = Regex("\\s+")

    fun collapse(text: String): String {
        val words = text.split(SPACES).filter { it.isNotBlank() }.toMutableList()
        var changed = true
        while (changed) {
            changed = false
            for (n in MAX_PHRASE_WORDS downTo 1) {
                if (removeRepeatsOfLength(words, n)) changed = true
            }
        }
        return words.joinToString(" ")
    }

    /** Drops the second copy wherever a phrase of [n] words is immediately repeated. */
    private fun removeRepeatsOfLength(words: MutableList<String>, n: Int): Boolean {
        var changed = false
        var i = 0
        while (i + 2 * n <= words.size) {
            if ((0 until n).all { normalize(words[i + it]) == normalize(words[i + n + it]) }) {
                repeat(n) { words.removeAt(i + n) }
                changed = true
            } else {
                i++
            }
        }
        return changed
    }

    private fun normalize(word: String) = word.lowercase().trim { !it.isLetterOrDigit() }
}
