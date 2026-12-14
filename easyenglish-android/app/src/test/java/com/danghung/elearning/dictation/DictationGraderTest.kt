package com.danghung.elearning.dictation

import org.junit.Assert.*
import org.junit.Test

class DictationGraderTest {
    @Test fun partialWrongAnswerStartsOnTheLeft() {
        val result = DictationGrader.grade("she walks to work in the morning today", "hi i'am")
        assertEquals(listOf("hi", "i'am"), result.tokens.take(2).map { it.actual })
        assertTrue(result.tokens.drop(2).all { it.kind == "MISSING" })
    }
    @Test fun feedbackDoesNotRevealMissingOrIncorrectAnswers() {
        val result = DictationGrader.grade("the train is late", "the bus late")
        val words = DictationFeedback.words(result)
        assertTrue(words.any { it.label == "____" && it.kind == "MISSING" })
        assertTrue(words.any { it.label == "bus" && it.kind == "WRONG" })
        assertFalse(words.any { it.label == "train" || it.label == "is" })
        assertEquals(listOf("the", "late"), words.filter { it.kind == "CORRECT" }.map { it.label })
        val extra = DictationFeedback.words(DictationGrader.grade("the train is late", "the train is very late"))
        assertTrue(extra.any { it.kind == "EXTRA" && it.label == "very" })
    }
    @Test fun punctuationAndContractions() {
        assertEquals(100, DictationGrader.grade("I'm ready, don't worry!", "I AM ready do not worry").accuracy)
        assertEquals(100, DictationGrader.grade("We’re here.", "we are here").accuracy)
        assertEquals(100, DictationGrader.grade("a well-known place", "a well known place").accuracy)
    }
    @Test fun wordAlignment() {
        val missing = DictationGrader.grade("the train is late", "the train late")
        assertEquals(75, missing.accuracy); assertTrue(missing.tokens.any { it.kind == "MISSING" && it.expected == "is" })
        val wrong = DictationGrader.grade("the train is late", "the bus is late")
        assertEquals(75, wrong.accuracy); assertTrue(wrong.tokens.any { it.kind == "WRONG" && it.actual == "bus" })
        assertEquals(80, DictationGrader.grade("the train is late", "the train is very late").accuracy)
        assertEquals(0, DictationGrader.grade("a good day", "!!!").accuracy)
    }
    @Test fun summaryPreservesFirstAnswerAndAssistance() {
        val lesson = DictationLesson("x", "X", "T", "EASY", "", listOf(DictationSentence("a good day", "")))
        val state = DictationSnapshot("x", listOf("a good day"), listOf(true), listOf(""), listOf(true), 0, 2)
        assertEquals(100, DictationGrader.accuracy(lesson, state, false)); assertEquals(0, DictationGrader.accuracy(lesson, state, true))
    }
}
