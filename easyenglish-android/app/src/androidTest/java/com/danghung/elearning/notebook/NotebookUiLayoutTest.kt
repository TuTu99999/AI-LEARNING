package com.danghung.elearning.notebook

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.danghung.elearning.CommonUtils
import com.danghung.elearning.api.ApiClient
import com.danghung.elearning.api.AuthApi
import com.danghung.elearning.api.req.AuthReq
import com.danghung.elearning.api.req.LogoutReq
import com.danghung.elearning.databinding.DialogNotebookBinding
import com.danghung.elearning.databinding.DialogNotebookEditorBinding
import com.danghung.elearning.learning.ReviewReminder
import com.danghung.elearning.view.activity.HomeActivity
import com.danghung.elearning.viewmodel.LoginVM
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Self-contained QA login avoids relying on Google's password-manager/onboarding overlays. */
@RunWith(AndroidJUnit4::class)
class NotebookUiLayoutTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private fun shell(command: String): String = instrumentation.uiAutomation.executeShellCommand(command).use {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(it).bufferedReader().readText()
    }
    private fun waitUntil(label: String, timeout: Long = 20000, predicate: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeout
        while (SystemClock.elapsedRealtime() < deadline) {
            if (predicate()) return
            SystemClock.sleep(250)
        }
        fail(label)
    }
    private fun nodes(root: AccessibilityNodeInfo?): List<AccessibilityNodeInfo> {
        if (root == null) return emptyList()
        return listOf(root) + (0 until root.childCount).flatMap { nodes(root.getChild(it)) }
    }
    @Test fun notebookUiDownloadOfflineUploadAndNarrowLayout() = runBlocking {
        val username = InstrumentationRegistry.getArguments().getString("qaUsername") ?: error("Missing isolated QA account")
        require(username.startsWith("learning-eval-notebook-"))
        val prefs = CommonUtils.getInstance()
        val fingerKey = com.danghung.elearning.view.fragment.SecurityFragment.KEY_LOGIN_FINGER
        val keys = listOf(LoginVM.KEY_TOKEN, LoginVM.KEY_REFRESH_TOKEN, "KEY_ONBOARDING_COMPLETED", fingerKey)
        val original = keys.associateWith { prefs.getPref(it) }
        val authApi = ApiClient.retrofit.create(AuthApi::class.java)
        val auth = authApi.login(AuthReq(username, "LearningTest@123")).execute().body()?.result ?: error("QA login failed")
        val token = auth.accessToken ?: error("No access token")
        val refreshToken = auth.refreshToken ?: error("No refresh token")
        val wifi = shell("settings get global wifi_on").trim()
        val mobile = shell("settings get global mobile_data").trim()
        try {
            prefs.savePref(LoginVM.KEY_TOKEN, token); prefs.savePref(LoginVM.KEY_REFRESH_TOKEN, refreshToken)
            prefs.savePref("KEY_ONBOARDING_COMPLETED", "true")
            prefs.clearPref(fingerKey)
            val owner = ReviewReminder.currentIdentity()
            assertTrue(owner.isNotBlank())
            ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
                // This app always opens onboarding/login after its splash, even with a saved token.
                waitUntil("Login screen not ready after splash") {
                    var ready = false
                    scenario.onActivity { ready = it.supportFragmentManager.findFragmentByTag(com.danghung.elearning.view.fragment.LoginFragment.TAG)?.isResumed == true }
                    ready
                }
                scenario.onActivity {
                    // LoginFragment intentionally clears old credentials; simulate its successful-login callback now.
                    prefs.savePref(LoginVM.KEY_TOKEN, token); prefs.savePref(LoginVM.KEY_REFRESH_TOKEN, refreshToken)
                    it.showFragment(com.danghung.elearning.view.fragment.MenuFragment.TAG, null, false)
                }
                var shortcut: View? = null
                fun findShortcut(view: View): View? {
                    if (view.contentDescription?.toString() == "Sổ tay cá nhân") return view
                    if (view is android.view.ViewGroup) for (i in 0 until view.childCount) findShortcut(view.getChildAt(i))?.let { return it }
                    return null
                }
                var screenState = ""
                try { waitUntil("Notebook shortcut not visible after login") {
                    scenario.onActivity {
                        shortcut = findShortcut(it.window.decorView)
                        screenState = "shortcut=${shortcut?.visibility}, owner=${ReviewReminder.currentIdentity().isNotBlank()}, screens=" + it.supportFragmentManager.fragments.joinToString { f -> "${f.javaClass.simpleName}:${f.isResumed}:${f.isVisible}" }
                    }
                    shortcut?.isShown == true
                } } catch (error: AssertionError) { throw AssertionError(screenState, error) }
                scenario.onActivity { activity ->
                    val button = shortcut as com.google.android.material.floatingactionbutton.FloatingActionButton
                    assertEquals(button.customSize, button.width)
                    assertEquals(button.width, button.height)
                    val bounds = android.graphics.RectF(button.drawable.bounds)
                    button.imageMatrix.mapRect(bounds)
                    bounds.offset(button.paddingLeft.toFloat(), button.paddingTop.toFloat())
                    assertEquals(button.width / 2f, bounds.centerX(), 1f)
                    assertEquals(button.height / 2f, bounds.centerY(), 1f)
                    val bitmap = Bitmap.createBitmap(button.width, button.height, Bitmap.Config.ARGB_8888)
                    button.draw(Canvas(bitmap))
                    val directory = File(activity.filesDir, "test-artifacts").apply { mkdirs() }
                    File(directory, "notebook-shortcut.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bitmap.recycle()
                    val home = activity.window.decorView
                    val screen = Bitmap.createBitmap(home.width, home.height, Bitmap.Config.ARGB_8888)
                    home.draw(Canvas(screen))
                    File(directory, "notebook-home.png").outputStream().use { screen.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    screen.recycle()
                    button.performClick()
                }
                waitUntil("Notebook dialog did not open") {
                    var ready = false
                    scenario.onActivity { ready = it.supportFragmentManager.findFragmentByTag("personal-notebook")?.view != null }
                    ready
                }
                var ui: DialogNotebookBinding? = null
                scenario.onActivity {
                    val fragment = it.supportFragmentManager.findFragmentByTag("personal-notebook") as NotebookDialog
                    ui = DialogNotebookBinding.bind(fragment.requireView())
                    ui!!.downloadNotebook.performClick()
                }
                waitUntil("Downloaded notebook items not shown") {
                    var count = 0; scenario.onActivity { count = ui!!.notebookItems.adapter!!.itemCount }; count > 0
                }
                assertTrue(NotebookStore.list(owner).map { it.type }.containsAll(listOf("NOTE", "HIGHLIGHT", "VOCABULARY")))
                scenario.onActivity { ui!!.searchNotebook.setText("no-match-notebook-query-123456") }
                waitUntil("Search should show an empty list for unmatched text") {
                    var count = -1; scenario.onActivity { count = ui!!.notebookItems.adapter!!.itemCount }; count == 0
                }
                scenario.onActivity { ui!!.searchNotebook.setText("") }
                waitUntil("Clearing search should restore notes") {
                    var count = 0; scenario.onActivity { count = ui!!.notebookItems.adapter!!.itemCount }; count > 0
                }
                scenario.onActivity { ui!!.notebookTabs.getTabAt(1)!!.select() }
                SystemClock.sleep(400)
                scenario.onActivity { ui!!.notebookTabs.getTabAt(2)!!.select() }
                SystemClock.sleep(400)
                scenario.onActivity { ui!!.notebookTabs.getTabAt(0)!!.select(); ui!!.addNotebookNote.performClick() }
                var fields = emptyList<AccessibilityNodeInfo>()
                waitUntil("Note editor input fields did not become visible") {
                    fields = nodes(instrumentation.uiAutomation.rootInActiveWindow).filter { it.className?.toString() == "android.widget.EditText" }
                    fields.size == 2
                }
                assertEquals(2, fields.size)
                val title = "Mục tiêu tuần này · ${System.currentTimeMillis() % 100000}"
                for ((field, value) in fields.zip(listOf(title, "Luyện nói 10 phút mỗi ngày.\n\nGhi lại những từ mới gặp trong truyện."))) {
                    assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
                    }))
                }
                val done = nodes(instrumentation.uiAutomation.rootInActiveWindow).first { it.text?.toString() == "Xong" }
                assertTrue(done.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                waitUntil("Edited note not autosaved") { runBlocking { NotebookStore.list(owner).any { it.title == title } } }
                val note = NotebookStore.list(owner).first { it.title == title }
                assertNull(note.pending)
                assertEquals(0L, note.version)
                lateinit var editor: NotebookEditorDialog
                lateinit var editorUi: DialogNotebookEditorBinding
                fun openNote() {
                    scenario.onActivity { activity ->
                        val notebook = activity.supportFragmentManager.findFragmentByTag("personal-notebook") as NotebookDialog
                        val originalText = com.google.gson.Gson().fromJson(note.content, NoteContent::class.java).text
                        editor = NotebookEditorDialog.create(owner, note.id, note.title, originalText)
                        editor.showNow(notebook.childFragmentManager, NotebookEditorDialog.TAG)
                        editorUi = DialogNotebookEditorBinding.bind(editor.requireView())
                    }
                    instrumentation.waitForIdleSync()
                }
                openNote()
                val updatedBody = "Luyện nói 10 phút mỗi ngày.\n\nGhi lại những từ mới gặp trong truyện và luyện đặt câu với chúng.\n\nCuối tuần, xem lại những điều mình đã học."
                scenario.onActivity {
                    editorUi.notebookEditorContent.setText(updatedBody)
                    // Restore a fragment snapshot before debounce fires, like a configuration/process recreation.
                    val manager = editor.parentFragmentManager
                    val saved = manager.saveFragmentInstanceState(editor)
                    val args = Bundle(editor.requireArguments())
                    editor.dismissNow()
                    editor = NotebookEditorDialog().apply { arguments = args; setInitialSavedState(saved) }
                    editor.showNow(manager, NotebookEditorDialog.TAG)
                    editorUi = DialogNotebookEditorBinding.bind(editor.requireView())
                    assertEquals(updatedBody, editorUi.notebookEditorContent.text.toString())
                }
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    editorUi.notebookEditorContent.clearFocus()
                    (activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                        .hideSoftInputFromWindow(editorUi.root.windowToken, 0)
                }
                waitUntil("Editor cloud action should remain visible without the keyboard") {
                    var shown = false; scenario.onActivity { shown = editorUi.notebookEditorCloudPanel.isShown }; shown
                }
                scenario.onActivity { activity ->
                    val root = editorUi.root
                    val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                    root.draw(Canvas(bitmap))
                    val directory = File(activity.filesDir, "test-artifacts").apply { mkdirs() }
                    File(directory, "notebook-editor-ui.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bitmap.recycle()
                    (editor.requireDialog() as androidx.activity.ComponentDialog).onBackPressedDispatcher.onBackPressed()
                }
                waitUntil("Native Back should flush and close the note editor") { !editor.isAdded }
                assertEquals(updatedBody, com.google.gson.Gson().fromJson(NotebookStore.get(owner, note.id)!!.content, NoteContent::class.java).text)
                assertNull(NotebookStore.get(owner, note.id)!!.pending)
                shell("svc wifi disable"); shell("svc data disable"); SystemClock.sleep(1200)
                openNote()
                waitUntil("Reopened editor should read the latest local note") {
                    var latest = false; scenario.onActivity { latest = editorUi.notebookEditorContent.text.toString() == updatedBody }; latest
                }
                scenario.onActivity { activity ->
                    editorUi.notebookEditorContent.clearFocus()
                    (activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                        .hideSoftInputFromWindow(editorUi.root.windowToken, 0)
                }
                waitUntil("Cloud save control should be visible and enabled") {
                    var ready = false; scenario.onActivity { ready = editorUi.saveNotebookEditorCloud.isShown && editorUi.saveNotebookEditorCloud.isEnabled }; ready
                }
                scenario.onActivity { editorUi.saveNotebookEditorCloud.performClick() }
                waitUntil("Cloud button should queue the explicitly saved note offline") {
                    runBlocking { NotebookStore.get(owner, note.id)?.pending != null }
                }
                assertNotNull(NotebookStore.list(owner).first { it.id == note.id }.pending)
                SystemClock.sleep(1000)
                assertNotNull(NotebookStore.list(owner).first { it.id == note.id }.pending)
                scenario.onActivity { editorUi.doneNotebookEditor.performClick() }
                waitUntil("Done should close the note editor") { !editor.isAdded }
                shell("svc wifi enable")
                if (mobile == "1") shell("svc data enable")
                waitUntil("Offline queue did not upload after network returned", 90000) {
                    runBlocking { NotebookStore.list(owner).first { it.id == note.id }.let { row -> row.version > 0 && row.pending == null } }
                }
                val cloud = ApiClient.retrofit.create(NotebookApi::class.java).download("Bearer $token").execute().body()!!.result!!
                assertTrue(cloud.any { it.id == note.id && it.title == title })
                assertEquals(updatedBody, com.google.gson.Gson().fromJson(cloud.first { it.id == note.id }.content, NoteContent::class.java).text)
                fun texts(view: View): List<String> =
                    (if (view is android.widget.TextView) listOf(view.text.toString()) else emptyList()) +
                        (if (view is android.view.ViewGroup) (0 until view.childCount).flatMap { texts(view.getChildAt(it)) } else emptyList())
                fun savedCard(view: View): Boolean {
                    if (view is com.google.android.material.card.MaterialCardView) {
                        val labels = texts(view)
                        if (title in labels && "Đã lưu lên tài khoản" in labels) return true
                    }
                    return view is android.view.ViewGroup && (0 until view.childCount).any { savedCard(view.getChildAt(it)) }
                }
                waitUntil("Uploaded note status not refreshed on screen") {
                    var saved = false; scenario.onActivity { saved = savedCard(ui!!.notebookItems) }; saved
                }
                scenario.onActivity { activity ->
                    val root = ui!!.root
                    val directory = File(activity.filesDir, "test-artifacts").apply { mkdirs() }
                    val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                    root.draw(Canvas(bitmap))
                    File(directory, "notebook-ui.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bitmap.recycle()
                    val width = (320 * activity.resources.displayMetrics.density).toInt()
                    root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(root.height, View.MeasureSpec.EXACTLY))
                    root.layout(0, 0, width, root.measuredHeight)
                    fun checkBounds(view: View) {
                        if (view.visibility != View.VISIBLE) return
                        val parentWidth = (view.parent as? View)?.width ?: Int.MAX_VALUE
                        assertTrue("Child exceeds layout: ${view.javaClass.simpleName}", view.right <= parentWidth)
                        if (view is android.view.ViewGroup) for (i in 0 until view.childCount) checkBounds(view.getChildAt(i))
                    }
                    checkBounds(root)
                    // Restore the normal size before testing the actual overflow menu.
                    root.requestLayout()
                }
                instrumentation.waitForIdleSync()
                fun clickLabel(label: String) {
                    waitUntil("Missing action: $label") {
                        var node = nodes(instrumentation.uiAutomation.rootInActiveWindow).firstOrNull { it.text?.toString() == label }
                        while (node != null && !node.isClickable) node = node.parent
                        node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
                    }
                }
                fun openDeleteMenu() {
                    scenario.onActivity {
                        fun find(view: View): View? {
                            if (view is com.google.android.material.card.MaterialCardView && title in texts(view)) return view
                            if (view is android.view.ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i))?.let { found -> return found }
                            return null
                        }
                        val card = find(ui!!.notebookItems) ?: error("Saved note card not visible")
                        card.findViewById<View>(com.danghung.elearning.R.id.notebookItemMore).performClick()
                    }
                    clickLabel("Xóa")
                }
                openDeleteMenu()
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    val notebook = activity.supportFragmentManager.findFragmentByTag("personal-notebook") as NotebookDialog
                    val confirm = notebook.childFragmentManager.findFragmentByTag(NotebookDeleteDialog.TAG) as NotebookDeleteDialog
                    val root = confirm.requireView()
                    val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                    root.draw(Canvas(bitmap))
                    val directory = File(activity.filesDir, "test-artifacts").apply { mkdirs() }
                    File(directory, "notebook-delete-confirm.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bitmap.recycle()
                }
                clickLabel("Giữ lại")
                assertFalse(NotebookStore.get(owner, note.id)!!.deleted)
                openDeleteMenu()
                clickLabel("Xóa")
                waitUntil("Delete should hide the note locally") { runBlocking { NotebookStore.get(owner, note.id)?.deleted == true } }
                waitUntil("Delete should reach the account", 90000) { runBlocking { NotebookStore.get(owner, note.id)?.deletePending == false } }
                val afterDelete = ApiClient.retrofit.create(NotebookApi::class.java).download("Bearer $token").execute().body()!!.result!!
                assertTrue(afterDelete.first { it.id == note.id }.deleted)
                NotebookStore.download(owner, afterDelete)
                assertFalse(NotebookStore.list(owner).any { it.id == note.id })
                scenario.onActivity { activity ->
                    (activity.supportFragmentManager.findFragmentByTag("personal-notebook") as NotebookDialog).dismissNow()
                }
                checkReaderHighlightAndEraser(scenario, owner)
            }
        } finally {
            shell("svc wifi ${if (wifi in listOf("1", "2", "3")) "enable" else "disable"}")
            shell("svc data ${if (mobile == "1") "enable" else "disable"}")
            for ((key, value) in original) if (value == null) prefs.clearPref(key) else prefs.savePref(key, value)
            authApi.logout(LogoutReq(token, refreshToken)).execute()
        }
        Unit
    }
    private suspend fun checkReaderHighlightAndEraser(scenario: ActivityScenario<HomeActivity>, owner: String) {
        val stories = ApiClient.retrofit.create(com.danghung.elearning.api.LearningApi::class.java).stories().execute().body()!!.result!!
        val story = stories.first()
        com.danghung.elearning.learning.ReaderInkStore.save(owner, story.id, emptyList(), story.title).join()
        scenario.onActivity { it.showFragment(com.danghung.elearning.view.fragment.StoryReaderFragment.TAG, story.id, true) }
        var root: View? = null
        waitUntil("Reader pen not ready") {
            var ready = false
            scenario.onActivity {
                root = it.supportFragmentManager.findFragmentByTag(com.danghung.elearning.view.fragment.StoryReaderFragment.TAG)?.view
                ready = root?.findViewById<View>(com.danghung.elearning.R.id.btnHighlighter)?.isEnabled == true
            }
            ready
        }
        instrumentation.waitForIdleSync()
        SystemClock.sleep(200)
        fun findInk(view: View): com.danghung.elearning.view.widget.InkTextView? {
            if (view is com.danghung.elearning.view.widget.InkTextView && view.isShown) return view
            if (view is android.view.ViewGroup) for (index in 0 until view.childCount) findInk(view.getChildAt(index))?.let { return it }
            return null
        }
        var selected = ""
        fun stroke(eraser: Boolean) {
            scenario.onActivity {
                root!!.findViewById<View>(if (eraser) com.danghung.elearning.R.id.btnEraser else com.danghung.elearning.R.id.btnHighlighter).performClick()
                val view = findInk(root!!) ?: error("No reader paragraph")
                val last = minOf(10, view.text.length - 1)
                selected = com.danghung.elearning.learning.ReaderInk.drag(view.text.toString(), 1, last)!!.selectedText
                for ((action, offset) in listOf(android.view.MotionEvent.ACTION_DOWN to 1, android.view.MotionEvent.ACTION_MOVE to last, android.view.MotionEvent.ACTION_UP to last)) {
                    val line = view.layout.getLineForOffset(offset)
                    val x = view.layout.getPrimaryHorizontal(offset) + view.totalPaddingLeft
                    val y = (view.layout.getLineTop(line) + view.layout.getLineBottom(line)) / 2f + view.totalPaddingTop
                    val event = android.view.MotionEvent.obtain(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(), action, x, y, 0)
                    view.dispatchTouchEvent(event); event.recycle()
                }
            }
        }
        stroke(false)
        waitUntil("Reader highlight missing from notebook") {
            runBlocking { NotebookStore.list(owner).any { it.id == "highlight:${story.id}" && it.content.contains(selected) } }
        }
        scenario.onActivity {
            fun shortcut(view: View): View? {
                if (view.contentDescription?.toString() == "Sổ tay cá nhân") return view
                if (view is android.view.ViewGroup) for (i in 0 until view.childCount) shortcut(view.getChildAt(i))?.let { return it }
                return null
            }
            shortcut(it.window.decorView)!!.performClick()
        }
        waitUntil("Reader should open notebook Highlight tab") {
            var ready = false
            scenario.onActivity {
                val view = it.supportFragmentManager.findFragmentByTag("personal-notebook")?.view
                if (view != null) {
                    val b = DialogNotebookBinding.bind(view)
                    ready = b.notebookTabs.selectedTabPosition == 1 && (b.notebookItems.adapter?.itemCount ?: 0) > 0
                }
            }
            ready
        }
        scenario.onActivity { (it.supportFragmentManager.findFragmentByTag("personal-notebook") as NotebookDialog).dismissNow() }
        stroke(true)
        waitUntil("Eraser did not clear notebook highlight") {
            runBlocking { NotebookStore.list(owner).firstOrNull { it.id == "highlight:${story.id}" }?.let { row ->
                com.google.gson.Gson().fromJson(row.content, HighlightContent::class.java).ranges.isEmpty()
            } == true }
        }
        assertTrue(com.danghung.elearning.learning.ReaderInkStore.load(owner, story.id).isEmpty())
    }

}
