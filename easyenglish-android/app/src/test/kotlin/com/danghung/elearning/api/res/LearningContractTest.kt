package com.danghung.elearning.api.res

import com.danghung.elearning.api.req.LookupReq
import com.danghung.elearning.api.req.ReviewRatingReq
import com.google.gson.Gson
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class LearningContractTest {
    private val gson = Gson()

    @Test fun ratingCarriesServerVersionAndRevealToken() {
        val json = JsonParser.parseString(gson.toJson(ReviewRatingReq(2, "test-attempt", "GOOD"))).asJsonObject
        assertEquals(setOf("reviewVersion", "attemptToken", "rating"), json.keySet())
        assertEquals(2, json["reviewVersion"].asInt)
        assertEquals("GOOD", json["rating"].asString)
    }

    @Test fun oneWordLookupKeepsOriginalCharacterOffsets() {
        val value = LookupReq(31, 5, 10, "began")
        assertEquals(value, gson.fromJson(gson.toJson(value), LookupReq::class.java))
    }

    @Test fun frontCardCanBeReadWithoutMeaningOrAnswer() {
        val value = gson.fromJson("""{"id":1,"term":"began","question":"Recall the meaning","options":[],"reviewVersion":2,"reviewCount":1,"state":"LEARNING"}""", ReviewCardRes::class.java)
        assertEquals("began", value.term)
        assertEquals(2, value.reviewVersion)
        assertEquals("LEARNING", value.state)
        assertNull(value.nextReviewAt)
    }
}
