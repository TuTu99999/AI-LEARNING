package com.dxh.Elearning.dictation;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DictationGraderTest {
    @Test void ambiguousPartialAnswersAlignAtTheStartOfTheSentence() {
        var result=DictationGrader.grade("she walks to work in the morning today", "hi i'am");
        assertEquals("hi",result.tokens().get(0).actual());
        assertEquals("i'am",result.tokens().get(1).actual());
        assertEquals("WRONG",result.tokens().get(0).kind());
        assertEquals("MISSING",result.tokens().get(2).kind());
    }
    @Test void punctuationCaseAndContractionsAreNormalised() {
        assertEquals(100, DictationGrader.grade("I'm ready, don't worry!", "I AM ready do not worry").accuracy());
        assertEquals(100, DictationGrader.grade("We’re here.", "we are here").accuracy());
        assertEquals(100, DictationGrader.grade("a well-known place", "a well known place").accuracy());
    }
    @Test void alignmentDistinguishesMissingWrongAndExtraWords() {
        var missing = DictationGrader.grade("the train is late", "the train late");
        assertEquals(75, missing.accuracy());
        assertTrue(missing.tokens().stream().anyMatch(t -> t.kind().equals("MISSING") && t.expected().equals("is")));
        var wrong = DictationGrader.grade("the train is late", "the bus is late");
        assertEquals(75, wrong.accuracy());
        assertTrue(wrong.tokens().stream().anyMatch(t -> t.kind().equals("WRONG") && t.actual().equals("bus")));
        assertEquals(80, DictationGrader.grade("the train is late", "the train is very late").accuracy());
    }
    @Test void blankAnswersAndRepetitionCannotEarnFreePoints() {
        assertEquals(0, DictationGrader.grade("a good day", "").accuracy());
        assertEquals(0, DictationGrader.grade("a good day", null).accuracy());
        assertEquals(0, DictationGrader.grade("a good day", "!!!").accuracy());
        assertTrue(DictationGrader.grade("a good day", "a good day day day day").accuracy() < 100);
    }
}
