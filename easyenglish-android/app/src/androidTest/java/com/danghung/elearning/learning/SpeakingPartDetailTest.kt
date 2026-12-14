package com.danghung.elearning.learning

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.danghung.elearning.R
import com.danghung.elearning.evaluation.SpeakingPartCard
import com.danghung.elearning.evaluation.SpeakingHistoryPresentation
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SpeakingPartDetailTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun eachTranscriptIsFollowedByOnlyItsOwnFourComments() {
        instrumentation.runOnMainSync {
            val context = ContextThemeWrapper(instrumentation.targetContext, R.style.Theme_ELearning)
            val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            for (part in listOf("part1", "part2", "part3")) {
                column.addView(SpeakingPartCard.create(column, part, "Question for $part", "Answer for $part",
                    SpeakingHistoryPresentation.criterionLabels.mapValues { "Nhận xét $part: ${it.key}. Hãy phát triển câu trả lời và thêm ví dụ cụ thể." }, ""))
            }
            for (index in 0..2) {
                val part = "part${index + 1}"
                val card = column.getChildAt(index)
                val labels = texts(card)
                assertEquals("Part ${index + 1}", labels.first())
                assertTrue(labels.indexOf("Answer for $part") < labels.indexOf("Nhận xét"))
                assertEquals(4, labels.count { it.startsWith("Nhận xét $part:") })
                assertFalse(labels.any { text -> (1..3).any { it != index + 1 && text.startsWith("Nhận xét part$it:") } })
            }
            val width = (360 * context.resources.displayMetrics.density).toInt()
            column.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            column.layout(0, 0, width, column.measuredHeight)
            val bitmap = Bitmap.createBitmap(width, column.height, Bitmap.Config.ARGB_8888)
            column.draw(Canvas(bitmap))
            val file = context.filesDir.resolve("test-artifacts/speaking-parts-detail.png")
            file.parentFile!!.mkdirs()
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }

    @Test fun writingBadgesWrapAndStayReadableOnSmallScreensWithLargeFonts() {
        instrumentation.runOnMainSync {
            for (scale in listOf(1f, 1.6f)) {
                val config = Configuration(instrumentation.targetContext.resources.configuration).apply { fontScale = scale }
                val context = ContextThemeWrapper(instrumentation.targetContext.createConfigurationContext(config), R.style.Theme_ELearning)
                val root = LayoutInflater.from(context).inflate(R.layout.item_writing_history, null)
                val task = root.findViewById<TextView>(R.id.tvTaskLabel).apply { text = "TASK 1" }
                val band = root.findViewById<TextView>(R.id.tvAiScore).apply { text = "AI Band 5.5" }
                val width = (280 * context.resources.displayMetrics.density).toInt()
                root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                root.layout(0, 0, width, root.measuredHeight)
                for (badge in listOf(task, band)) {
                    assertEquals(badge.text.length, badge.layout.getLineEnd(badge.lineCount - 1))
                    assertTrue(badge.layout.height <= badge.height - badge.compoundPaddingTop - badge.compoundPaddingBottom)
                    assertTrue(badge.right <= (badge.parent as View).width)
                    for (line in 0 until badge.lineCount) assertEquals(0, badge.layout.getEllipsisCount(line))
                }
                if (band.top == task.top) assertTrue("Badges overlap", band.left >= task.right)
            }
        }
    }

    private fun texts(view: View): List<String> =
        (if (view is TextView) listOf(view.text.toString()) else emptyList()) +
            (if (view is ViewGroup) (0 until view.childCount).flatMap { texts(view.getChildAt(it)) } else emptyList())
}
