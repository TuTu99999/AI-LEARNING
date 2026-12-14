package com.danghung.elearning.model

import com.danghung.elearning.api.res.IELTSSpeakingRes
import java.io.Serializable

/** Navigate first; the Detail screen owns the optional feedback request. */
data class ReviewDetailRequest(
    val userExamPartId: Long,
    val requestFeedback: Boolean = true,
    val speakingScore: IELTSSpeakingRes? = null
) : Serializable
