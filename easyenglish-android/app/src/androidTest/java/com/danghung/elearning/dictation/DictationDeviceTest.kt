package com.danghung.elearning.dictation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.danghung.elearning.CommonUtils
import com.danghung.elearning.api.ApiClient
import com.danghung.elearning.api.AuthApi
import com.danghung.elearning.api.req.AuthReq
import com.danghung.elearning.databinding.FragmentLearnBinding
import com.danghung.elearning.view.activity.HomeActivity
import com.danghung.elearning.view.fragment.*
import com.danghung.elearning.viewmodel.LoginVM
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class DictationDeviceTest {
    private var diagnostics: () -> String = { "" }
    private fun nodes(view: View): List<View> = listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { nodes(view.getChildAt(it)) } else emptyList()
    private fun await(label: String, test: () -> Boolean) {
        val limit = SystemClock.elapsedRealtime() + 35000
        while (SystemClock.elapsedRealtime() < limit) { if (test()) return; SystemClock.sleep(150) }
        fail("$label\n${diagnostics()}")
    }
    @Test fun fullDictationFlowWithAudioAndResume() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val username = InstrumentationRegistry.getArguments().getString("qaUsername") ?: error("Missing QA learner")
        require(username.startsWith("learning-eval-dictation-"))
        val preferences = CommonUtils.getInstance()
        val keys = listOf(LoginVM.KEY_TOKEN, LoginVM.KEY_REFRESH_TOKEN, "KEY_ONBOARDING_COMPLETED", SecurityFragment.KEY_LOGIN_FINGER)
        val previous = keys.associateWith { preferences.getPref(it) }
        val auth = ApiClient.retrofit.create(AuthApi::class.java).login(AuthReq(username, "LearningTest@123")).execute().body()!!.result!!
        try {
            preferences.clearPref(LoginVM.KEY_TOKEN); preferences.clearPref(LoginVM.KEY_REFRESH_TOKEN)
            preferences.clearPref(SecurityFragment.KEY_LOGIN_FINGER); preferences.savePref("KEY_ONBOARDING_COMPLETED", "true")
            ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
                await("Login ready") { var ready = false; scenario.onActivity { ready = it.supportFragmentManager.findFragmentByTag(LoginFragment.TAG)?.isResumed == true }; ready }
                scenario.onActivity { preferences.savePref(LoginVM.KEY_TOKEN, auth.accessToken!!); preferences.savePref(LoginVM.KEY_REFRESH_TOKEN, auth.refreshToken!!); it.showFragment(MenuFragment.TAG, MenuFragment.TYPE_LEARN, false) }
                var learn: FragmentLearnBinding? = null
                await("Learn ready") { scenario.onActivity { val menu = it.supportFragmentManager.findFragmentByTag(MenuFragment.TAG); val view = menu?.childFragmentManager?.findFragmentByTag(LearnFragment.TAG)?.view; if (view != null) learn = FragmentLearnBinding.bind(view) }; learn != null }
                SystemClock.sleep(900) // Wait for the existing menu/login fade before visual capture.
                await("Learn shows three recent exams") { var count = 0; scenario.onActivity { count = learn!!.rvHistoryExams.adapter?.itemCount ?: 0 }; count == 3 }
                scenario.onActivity { activity ->
                    val view = activity.window.decorView; val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888); view.draw(Canvas(bitmap))
                    val directory = File(activity.filesDir, "test-artifacts").apply { mkdirs() }
                    File(directory, "learn-dictation-layout.png").outputStream().use { output -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, output) }; bitmap.recycle()
                    learn!!.btnAllHistory.performClick()
                }
                await("Full history opens") { var ready = false; scenario.onActivity { activity ->
                    val menu = activity.supportFragmentManager.findFragmentByTag(MenuFragment.TAG)
                    val learnFragment = menu?.childFragmentManager?.findFragmentByTag(LearnFragment.TAG)
                    val historyDialog = learnFragment?.childFragmentManager?.findFragmentByTag("exam-history") as? androidx.fragment.app.DialogFragment
                    ready = historyDialog?.dialog?.isShowing == true
                    if (ready) historyDialog?.dismiss()
                }; ready }
                val catalogOpenedAt = SystemClock.elapsedRealtime()
                scenario.onActivity { learn!!.btnDictation.performClick() }
                fun root(): View? { var view: View? = null; scenario.onActivity { view = (it.supportFragmentManager.findFragmentByTag(MenuFragment.TAG)?.childFragmentManager?.findFragmentByTag(DictationDialog.TAG) as? DictationDialog)?.dialog?.window?.decorView }; return view }
                fun click(text: String) { scenario.onActivity { val view = root() ?: error("Dialog absent"); (nodes(view).filterIsInstance<TextView>().first { it.text.toString() == text && it.isEnabled }).performClick() } }
                fun has(text: String): Boolean { var value = false; scenario.onActivity { root()?.let { value = nodes(it).filterIsInstance<TextView>().any { node -> node.text.toString().contains(text) } } }; return value }
                fun capture(name: String) { scenario.onActivity { activity ->
                    val view = root()!!; val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888); view.draw(Canvas(bitmap))
                    val directory = File(activity.filesDir, "test-artifacts").apply { mkdirs() }
                    File(directory, name).outputStream().use { output -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, output) }; bitmap.recycle()
                } }
                diagnostics = {
                    capture("dictation-failure.png")
                    var texts = ""
                    scenario.onActivity { texts = root()?.let { nodes(it).filterIsInstance<TextView>().joinToString(" | ") { node -> "${node.text}[${node.isClickable}/${node.isEnabled}]" } }.orEmpty() }
                    texts
                }
                fun clickDescription(description: String) { scenario.onActivity { nodes(root()!!).first { it.contentDescription == description && it.isEnabled }.performClick() } }
                fun popup(label: String, dialogTitle: String? = null) {
                    val automation = instrumentation.uiAutomation
                    automation.serviceInfo = automation.serviceInfo.apply {
                        flags = flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                    }
                    await("Menu $label") {
                        val roots = listOfNotNull(automation.rootInActiveWindow) + automation.windows.sortedByDescending { it.layer }.mapNotNull { it.root }
                        val node = roots.asSequence().filter { root -> dialogTitle == null || root.findAccessibilityNodeInfosByText(dialogTitle).any { it.text?.toString() == dialogTitle } }
                            .flatMap { it.findAccessibilityNodeInfosByText(label).asSequence() }.firstOrNull { it.text?.toString() == label }
                        if (node == null) false else {
                            val bounds = android.graphics.Rect(); node.getBoundsInScreen(bounds)
                            if (bounds.isEmpty) false else {
                                val now = SystemClock.uptimeMillis()
                                listOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP).forEach { action ->
                                    android.view.MotionEvent.obtain(now, now + if (action == android.view.MotionEvent.ACTION_UP) 60 else 0, action, bounds.exactCenterX(), bounds.exactCenterY(), 0).also {
                                        instrumentation.sendPointerSync(it); it.recycle()
                                    }
                                }; true
                            }
                        }
                    }
                }
                await("Catalog loaded") { has("Một buổi sáng mới") }
                println("DICTATION_CATALOG_READY_MS=${SystemClock.elapsedRealtime() - catalogOpenedAt}")
                capture("dictation-catalog.png")
                // Select the intended lesson even after a previous run left an unfinished draft.
                scenario.onActivity {
                    val card = nodes(root()!!).first { it.tag == "lesson:easy-morning" }
                    val button = nodes(card).filterIsInstance<TextView>().first { it.text.toString().startsWith("Bắt đầu nghe") || it.text.toString().startsWith("Tiếp tục câu") }
                    println("Selected ${button.text}: ${button.performClick()}")
                }
                await("Lesson opened") { has("Bản chép của bạn") }
                clickDescription("Tùy chọn bài nghe"); popup("Bắt đầu lượt mới")
                await("Exercise opened") { has("CÂU 1 / 5") }
                scenario.onActivity { assertFalse(nodes(root()!!).filterIsInstance<TextView>().first { it.text == "Kiểm tra" }.isEnabled) }
                capture("dictation-exercise.png")
                clickDescription("Phát audio")
                await("Audio playing") { has("Đang phát") }
                assertTrue(DictationStore.audioFile("easy-morning", 0).length() > 44)
                // Cache access returns the existing private clip without contacting the API.
                assertEquals(DictationStore.audioFile("easy-morning", 0).absolutePath,
                    runBlocking { DictationStore.audio(username, "easy-morning", 0) }.absolutePath)
                clickDescription("Tốc độ phát")
                capture("dictation-speed-choices.png")
                click("0.5×")
                await("Half speed selected") { has("0.5×") }
                scenario.onActivity { nodes(root()!!).filterIsInstance<EditText>().first().setText("I usually walk at seven.") }
                click("Kiểm tra")
                await("Word feedback shown") { has("____") }
                assertFalse("Checking must not reveal the full answer", has("Câu đúng"))
                assertFalse("Checking must not reveal missing words", has("I usually wake up at seven."))
                assertFalse("Wrong words must not unlock next sentence", has("Câu tiếp theo →"))
                scenario.onActivity { assertTrue(nodes(root()!!).filterIsInstance<EditText>().first().isEnabled) }
                capture("dictation-feedback.png")
                scenario.onActivity { nodes(root()!!).filterIsInstance<EditText>().first().setText("I usually wake up at seven.") }
                click("Kiểm tra")
                await("Correct answer") { has("Chính xác! 100%") }
                click("Làm lại câu này")
                scenario.onActivity { assertEquals("", nodes(root()!!).filterIsInstance<EditText>().first().text.toString()) }
                scenario.onActivity { nodes(root()!!).filterIsInstance<EditText>().first().setText("I usually wake up at seven.") }
                click("Kiểm tra")
                await("Retry still correct") { has("Chính xác! 100%") }
                click("Câu tiếp theo →")
                await("Second sentence") { has("CÂU 2 / 5") }
                scenario.onActivity { nodes(root()!!).filterIsInstance<EditText>().first().setText("My sister makes") }
                SystemClock.sleep(600)
                scenario.onActivity { (it.supportFragmentManager.findFragmentByTag(MenuFragment.TAG)?.childFragmentManager?.findFragmentByTag(DictationDialog.TAG) as DictationDialog).dismiss() }
                await("Draft stored") { runBlocking { DictationStore.attempts(username).any { it.state.answers.getOrNull(1) == "My sister makes" } } }
                scenario.onActivity { DictationDialog().show(it.supportFragmentManager.findFragmentByTag(MenuFragment.TAG)!!.childFragmentManager, DictationDialog.TAG) }
                await("Continue available") { has("Tiếp tục câu 2") }
                click("Tiếp tục câu 2 →")
                await("Draft resumed") { var value = false; scenario.onActivity { value = nodes(root()!!).filterIsInstance<EditText>().firstOrNull()?.text.toString() == "My sister makes" }; value }
                // Complete all remaining sentences and verify first attempt stayed below perfect.
                val lesson = runBlocking { DictationStore.lessons(username) }.first { it.id == "easy-morning" }
                for (index in 1..4) {
                    await("Sentence ${index + 1} ready") { has("CÂU ${index + 1} / 5") }
                    if (index == 4) {
                        click("Xem đáp án")
                        popup("Xem đáp án", "Xem đáp án?")
                        await("Explicit answer reveal") { has("Câu đúng") }
                        assertTrue(has(lesson.sentences[index].text))
                        click("Làm lại câu này")
                    }
                    scenario.onActivity { nodes(root()!!).filterIsInstance<EditText>().first().setText(lesson.sentences[index].text) }
                    click("Kiểm tra")
                    await("Sentence checked") { has("Chính xác! 100%") }
                    click(if (index == 4) "Xem tổng kết" else "Câu tiếp theo →")
                }
                await("Summary") { has("Hoàn thành bài nghe!") }
                assertTrue(has("Hiện tại: 100%"))
                val activityView = root()!!
                scenario.onActivity {
                    val bitmap = Bitmap.createBitmap(activityView.width, activityView.height, Bitmap.Config.ARGB_8888)
                    activityView.draw(Canvas(bitmap)); val directory = File(it.filesDir, "test-artifacts").apply { mkdirs() }
                    File(directory, "dictation-summary.png").outputStream().use { output -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, output) }; bitmap.recycle()
                }
                click("Làm lại câu 1")
                await("Summary retry opens first sentence") { has("CÂU 1 / 5") }
                scenario.onActivity {
                    val answer = nodes(root()!!).filterIsInstance<EditText>().first()
                    assertEquals("", answer.text.toString())
                    answer.setText(lesson.sentences[0].text)
                }
                click("Kiểm tra")
                await("Retried summary sentence correct") { has("Chính xác! 100%") }
                click("Xem tổng kết")
                await("Return to summary after retry") { has("Hoàn thành bài nghe!") }
                scenario.onActivity { (it.supportFragmentManager.findFragmentByTag(MenuFragment.TAG)?.childFragmentManager?.findFragmentByTag(DictationDialog.TAG) as DictationDialog).dismiss() }
                runBlocking { DictationStore.sync(username) }
                val remote = runBlocking { ApiClient.retrofit.create(DictationApi::class.java).sessions("Bearer ${auth.accessToken}").result!! }
                assertTrue(remote.any { it.completed && it.currentAccuracy == 100 && it.firstAccuracy < 100 })
            }
        } finally { previous.forEach { (key, value) -> if (value == null) preferences.clearPref(key) else preferences.savePref(key, value) } }
        instrumentation.waitForIdleSync()
    }
}
