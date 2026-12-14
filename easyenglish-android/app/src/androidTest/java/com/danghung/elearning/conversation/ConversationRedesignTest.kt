package com.danghung.elearning.conversation

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.danghung.elearning.R
import com.danghung.elearning.databinding.DialogConversationBinding
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ConversationRedesignTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val scenarios = listOf(
        Scenario("cafe", "Ở quán cà phê", "staff", "Gọi món và hỏi giá.", "Hello!", listOf(
            Objective("order", "Gọi một đồ uống"), Objective("customize", "Nêu một yêu cầu riêng"),
            Objective("price", "Hỏi giá hoặc thanh toán"))),
        Scenario("directions", "Hỏi đường", "local", "Tìm đường.", "Hello!", emptyList()),
        Scenario("hotel", "Nhận phòng khách sạn", "receptionist", "Nhận phòng.", "Hello!", emptyList()),
        Scenario("shopping", "Mua sắm", "staff", "Mua sắm.", "Hello!", emptyList()),
        Scenario("interview", "Phỏng vấn công việc", "interviewer", "Phỏng vấn.", "Hello!", emptyList())
    )

    @Test fun catalogWrapsAtLargeFontsAndAllScenarioRowsAreTappable() {
        instrumentation.runOnMainSync {
            for (widthDp in listOf(320, 412)) for (scale in listOf(1f, 1.3f, 1.6f)) {
                val config = Configuration(instrumentation.targetContext.resources.configuration).apply { fontScale = scale }
                val context = ContextThemeWrapper(instrumentation.targetContext.createConfigurationContext(config), R.style.Theme_ELearning)
                val ui = ConversationViews(context)
                val column = ui.column().apply { setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(8)) }
                val state = ConversationState(catalog = Catalog(scenarios, listOf("EASY", "MEDIUM", "HARD"), "test"))
                var selectedScenario = ""
                var selectedLevel = ""
                ConversationCatalogView(context).render(column, state, "EASY",
                    onLevel = { selectedLevel = it }, onScenario = { selectedScenario = it.id }, onOpen = {})
                column.measure(
                    View.MeasureSpec.makeMeasureSpec(ui.dp(widthDp), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                column.layout(0, 0, column.measuredWidth, column.measuredHeight)
                assertTextFits(column)
                for (scenario in scenarios) {
                    val row = column.findViewWithTag<View>("conversation-scenario-${scenario.id}")
                    assertNotNull(row)
                    assertTrue(row.performClick())
                    assertEquals(scenario.id, selectedScenario)
                }
                column.findViewWithTag<View>("conversation-level-HARD").performClick()
                assertEquals("HARD", selectedLevel)
                assertTrue(column.findViewWithTag<View>("conversation-level-EASY").isSelected)
                if (widthDp == 412 && scale == 1f) capture(column, "conversation-redesign-catalog.png")
            }
        }
    }

    @Test fun taskSheetIncludesEveryObjectiveAndStartsOnlyOnExplicitTap() {
        instrumentation.runOnMainSync {
            val context = ContextThemeWrapper(instrumentation.targetContext, R.style.Theme_ELearning)
            var started = false
            val sheet = ConversationScenarioSheet(context, scenarios.first(), "MEDIUM") { started = true }
            val content = sheet.findViewById<ViewGroup>(com.google.android.material.R.id.design_bottom_sheet)!!
            val width = (360 * context.resources.displayMetrics.density).toInt()
            content.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            content.layout(0, 0, content.measuredWidth, content.measuredHeight)
            val labels = allViews(content).filterIsInstance<TextView>().map { it.text.toString() }
            scenarios.first().objectives.forEach { assertTrue(labels.contains(it.label)) }
            assertTrue(labels.contains("Vừa · 5–10 lượt"))
            assertFalse(started)
            assertTextFits(content)
            capture(content, "conversation-redesign-tasks.png")
            content.findViewWithTag<View>("conversation-start-scenario").performClick()
            assertTrue(started)
        }
    }

    @Test fun voiceControlsWrapWithoutClippingAtLargeFonts() {
        instrumentation.runOnMainSync {
            for (scale in listOf(1f, 1.3f, 1.6f)) {
                val config = Configuration(instrumentation.targetContext.resources.configuration).apply { fontScale = scale }
                val context = ContextThemeWrapper(instrumentation.targetContext.createConfigurationContext(config), R.style.Theme_ELearning)
                val b = DialogConversationBinding.inflate(android.view.LayoutInflater.from(context))
                b.voiceControls.visibility = View.VISIBLE
                b.voiceStage.visibility = View.VISIBLE
                b.taskPanel.visibility = View.VISIBLE
                val ui = ConversationViews(context)
                ui.bubble(b.conversationContent, "Sure! Would you like it hot or iced?", true, "AI Partner", true) {}
                ui.bubble(b.conversationContent, "I'd like a coffee, please.", false, "Bạn", true) {}
                b.root.measure(View.MeasureSpec.makeMeasureSpec(ui.dp(320), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(ui.dp(880), View.MeasureSpec.EXACTLY))
                b.root.layout(0, 0, b.root.measuredWidth, b.root.measuredHeight)
                assertTextFits(b.root)
                for (index in 0 until b.conversationContent.childCount) {
                    val bubble = b.conversationContent.getChildAt(index)
                    assertTrue("Speech bubble exceeds the transcript edge", bubble.right <= b.conversationContent.width)
                }
                assertTrue(b.conversationScroll.height >= ui.dp(100))
                assertTrue(b.conversationMic.width >= ui.dp(48))
                assertTrue(b.conversationType.height >= ui.dp(48))
                assertTrue(b.conversationEnd.height >= ui.dp(48))
                if (scale == 1f) capture(b.root, "conversation-redesign-voice-layout.png")
            }
        }
    }

    private fun allViews(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { allViews(view.getChildAt(it)) } else emptyList()

    private fun assertTextFits(view: View) {
        if (view.visibility == View.GONE) return
        if (view is TextView && view.text.isNotEmpty()) {
            val layout = view.layout
            assertNotNull("Missing text layout: ${view.text}", layout)
            assertTrue("Clipped vertically: ${view.text}", layout.height <= view.height - view.compoundPaddingTop - view.compoundPaddingBottom)
            for (line in 0 until layout.lineCount) {
                assertEquals("Ellipsized: ${view.text}", 0, layout.getEllipsisCount(line))
                // getLineWidth includes the trailing wrap space; getLineMax measures visible content.
                assertTrue("Clipped horizontally (${layout.getLineMax(line)}/${layout.width}): ${view.text}",
                    layout.getLineMax(line) <= layout.width + 1f)
            }
        }
        if (view is ViewGroup) for (index in 0 until view.childCount) assertTextFits(view.getChildAt(index))
    }

    private fun capture(view: View, name: String) {
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val folder = File(instrumentation.targetContext.filesDir, "test-artifacts").apply { mkdirs() }
        File(folder, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
}
