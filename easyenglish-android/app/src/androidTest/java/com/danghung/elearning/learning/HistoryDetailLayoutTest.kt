package com.danghung.elearning.learning

import android.text.Layout
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.danghung.elearning.R
import com.danghung.elearning.evaluation.HistoryDetailText
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HistoryDetailLayoutTest {
    @Test fun feedbackRendersInsideTheFullScreenWidth() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = ContextThemeWrapper(InstrumentationRegistry.getInstrumentation().targetContext, R.style.Theme_ELearning)
            val root = LayoutInflater.from(context).inflate(R.layout.fragment_speaking_history, FrameLayout(context), false)
            val body = root.findViewById<TextView>(R.id.tvCriteria)
            HistoryDetailText.enableCopy(body)
            body.text = "Lexical Resource: 6.5\nBand 6.5. Bạn dùng được từ vựng theo chủ đề khá chính xác như “practical classes”, “cooking mode”, “spare parts” và “stronger materials”, đồng thời có khả năng diễn đạt nguyên nhân và lợi ích. Tuy vậy, vốn từ vẫn thiên về từ quen thuộc và chưa thường xuyên có cách diễn đạt linh hoạt hoặc tự nhiên ở Part 3. Với chủ đề đồ vật/công nghệ, hãy luyện các cụm như “planned obsolescence”, “durable materials”, “repairability” và “consumer demand”, rồi dùng chúng trong câu trả lời có ví dụ.\n\nGrammatical Range & Accuracy: 6.0\nBạn sử dụng nhiều cấu trúc như mệnh đề nguyên nhân, điều kiện và quan hệ, nhưng vẫn có lỗi rõ ràng. Hãy luyện thêm cách phát triển ý và đưa ra ví dụ phù hợp."
            val width = (360 * context.resources.displayMetrics.density).toInt()
            val height = (760 * context.resources.displayMetrics.density).toInt()
            root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, width, height)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bitmap))
            val artifact = context.filesDir.resolve("test-artifacts/detail-justification.png")
            check(artifact.parentFile!!.isDirectory || artifact.parentFile!!.mkdirs())
            artifact.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            bitmap.recycle()
            val textLayout = body.layout
            Log.i("DetailLayout", "type=${textLayout.javaClass.simpleName}; parent=$width; text=${body.width}; padding=${body.totalPaddingLeft},${body.totalPaddingRight}; scroll=${body.scrollX}")
            for (line in 0 until textLayout.lineCount) {
                val start = textLayout.getLineStart(line)
                val end = textLayout.getLineEnd(line)
                val segment = body.text.subSequence(start, end).toString()
                Log.i("DetailLayout", "line=$line right=${textLayout.getLineRight(line)} width=${textLayout.width}")
                assertTrue("Text overflows its container on line $line", textLayout.getLineRight(line) <= textLayout.width + 1f)
                if (line < textLayout.lineCount - 1 && !segment.endsWith('\n') && segment.trim().contains(' ')) {
                    assertEquals("Wrapped line must reach the right edge", textLayout.width.toFloat(), textLayout.getLineRight(line), 1f)
                }
            }
        }
    }

    @Test fun allFourDetailsJustifyLongFeedbackWithoutTruncation() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = ContextThemeWrapper(InstrumentationRegistry.getInstrumentation().targetContext, R.style.Theme_ELearning)
            val inflater = LayoutInflater.from(context)
            val layouts = listOf(
                R.layout.item_reading_history to listOf(R.id.tvQuestion, R.id.tvExplain),
                R.layout.item_listening_history to listOf(R.id.tvExplain),
                R.layout.item_writing_history to listOf(R.id.tvAnswer, R.id.tvCriteria, R.id.tvDetailedFeedback, R.id.tvExaminerFeedback),
                R.layout.fragment_speaking_history to listOf(R.id.tvCriteria, R.id.tvFeedback)
            )
            val feedback = (1..25).joinToString("\n\n") { "Đoạn $it. Bạn cần phát triển ý rõ hơn, sử dụng ví dụ phù hợp và liên kết các câu trả lời một cách tự nhiên." }
            for ((layout, ids) in layouts) {
                val root = inflater.inflate(layout, FrameLayout(context), false)
                for (id in ids) {
                    val body = root.findViewById<TextView>(id)
                    assertEquals(Layout.JUSTIFICATION_MODE_INTER_WORD, body.justificationMode)
                    body.text = feedback
                    // A narrow device and larger text must still expose the final paragraph.
                    body.textSize = 20f
                    body.measure(View.MeasureSpec.makeMeasureSpec((280 * context.resources.displayMetrics.density).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                    body.layout(0, 0, body.measuredWidth, body.measuredHeight)
                    assertTrue("Long feedback was truncated in layout $layout", body.layout.getLineEnd(body.lineCount - 1) == feedback.length)
                    assertTrue(body.measuredHeight >= body.layout.height + body.compoundPaddingTop + body.compoundPaddingBottom)
                    for (line in 0 until body.lineCount) {
                        assertTrue("A feedback line overflowed in layout $layout", body.layout.getLineRight(line) <= body.layout.width + 1f)
                    }
                }
            }
        }
    }
}
