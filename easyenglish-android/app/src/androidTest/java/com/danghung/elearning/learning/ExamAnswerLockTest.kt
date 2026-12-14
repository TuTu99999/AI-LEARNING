package com.danghung.elearning.learning

import android.view.ContextThemeWrapper
import android.widget.FrameLayout
import android.widget.RadioButton
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.danghung.elearning.R
import com.danghung.elearning.api.req.AnswerRLPartReq
import com.danghung.elearning.api.res.QuestionRes
import com.danghung.elearning.view.adapter.ReadingAdapter
import com.danghung.elearning.view.adapter.ListeningAdapter
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExamAnswerLockTest {
    @Test fun listeningRetainsItsAnswerWhenSubmissionIsLocked() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = ContextThemeWrapper(InstrumentationRegistry.getInstrumentation().targetContext, R.style.Theme_ELearning)
            val submitted = mutableListOf<AnswerRLPartReq>()
            val question = QuestionRes(1, 1, "LISTENING", false, "Question", null, null, 1.0, 11,
                listOf(QuestionRes.OptionRes(11, "First"), QuestionRes.OptionRes(12, "Second")), "Section 1", null, null)
            val adapter = ListeningAdapter(listOf(question), object : ListeningAdapter.OnListeningListener {
                override fun onAnswerSelected(answer: AnswerRLPartReq) { submitted.add(answer) }
                override fun onPlayClicked(position: Int, audioUrl: String) {}
            })
            val holder = adapter.onCreateViewHolder(FrameLayout(context), adapter.getItemViewType(0))
            adapter.onBindViewHolder(holder, 0)
            val first = holder.itemView.findViewById<RadioButton>(R.id.ansA)
            val second = holder.itemView.findViewById<RadioButton>(R.id.ansB)
            first.performClick()
            adapter.lockAnswers()
            adapter.onBindViewHolder(holder, 0)
            assertTrue(first.isChecked)
            assertFalse(first.isEnabled)
            assertFalse(second.isEnabled)
            second.performClick()
            assertEquals(1, submitted.size)
        }
    }

    @Test fun submittedAnswersStaySelectedAndCannotChangeWhileRetrying() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = ContextThemeWrapper(InstrumentationRegistry.getInstrumentation().targetContext, R.style.Theme_ELearning)
            val submitted = mutableListOf<AnswerRLPartReq>()
            val question = QuestionRes(1, 1, "READING", false, "Question", null, null, 1.0, 11,
                listOf(QuestionRes.OptionRes(11, "First"), QuestionRes.OptionRes(12, "Second")), "Section 1", null, null)
            val adapter = ReadingAdapter(listOf(question), object : ReadingAdapter.OnAnswerSelectedListener {
                override fun onAnswerSelected(answer: AnswerRLPartReq) { submitted.add(answer) }
            })
            val holder = adapter.onCreateViewHolder(FrameLayout(context), adapter.getItemViewType(0))
            adapter.onBindViewHolder(holder, 0)
            val first = holder.itemView.findViewById<RadioButton>(R.id.ansA)
            val second = holder.itemView.findViewById<RadioButton>(R.id.ansB)
            first.performClick()
            assertEquals(1, submitted.size)
            adapter.lockAnswers()
            adapter.onBindViewHolder(holder, 0)
            assertTrue(first.isChecked)
            assertFalse(first.isEnabled)
            assertFalse(second.isEnabled)
            second.performClick()
            assertEquals("A late input must not change the submitted answer", 1, submitted.size)
        }
    }
}
