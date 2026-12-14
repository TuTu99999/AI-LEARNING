package com.danghung.elearning.dictation

import java.text.Normalizer
import java.util.Locale

data class DictationSentence(val text: String, val translation: String)
data class DictationLesson(val id: String, val title: String, val topic: String, val level: String, val description: String, val sentences: List<DictationSentence>, val archived: Boolean = false)
data class DictationSnapshot(val lessonId: String, val answers: List<String>, val checked: List<Boolean>,
    val firstAnswers: List<String?>, val assisted: List<Boolean>, val index: Int, val revision: Long)
data class DictationAttempt(val id: String, val state: DictationSnapshot, val updatedAt: Long = System.currentTimeMillis(),
    val syncedRevision: Long = 0, val conflict: Boolean = false) {
    val pending get() = state.revision > syncedRevision
    val completed get() = state.checked.all { it }
}
data class DictationRemote(val id: String, val state: DictationSnapshot, val updatedAt: String,
    val firstAccuracy: Int, val currentAccuracy: Int, val completed: Boolean)
data class DictationToken(val expected: String, val actual: String, val kind: String)
data class DictationResult(val accuracy: Int, val correct: Int, val expectedCount: Int, val tokens: List<DictationToken>)

/** Practice feedback exposes only the learner's words; missing answers stay hidden. */
object DictationFeedback {
    data class Word(val label: String, val kind: String)
    fun words(result: DictationResult) = result.tokens.map { token ->
        Word(if (token.kind == "MISSING") "____" else token.actual, token.kind)
    }
}

object DictationGrader {
    private val contractions = mapOf("i'm" to "i am", "it's" to "it is", "that's" to "that is", "we're" to "we are",
        "you're" to "you are", "they're" to "they are", "don't" to "do not", "doesn't" to "does not", "didn't" to "did not",
        "can't" to "cannot", "won't" to "will not", "isn't" to "is not", "aren't" to "are not", "i'll" to "i will",
        "we'll" to "we will", "you'll" to "you will", "i've" to "i have", "we've" to "we have")
    fun words(text: String?): List<String> = Regex("[a-z0-9]+(?:'[a-z]+)?").findAll(
        Normalizer.normalize(text.orEmpty(), Normalizer.Form.NFKC).lowercase(Locale.ROOT).replace('’', '\'').replace('‘', '\''))
        .flatMap { (contractions[it.value] ?: it.value).split(" ").asSequence() }.toList()
    fun grade(expected: String, actual: String?): DictationResult {
        val a = words(expected); val b = words(actual)
        val d = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in 0..a.size) d[i][b.size] = a.size - i
        for (j in 0..b.size) d[a.size][j] = b.size - j
        for (i in a.lastIndex downTo 0) for (j in b.lastIndex downTo 0) d[i][j] = minOf(d[i + 1][j] + 1, d[i][j + 1] + 1,
            d[i + 1][j + 1] + if (a[i] == b[j]) 0 else 1)
        var i = 0; var j = 0; var correct = 0
        val result = mutableListOf<DictationToken>()
        while (i < a.size || j < b.size) {
            if (i < a.size && j < b.size && d[i][j] == d[i + 1][j + 1] + if (a[i] == b[j]) 0 else 1) {
                val same = a[i] == b[j]; if (same) correct++
                result.add(DictationToken(a[i++], b[j++], if (same) "CORRECT" else "WRONG"))
            } else if (i < a.size && d[i][j] == d[i + 1][j] + 1) result.add(DictationToken(a[i++], "", "MISSING"))
            else result.add(DictationToken("", b[j++], "EXTRA"))
        }
        return DictationResult(if (a.isEmpty() && b.isEmpty()) 100 else Math.round(100f * correct / maxOf(a.size, b.size)), correct, a.size, result)
    }
    fun accuracy(lesson: DictationLesson, state: DictationSnapshot, first: Boolean): Int = Math.round(lesson.sentences.mapIndexed { index, sentence ->
        if (!first && !state.checked[index]) 0 else grade(sentence.text, if (first) state.firstAnswers[index] else state.answers[index]).accuracy
    }.average().toFloat())
}
