package com.danghung.elearning.learning

import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

/** A dropped connection must not leave catalog refresh using the long AI request timeout. */
internal suspend fun <T : Any> catalogRequest(timeoutMillis: Long = 10_000, request: suspend () -> T): T =
    withTimeoutOrNull(timeoutMillis) { request() }
        ?: throw IOException("Không tải được danh sách trong thời gian cho phép. Hãy thử lại.")
