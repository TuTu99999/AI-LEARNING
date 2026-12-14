package com.danghung.elearning.learning

import android.view.View
import android.widget.TextView
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.ViewGroup
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.danghung.elearning.R
import com.danghung.elearning.view.activity.HomeActivity
import com.danghung.elearning.view.dialog.ScoreResultDialog
import com.danghung.elearning.view.fragment.SpeakingFragment
import com.danghung.elearning.viewmodel.SpeakingVM
import com.danghung.elearning.api.res.EvaluationJobRes
import com.danghung.elearning.databinding.ViewScoreResultBinding
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScoreResultDialogTest {
    @Test fun resultButtonsStayCompactAndTextFitsAtLargeFonts() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            for (width in listOf(280, 360)) for (scale in listOf(1f, 1.6f)) {
                val configuration = Configuration(instrumentation.targetContext.resources.configuration).apply { fontScale = scale }
                val context = ContextThemeWrapper(instrumentation.targetContext.createConfigurationContext(configuration), R.style.Theme_ELearning)
                val b = ViewScoreResultBinding.inflate(LayoutInflater.from(context))
                b.tvResultTitle.text = "Kết quả Speaking"
                b.tvBandScore.text = "5.0"
                b.tvReviewStatus.visibility = View.VISIBLE
                b.btnRequestFeedback.visibility = View.VISIBLE
                val density = context.resources.displayMetrics.density
                b.root.measure(View.MeasureSpec.makeMeasureSpec((width * density).toInt(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec((700 * density).toInt(), View.MeasureSpec.AT_MOST))
                b.root.layout(0, 0, b.root.measuredWidth, b.root.measuredHeight)
                for (button in listOf(b.btnDone, b.btnRequestFeedback)) {
                    assertTrue("Button must be at least 48dp", button.height >= 48 * density)
                    assertTrue("Button grew like the old bitmap background: ${button.height / density}dp", button.height <= 64 * density)
                }
                assertEquals(Color.rgb(22, 163, 74), b.btnDone.backgroundTintList!!.defaultColor)
                assertTrue("Normal dialog should be compact", b.root.height <= (if (scale == 1f) 500 else 650) * density)
                assertTextFits(b.root)
                if (width == 360 && scale == 1f) {
                    val bitmap = Bitmap.createBitmap(b.root.width, b.root.height, Bitmap.Config.ARGB_8888)
                    b.root.draw(Canvas(bitmap))
                    val file = context.filesDir.resolve("test-artifacts/score-result-compact.png")
                    file.parentFile!!.mkdirs()
                    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bitmap.recycle()
                }
            }
        }
    }

    private fun assertTextFits(view: View) {
        if (view.visibility == View.GONE) return
        if (view is TextView && view.text.isNotEmpty()) {
            assertTrue("Text clipped vertically: ${view.text}", view.layout.height <= view.height - view.compoundPaddingTop - view.compoundPaddingBottom)
            for (line in 0 until view.lineCount) {
                assertEquals(0, view.layout.getEllipsisCount(line))
                assertTrue("Text clipped horizontally: ${view.text}", view.layout.getLineMax(line) <= view.layout.width + 1f)
            }
        }
        if (view is ViewGroup) for (i in 0 until view.childCount) assertTextFits(view.getChildAt(i))
    }

    @Test fun lateSpeakingCallbacksCannotOpenUiAfterItsViewHasGone() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val fragment = SpeakingFragment()
            fragment.apiSuccess(SpeakingVM.SPEAKING_RESULT,
                EvaluationJobRes("late", skill = "speaking", status = "COMPLETED"))
            // Previously these accessed the removed screen/activity and could show
            // an error over the next screen, or crash on an uninitialized callback.
            fragment.apiError(SpeakingVM.SPEAKING_RESULT, 500, null)
            fragment.apiError(SpeakingVM.SPEAKING_RESULT, 999, null)
        }
    }

    @Test fun provisionalScoreNeverLocksReviewOrDoneForEitherSkill() {
        ActivityScenario.launch(HomeActivity::class.java).use { activity ->
            activity.onActivity { host ->
                for (skill in listOf("Speaking", "Writing")) {
                    var reviews = 0
                    var done = 0
                    val dialog = ScoreResultDialog(host, skill, 6.0,
                        onRequestFeedback = { reviews++ }, awaitingFinalScore = true,
                        onDone = { done++ })
                    dialog.show()
                    val review = dialog.findViewById<TextView>(R.id.btnRequestFeedback)!!
                    val exit = dialog.findViewById<TextView>(R.id.btnDone)!!
                    assertEquals("Review", review.text.toString())
                    assertEquals("Done", exit.text.toString())
                    assertEquals(View.VISIBLE, review.visibility)
                    assertTrue(review.isEnabled)
                    assertTrue(exit.isEnabled)
                    assertEquals(View.VISIBLE, dialog.findViewById<View>(R.id.tvReviewStatus)!!.visibility)
                    // A passive reviewer update must not request detailed feedback.
                    dialog.updateResult(skill, 6.5, "AI band", false)
                    assertEquals("6.5", dialog.findViewById<TextView>(R.id.tvBandScore)!!.text.toString())
                    assertEquals(0, reviews)
                    exit.performClick()
                    exit.performClick()
                    review.performClick()
                    assertEquals(1, done)
                    assertEquals(0, reviews)
                    assertFalse(dialog.isShowing)
                    dialog.updateResult(skill, 7.0, "AI band", false)
                    assertFalse("Late result must not reopen a dismissed dialog", dialog.isShowing)
                }
            }
        }
    }

    @Test fun reviewIsAvailableBeforeReviewerFinishesAndSubmitsOnlyOnce() {
        ActivityScenario.launch(HomeActivity::class.java).use { activity ->
            activity.onActivity { host ->
                for (skill in listOf("Writing", "Speaking")) {
                    var reviews = 0
                    var done = 0
                    val dialog = ScoreResultDialog(host, skill, 5.5,
                        onRequestFeedback = { reviews++ }, awaitingFinalScore = true, onDone = { done++ })
                    dialog.show()
                    val review = dialog.findViewById<View>(R.id.btnRequestFeedback)!!
                    review.performClick()
                    review.performClick()
                    dialog.findViewById<View>(R.id.btnDone)!!.performClick()
                    assertEquals(1, reviews)
                    assertEquals(0, done)
                    assertFalse(dialog.isShowing)
                }
            }
        }
    }

    @Test fun backBehavesLikeDoneWithoutRequestingFeedback() {
        ActivityScenario.launch(HomeActivity::class.java).use { activity ->
            var reviews = 0
            var done = 0
            lateinit var dialog: ScoreResultDialog
            activity.onActivity { host ->
                dialog = ScoreResultDialog(host, "Speaking", 6.0,
                    onRequestFeedback = { reviews++ }, awaitingFinalScore = true, onDone = { done++ })
                dialog.show()
                dialog.cancel()
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            activity.onActivity {
                assertEquals(1, done)
                assertEquals(0, reviews)
                assertFalse(dialog.isShowing)
            }
        }
    }

    @Test fun readingAndListeningKeepTheirSingleDoneAction() {
        ActivityScenario.launch(HomeActivity::class.java).use { activity ->
            activity.onActivity { host ->
                for (skill in listOf("Reading", "Listening")) {
                    var done = 0
                    val dialog = ScoreResultDialog(host, skill, 7.0, onDone = { done++ })
                    dialog.show()
                    assertEquals(View.GONE, dialog.findViewById<View>(R.id.btnRequestFeedback)!!.visibility)
                    dialog.findViewById<View>(R.id.btnDone)!!.performClick()
                    assertEquals(1, done)
                }
            }
        }
    }
}
