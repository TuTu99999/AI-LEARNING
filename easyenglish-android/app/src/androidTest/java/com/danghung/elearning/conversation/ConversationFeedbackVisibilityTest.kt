package com.danghung.elearning.conversation

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.danghung.elearning.databinding.DialogConversationBinding
import com.danghung.elearning.view.activity.HomeActivity
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** A fixture replaces only the dialog's in-memory state; no account or saved data changes. */
@RunWith(AndroidJUnit4::class)
class ConversationFeedbackVisibilityTest {
    @Test @Suppress("UNCHECKED_CAST")
    fun completedFeedbackOpensFirstAndTranscriptAndRetryRemainAccessible() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(HomeActivity::class.java).use { activity ->
            lateinit var dialog: ConversationDialog
            activity.onActivity { host ->
                dialog = ConversationDialog().also { it.showNow(host.supportFragmentManager, "feedback-visibility-test") }
                val model = ViewModelProvider(dialog)[ConversationVM::class.java]
                (ConversationVM::class.java.getDeclaredField("work").apply { isAccessible = true }.get(model) as? Job)?.cancel()
                val result = AgentResult(listOf("Bạn đã nêu yêu cầu rõ ràng."),
                    listOf(Correction("turn1", "I want coffee.", "I'd like a coffee, please.", "Thêm lời đề nghị lịch sự.")),
                    emptyList(), null, false, "test")
                val scenario = Scenario("test", "Quán cà phê", "staff", "", "Hello! What would you like?", emptyList())
                val turns = (1..5).map { ConversationEvent("turn$it", "TURN", "I want coffee.", "Sure. Hot or iced?", null, result, null, "") }
                val finished = ConversationSession("fixture", "test", "EASY", "FINISHED",
                    turns + ConversationEvent("finish", "FINISH", "", "", null, result, null, ""), emptyList(), "", "", false, scenario = scenario)
                val mutable = ConversationVM::class.java.getDeclaredField("mutable").apply { isAccessible = true }.get(model) as MutableStateFlow<ConversationState>
                mutable.value = ConversationState(session = finished)
            }
            instrumentation.waitForIdleSync()
            activity.onActivity {
                val b = DialogConversationBinding.bind(dialog.requireView())
                val labels = texts(b.conversationContent)
                assertEquals("Nhận xét cuộc trò chuyện", labels.first().text.toString())
                assertTrue(labels.any { it.text.toString() == "Bạn đã nêu yêu cầu rõ ràng." || it.text.toString() == "✓ Bạn đã nêu yêu cầu rõ ràng." })
                assertEquals(0, b.conversationScroll.scrollY)
                assertEquals(View.GONE, b.voiceStage.visibility)
                assertEquals(View.GONE, b.voiceControls.visibility)
                labels.first { it.text.toString() == "Xem lại hội thoại" }.performClick()
                assertTrue(texts(b.conversationContent).any { it.text.toString() == "Hello! What would you like?" })
                texts(b.conversationContent).first { it.text.toString() == "← Quay lại nhận xét" }.performClick()
                texts(b.conversationContent).first { it.text.toString() == "Luyện lại câu này" }.performClick()
                assertEquals(View.VISIBLE, b.voiceControls.visibility)
                assertTrue(b.conversationMic.isEnabled)
                b.retryTarget.performClick()
                assertEquals(View.GONE, b.voiceControls.visibility)
                dialog.dismissNow()
            }
        }
    }

    private fun texts(view: View): List<TextView> = (if (view is TextView) listOf(view) else emptyList()) +
        (if (view is ViewGroup) (0 until view.childCount).flatMap { texts(view.getChildAt(it)) } else emptyList())
}
