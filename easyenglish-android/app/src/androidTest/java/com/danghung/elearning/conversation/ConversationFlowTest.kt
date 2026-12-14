package com.danghung.elearning.conversation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import androidx.lifecycle.ViewModelProvider
import androidx.fragment.app.FragmentManager
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.danghung.elearning.CommonUtils
import com.danghung.elearning.api.ApiClient
import com.danghung.elearning.api.AuthApi
import com.danghung.elearning.api.req.AuthReq
import com.danghung.elearning.api.req.LogoutReq
import com.danghung.elearning.databinding.DialogConversationBinding
import com.danghung.elearning.viewmodel.LoginVM
import com.danghung.elearning.view.activity.HomeActivity
import com.danghung.elearning.view.fragment.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ConversationFlowTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private fun waitFor(message: String, timeout: Long = 140000, check: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeout
        while (SystemClock.elapsedRealtime() < deadline) { if (check()) return; SystemClock.sleep(200) }
        fail(message)
    }
    private fun nodes(root: AccessibilityNodeInfo?): List<AccessibilityNodeInfo> = if (root == null) emptyList() else listOf(root) + (0 until root.childCount).flatMap { nodes(root.getChild(it)) }
    private fun clickText(text: String) {
        waitFor("Missing clickable label $text", 20000) {
            var node = nodes(instrumentation.uiAutomation.rootInActiveWindow).firstOrNull { it.text?.toString() == text }
            while (node != null && !node.isClickable) node = node.parent
            node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        }
    }
    @Test fun learnEntryScenarioVoiceCoachRetryNotebookAndLayout() {
        val username = InstrumentationRegistry.getArguments().getString("qaUsername") ?: error("Missing QA account")
        require(username.startsWith("learning-eval-conversation-"))
        val prefs = CommonUtils.getInstance()
        val keys = listOf(LoginVM.KEY_TOKEN, LoginVM.KEY_REFRESH_TOKEN, "KEY_ONBOARDING_COMPLETED", SecurityFragment.KEY_LOGIN_FINGER)
        val before = keys.associateWith { prefs.getPref(it) }
        val authApi = ApiClient.retrofit.create(AuthApi::class.java)
        val auth = authApi.login(AuthReq(username, "LearningTest@123")).execute().body()!!.result!!
        try {
            prefs.clearPref(SecurityFragment.KEY_LOGIN_FINGER)
            prefs.savePref("KEY_ONBOARDING_COMPLETED", "true")
            ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
                waitFor("Login not ready", 20000) {
                    var ready = false; scenario.onActivity { ready = it.supportFragmentManager.findFragmentByTag(LoginFragment.TAG)?.isResumed == true }; ready
                }
                scenario.onActivity {
                    prefs.savePref(LoginVM.KEY_TOKEN, auth.accessToken!!); prefs.savePref(LoginVM.KEY_REFRESH_TOKEN, auth.refreshToken!!)
                    it.showFragment(MenuFragment.TAG, MenuFragment.TYPE_LEARN, false)
                }
                waitFor("Learn entry not found", 20000) {
                    var clicked = false
                    scenario.onActivity { activity ->
                        val menu = activity.supportFragmentManager.findFragmentByTag(MenuFragment.TAG)
                        val view = menu?.childFragmentManager?.findFragmentByTag(LearnFragment.TAG)?.view
                        val entry = view?.findViewById<View>(com.danghung.elearning.R.id.btnConversation)
                        if (entry != null) { entry.performClick(); clicked = true }
                    }
                    clicked
                }
                fun find(manager: FragmentManager): ConversationDialog? {
                    manager.fragments.forEach { fragment -> if (fragment is ConversationDialog) return fragment; find(fragment.childFragmentManager)?.let { return it } }
                    return null
                }
                var dialog: ConversationDialog? = null
                var ui: DialogConversationBinding? = null
                var model: ConversationVM? = null
                waitFor("Catalog not loaded") {
                    var ready = false
                    scenario.onActivity {
                        dialog = find(it.supportFragmentManager)
                        dialog?.view?.let { view ->
                            ui = DialogConversationBinding.bind(view); model = ViewModelProvider(dialog!!)[ConversationVM::class.java]
                            ready = model!!.state.value.catalog?.scenarios?.size == 5 && !model!!.state.value.busy
                        }
                    }
                    ready
                }
                fun capture(name: String) {
                    scenario.onActivity { activity ->
                        val root = ui!!.root
                        val image = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                        root.draw(Canvas(image))
                        val folder = File(activity.filesDir, "test-artifacts").apply { mkdirs() }
                        File(folder, name).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }; image.recycle()
                    }
                }
                capture("conversation-catalog.png")
                scenario.onActivity {
                    assertTrue(ui!!.conversationContent.findViewWithTag<View>("conversation-scenario-cafe").performClick())
                }
                clickText("Bắt đầu trò chuyện")
                waitFor("Session did not start") { model!!.state.value.session != null && !model!!.state.value.busy }
                waitFor("Session controls not ready", 20000) {
                    var ready = false; scenario.onActivity { ready = ui!!.conversationMore.isShown && ui!!.conversationMore.isEnabled }; ready
                }
                scenario.onActivity {
                    assertEquals(View.GONE, ui!!.taskDetails.visibility)
                    ui!!.taskSummary.performClick()
                    assertEquals(View.VISIBLE, ui!!.taskDetails.visibility)
                    ui!!.taskSummary.performClick()
                    assertEquals(View.GONE, ui!!.taskDetails.visibility)
                    assertEquals("Bắt đầu thu âm", ui!!.conversationMic.contentDescription.toString())
                }
                scenario.onActivity {
                    ui!!.conversationType.performClick()
                    ui!!.conversationText.setText("I want coffee, less sugar.")
                    ui!!.conversationSend.performClick()
                }
                waitFor("Conversation turn failed: ${model!!.state.value.message}") { !model!!.state.value.busy && model!!.state.value.session?.events?.size == 1 }
                val first = model!!.state.value.session!!.events.first()
                assertTrue(first.reply.isNotBlank())
                waitFor("Keyboard should close after sending", 6000) {
                    var ready = false
                    scenario.onActivity { ready = ui!!.root.paddingBottom < (100 * it.resources.displayMetrics.density).toInt() }
                    ready
                }
                capture("conversation-chat.png")
                scenario.onActivity { model!!.send("COACH", target = first.id) }
                waitFor("Coach failed") { !model!!.state.value.busy && model!!.state.value.session!!.events.size == 2 }
                assertEquals(false, model!!.state.value.session!!.events.last().result.audio_assessed)
                val sample = File(instrumentation.targetContext.cacheDir, "conversation-test-retry.wav")
                instrumentation.context.assets.open("conversation/cafe_order.wav").use { source -> sample.outputStream().use { source.copyTo(it) } }
                scenario.onActivity { model!!.send("RETRY", target = first.id, audio = sample) }
                waitFor("Audio retry failed") { !model!!.state.value.busy && model!!.state.value.session!!.events.size == 3 }
                val retry = model!!.state.value.session!!.events.last()
                assertTrue(retry.text.isNotBlank()); assertTrue(retry.result.retry_comparison.orEmpty().isNotBlank())
                capture("conversation-coach.png")
                scenario.onActivity {
                    ui!!.conversationCaptions.isChecked = false; ui!!.conversationSlow.isChecked = true
                    ui!!.conversationCaptions.isChecked = true
                    ui!!.conversationMic.performClick()
                    assertEquals("Dừng và gửi bản thu", ui!!.conversationMic.contentDescription.toString())
                    assertEquals("LISTENING", ui!!.voiceAvatar.mode)
                }
                SystemClock.sleep(200)
                scenario.onActivity { ui!!.conversationMic.performClick() }
                SystemClock.sleep(400)
                assertEquals(3, model!!.state.value.session!!.events.size)
                scenario.onActivity { model!!.send("FINISH") }
                waitFor("Finish failed") { !model!!.state.value.busy && model!!.state.value.session?.status == "FINISHED" }
                val savedSession = model!!.state.value.session!!
                val words = savedSession.events.flatMap { it.result.vocabulary.orEmpty() }
                assertTrue("Coach should provide a useful word in this fixture", words.isNotEmpty())
                waitFor("Vocabulary save control was not rendered",20000) {
                    var clicked=false
                    scenario.onActivity {
                        fun find(view: View): View? {
                            if(view is android.widget.TextView && view.text.toString()=="Lưu từ vào sổ tay") return view
                            if(view is android.view.ViewGroup) for(i in 0 until view.childCount) find(view.getChildAt(i))?.let { return it }
                            return null
                        }
                        find(ui!!.conversationContent)?.let { view -> view.performClick();clicked=true }
                    }
                    clicked
                }
                waitFor("Vocabulary was not saved in encrypted notebook") {
                    kotlinx.coroutines.runBlocking {
                        com.danghung.elearning.notebook.NotebookStore.list(com.danghung.elearning.learning.ReviewReminder.currentIdentity())
                            .any { it.type=="VOCABULARY" && words.any { word -> word.term==it.title } }
                    }
                }
                capture("conversation-summary.png")
                scenario.onActivity { model!!.catalog() }
                waitFor("History did not refresh") { !model!!.state.value.busy && model!!.state.value.session==null && model!!.state.value.history.any { it.id==savedSession.id } }
                scenario.onActivity { model!!.open(savedSession.id) }
                waitFor("History session failed to reopen") { !model!!.state.value.busy && model!!.state.value.session?.id==savedSession.id }
                assertEquals(savedSession.events.size,model!!.state.value.session!!.events.size)
                scenario.onActivity {
                    val root = ui!!.root; val width = (320 * it.resources.displayMetrics.density).toInt()
                    root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(root.height, View.MeasureSpec.EXACTLY))
                    root.layout(0, 0, width, root.measuredHeight)
                    fun bounds(view: View) {
                        if (view.visibility != View.VISIBLE) return
                        assertTrue("Overflow ${view.javaClass.simpleName}", view.right <= ((view.parent as? View)?.width ?: Int.MAX_VALUE))
                        if (view is android.view.ViewGroup) for (i in 0 until view.childCount) bounds(view.getChildAt(i))
                    }
                    bounds(root)
                    dialog!!.dismissNow()
                }
            }
        } finally {
            for ((key,value) in before) if (value == null) prefs.clearPref(key) else prefs.savePref(key,value)
            authApi.logout(LogoutReq(auth.accessToken!!,auth.refreshToken!!)).execute()
        }
    }
}
