package com.danghung.elearning.learning

import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class CatalogRequestTest {
    @Test fun returnsSuccessfulResult() = runBlocking {
        assertEquals(listOf("new lesson"), catalogRequest { listOf("new lesson") })
    }

    @Test fun stalledRequestBecomesRecoverableNetworkFailure() = runBlocking {
        try {
            catalogRequest(timeoutMillis = 30) { delay(1000); "late response" }
            fail("Expected catalog timeout")
        } catch (_: IOException) { }
    }

    @Test fun callerCancellationIsPreserved() = runBlocking {
        try {
            withTimeout(30) { catalogRequest(timeoutMillis = 1000) { delay(2000); "late response" } }
            fail("Expected caller cancellation")
        } catch (_: TimeoutCancellationException) { }
    }

    @Test fun serverConnectionFailureIsPreserved() = runBlocking {
        val original = IOException("Connection lost")
        try {
            catalogRequest<String> { throw original }
            fail("Expected connection failure")
        } catch (error: IOException) {
            assertEquals(original.javaClass, error.javaClass)
            assertEquals(original.message, error.message)
        }
    }
}
