package com.danghung.elearning.learning

import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.Lifecycle
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.danghung.elearning.CommonUtils
import com.danghung.elearning.api.ApiClient
import com.danghung.elearning.api.AuthApi
import com.danghung.elearning.api.req.AuthReq
import com.danghung.elearning.conversation.*
import com.danghung.elearning.databinding.*
import com.danghung.elearning.dictation.*
import com.danghung.elearning.model.BilingualStory
import com.danghung.elearning.view.activity.HomeActivity
import com.danghung.elearning.view.fragment.*
import com.danghung.elearning.viewmodel.LoginVM
import com.danghung.elearning.viewmodel.StoriesVM
import com.google.gson.JsonObject
import com.google.gson.Gson
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.File

/** Fixtures are created through the real web editor immediately before this runs. */
@RunWith(AndroidJUnit4::class)
class ResourceSyncDeviceTest {
    private var diagnostic = ""
    private fun nodes(view: View): List<View> = listOf(view) + if (view is ViewGroup)
        (0 until view.childCount).flatMap { nodes(view.getChildAt(it)) } else emptyList()
    private fun await(label: String, predicate: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 35000
        while (SystemClock.elapsedRealtime() < deadline) { if (predicate()) return; SystemClock.sleep(150) }
        fail("$label\n$diagnostic")
    }
    private fun texts(view: View?) = view?.let { nodes(it).filterIsInstance<TextView>().map { node -> node.text.toString() } }.orEmpty()
    private fun capture(view: View, name: String) {
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val dir = File(view.context.filesDir, "test-artifacts").apply { mkdirs() }
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
    private fun swipeDown(view: View) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        var area = Rect()
        instrumentation.runOnMainSync {
            // Refresh is available only at the top of the catalog.
            nodes(view).filterIsInstance<android.widget.ScrollView>().forEach { it.scrollTo(0, 0) }
            nodes(view).filterIsInstance<androidx.core.widget.NestedScrollView>().forEach { it.scrollTo(0, 0) }
            nodes(view).filterIsInstance<RecyclerView>().forEach { it.scrollToPosition(0) }
            view.getGlobalVisibleRect(area)
        }
        SystemClock.sleep(200)
        val start = SystemClock.uptimeMillis()
        val from = area.top + 40f
        val distance = minOf(area.height() * .65f, 650f)
        for (step in 0..20) {
            val action = when (step) { 0 -> android.view.MotionEvent.ACTION_DOWN; 20 -> android.view.MotionEvent.ACTION_UP; else -> android.view.MotionEvent.ACTION_MOVE }
            android.view.MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, area.exactCenterX(), from + distance * step / 20, 0).also {
                instrumentation.sendPointerSync(it); it.recycle()
            }
            SystemClock.sleep(20)
        }
    }
    @Test fun publishedWebResourcesAppearInTheApp() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        val marker = args.getString("qaMarker") ?: error("Missing QA marker")
        require(marker.matches(Regex("[a-f0-9]{8}")))
        val username = args.getString("qaUsername") ?: error("Missing QA account")
        require(username.startsWith("learning-eval-dictation-"))
        val preferences = CommonUtils.getInstance()
        val keys = listOf(LoginVM.KEY_TOKEN, LoginVM.KEY_REFRESH_TOKEN, "KEY_ONBOARDING_COMPLETED", SecurityFragment.KEY_LOGIN_FINGER)
        val previous = keys.associateWith { preferences.getPref(it) }
        val auth = ApiClient.retrofit.create(AuthApi::class.java).login(AuthReq(username, "LearningTest@123")).execute().body()!!.result!!
        val testRefresh = args.getString("qaRefresh") == "true"
        val testWebCrud = args.getString("qaWebCrud") == "true"
        val testOffline = args.getString("qaOffline") == "true"
        fun webAction(step: String) {
            val directory = File(instrumentation.targetContext.filesDir, "test-artifacts").apply { mkdirs() }
            File(directory, "resource-crud-state.txt").writeText("$marker:$step")
            val command = File(directory, "resource-crud-command.txt")
            val deadline = SystemClock.elapsedRealtime() + 150000
            while (SystemClock.elapsedRealtime() < deadline) {
                val value = if (command.exists()) command.readText().trim() else ""
                if (value == "$marker:abort") fail("Web test stopped; restoring authentication")
                if (value == "$marker:$step") return
                SystemClock.sleep(200)
            }
            fail("Web did not finish $step")
        }
        val storyEnglish = if (testWebCrud) "A small bird rested by the window." else "A small bird waited by the window."
        val storyVietnamese = if (testWebCrud) "Một chú chim nhỏ nghỉ bên cửa sổ." else "Một chú chim nhỏ đợi bên cửa sổ."
        val firstTranslation = if (testWebCrud) "Tôi thường dậy vào lúc bảy giờ." else "Tôi thường thức dậy lúc bảy giờ."
        val opening = if (testWebCrud) "Good morning! Which city would you like to visit?" else "Hello! Where would you like to travel today?"
        val admin = if (testRefresh) {
            val name = args.getString("qaAdminUsername") ?: error("Missing QA admin")
            require(name.startsWith("learning-eval-"))
            ApiClient.retrofit.create(AuthApi::class.java).login(AuthReq(name, "LearningTest@123")).execute().body()!!.result!!
        } else null
        val http = OkHttpClient()
        fun request(method: String, path: String, body: JsonObject? = null): JsonObject {
            val builder = Request.Builder().url(ApiClient.retrofit.baseUrl().resolve(path)!!)
                .header("Authorization", "Bearer ${admin!!.accessToken}")
            if (method == "PUT") builder.put(body.toString().toRequestBody("application/json".toMediaType()))
            http.newCall(builder.build()).execute().use { response ->
                check(response.isSuccessful) { "QA update failed: ${response.code}" }
                return Gson().fromJson(response.body!!.string(), JsonObject::class.java)
            }
        }
        fun rename(kind: String, id: String, title: String) {
            if (kind == "stories") {
                val current = request("GET", "stories/$id").getAsJsonObject("result")
                val body = current.getAsJsonObject("story").deepCopy()
                body.remove("id")
                body.add("content", current.get("content")); body.add("translation", current.get("translation"))
                body.addProperty("title", title)
                request("PUT", "stories/$id", body)
            } else {
                val rows = request("GET", "admin/learning/resources/$kind?search=$id").getAsJsonObject("result").getAsJsonArray("content")
                val row = rows.first { it.asJsonObject.get("id").asString == id }.asJsonObject
                val content = row.getAsJsonObject("content").deepCopy().apply { addProperty("title", title) }
                request("PUT", "admin/learning/resources/$kind/$id", JsonObject().apply {
                    add("content", content); add("published", row.get("published")); add("version", row.get("version"))
                })
            }
        }
        try {
            keys.forEach { preferences.clearPref(it) }
            preferences.savePref("KEY_ONBOARDING_COMPLETED", "true")
            ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
                await("Login screen ready") { var ready = false; scenario.onActivity { ready = it.supportFragmentManager.findFragmentByTag(LoginFragment.TAG)?.isResumed == true }; ready }
                scenario.onActivity {
                    preferences.savePref(LoginVM.KEY_TOKEN, auth.accessToken!!)
                    preferences.savePref(LoginVM.KEY_REFRESH_TOKEN, auth.refreshToken!!)
                    it.showFragment(MenuFragment.TAG, MenuFragment.TYPE_STORIES, false)
                }
                fun menu(activity: HomeActivity) = activity.supportFragmentManager.findFragmentByTag(MenuFragment.TAG) as? MenuFragment
                var stories: FragmentStoriesBinding? = null
                var storyTitle = "QA Story $marker"
                var loadedStoryId = 0L
                await("Story catalog received from backend") {
                    var found = false
                    scenario.onActivity { activity ->
                        menu(activity)?.childFragmentManager?.findFragmentByTag(StoriesFragment.TAG)?.view?.let {
                            stories = FragmentStoriesBinding.bind(it)
                            val adapter = stories!!.rvStories.adapter as? androidx.recyclerview.widget.ListAdapter<BilingualStory, *>
                            val index = adapter?.currentList?.indexOfFirst { row -> row.title == "QA Story $marker" } ?: -1
                            if (index >= 0) { loadedStoryId = adapter!!.currentList[index].id; stories!!.rvStories.scrollToPosition(index); found = true }
                        }
                    }; found
                }
                if (testWebCrud) {
                    webAction("stories-edit")
                    if (testOffline) {
                        scenario.moveToState(Lifecycle.State.CREATED); scenario.moveToState(Lifecycle.State.RESUMED)
                        await("Offline story refresh keeps old catalog and stops spinner") { var ready = false; scenario.onActivity { activity ->
                            val fragment = menu(activity)!!.childFragmentManager.findFragmentByTag(StoriesFragment.TAG)!!
                            val vm = ViewModelProvider(fragment)[StoriesVM::class.java]
                            val adapter = stories!!.rvStories.adapter as androidx.recyclerview.widget.ListAdapter<BilingualStory, *>
                            ready = vm.libraryError.value != null && !stories!!.refreshStories.isRefreshing && adapter.currentList.any { row -> row.title == storyTitle }
                            if (ready) capture(stories!!.root, "resource-offline-stories-edit.png")
                        }; ready }
                        webAction("stories-edit-reconnect")
                    }
                    storyTitle += " edited"
                    scenario.moveToState(Lifecycle.State.CREATED); scenario.moveToState(Lifecycle.State.RESUMED)
                    await("Web story edit appears on returning to app") { var ready = false; scenario.onActivity {
                        val adapter = stories!!.rvStories.adapter as androidx.recyclerview.widget.ListAdapter<BilingualStory, *>
                        ready = adapter.currentList.any { row -> row.title == storyTitle && row.titleVi == "Truyện đã sửa $marker" }
                    }; ready }
                }
                if (testRefresh) {
                    scenario.onActivity {
                        stories!!.chipStoryBeginner.performClick()
                    }
                    storyTitle += " pull"
                    rename("stories", loadedStoryId.toString(), storyTitle)
                    swipeDown(stories!!.refreshStories)
                    await("Story pull refresh downloads updated title without resetting level") { var ready = false; scenario.onActivity {
                        val adapter = stories!!.rvStories.adapter as androidx.recyclerview.widget.ListAdapter<BilingualStory, *>
                        ready = adapter.currentList.any { row -> row.title == storyTitle } && !stories!!.refreshStories.isRefreshing
                        assertTrue(stories!!.chipStoryBeginner.isChecked)
                    }; ready }
                }
                await("New story row shown") {
                    var ready = false
                    scenario.onActivity {
                        val adapter = stories!!.rvStories.adapter as androidx.recyclerview.widget.ListAdapter<BilingualStory, *>
                        val index = adapter.currentList.indexOfFirst { row -> row.title == storyTitle }
                        stories!!.rvStories.scrollToPosition(index)
                        stories!!.rvStories.findViewHolderForAdapterPosition(index)?.itemView?.let { row ->
                            assertTrue(texts(row).contains(if (testWebCrud) "Truyện đã sửa $marker" else "Truyện đồng bộ $marker"))
                            capture(stories!!.root, "resource-sync-app-stories.png")
                            row.performClick(); ready = true
                        }
                    }; ready
                }
                var reader: FragmentStoryReaderBinding? = null
                await("Full English story opened") {
                    var ready = false
                    scenario.onActivity { activity ->
                        activity.supportFragmentManager.findFragmentByTag(StoryReaderFragment.TAG)?.view?.let {
                            reader = FragmentStoryReaderBinding.bind(it)
                            ready = texts(it).contains(storyEnglish)
                            diagnostic = "readerTitle=${reader!!.tvTitle.text}, english=${reader!!.tvStoryText.text}, loading=${reader!!.lnStoryLoading.visibility}, error=${reader!!.lnStoryError.visibility}, errorText=${reader!!.tvStoryError.text}"
                        }
                    }; ready
                }
                scenario.onActivity { reader!!.btnTranslate.performClick() }
                await("Vietnamese story translation shown") { var ready = false; scenario.onActivity {
                    ready = nodes(reader!!.root).filterIsInstance<TextView>().any { node -> node.isShown && node.text.toString() == storyVietnamese }
                    if (ready) capture(reader!!.root, "resource-sync-app-story-translation.png")
                }; ready }
                println("PASS: Web story title, Vietnamese title, full English text and translation are visible in Android")
                if (testOffline) {
                    val saved = runBlocking(Dispatchers.IO) { LearningCache.database().cache().get(username, "STORIES_LIBRARY", "all")?.payload }
                    assertTrue("Latest story catalog is persisted in encrypted Room", saved?.contains(storyTitle) == true)
                }
                if (testWebCrud) webAction("stories-delete")
                if (testRefresh) {
                    storyTitle += " return"
                    rename("stories", loadedStoryId.toString(), storyTitle)
                }
                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                await("Returned to menu") { var ready = false; scenario.onActivity { ready = menu(it)?.isResumed == true }; ready }
                if (testWebCrud) {
                    if (testOffline) {
                        await("Offline deleted story stays cached until successful refresh") { var ready = false; scenario.onActivity { activity ->
                            menu(activity)?.childFragmentManager?.findFragmentByTag(StoriesFragment.TAG)?.view?.let { view ->
                                stories = FragmentStoriesBinding.bind(view)
                                val fragment = menu(activity)!!.childFragmentManager.findFragmentByTag(StoriesFragment.TAG)!!
                                val vm = ViewModelProvider(fragment)[StoriesVM::class.java]
                                val adapter = stories!!.rvStories.adapter as androidx.recyclerview.widget.ListAdapter<BilingualStory, *>
                                ready = vm.libraryError.value != null && !stories!!.refreshStories.isRefreshing && adapter.currentList.any { row -> row.id == loadedStoryId }
                                diagnostic = "storyState=${vm.library.value?.javaClass?.simpleName}, error=${vm.libraryError.value}, refreshing=${vm.libraryRefreshing.value}, spinner=${stories!!.refreshStories.isRefreshing}, expectedId=$loadedStoryId, ids=${adapter.currentList.map { it.id }}, fragmentResumed=${fragment.isResumed}, fragmentVisible=${fragment.isVisible}"
                                if (!ready && vm.libraryRefreshing.value == false) capture(stories!!.root, "resource-offline-stories-diagnostic.png")
                                if (ready) capture(stories!!.root, "resource-offline-stories-delete.png")
                            }
                        }; ready }
                        webAction("stories-delete-reconnect")
                        swipeDown(stories!!.refreshStories)
                    }
                    await("Deleted web story disappears after returning from reader") { var ready = false; scenario.onActivity { activity ->
                        menu(activity)?.childFragmentManager?.findFragmentByTag(StoriesFragment.TAG)?.view?.let { view ->
                            stories = FragmentStoriesBinding.bind(view)
                            val adapter = stories!!.rvStories.adapter as androidx.recyclerview.widget.ListAdapter<BilingualStory, *>
                            ready = adapter.currentList.none { row -> row.id == loadedStoryId } && !stories!!.refreshStories.isRefreshing
                            if (ready) capture(stories!!.root, "resource-crud-app-story-deleted.png")
                        }
                    }; ready }
                    if (testOffline) {
                        val saved = runBlocking(Dispatchers.IO) { LearningCache.database().cache().get(username, "STORIES_LIBRARY", "all")?.payload }
                        assertFalse("Successful reconnect removes the deleted story from the durable catalog", saved?.contains(storyTitle) == true)
                    }
                }
                if (testRefresh) {
                    await("Returning from reader automatically reloads story catalog") { var ready = false; scenario.onActivity { activity ->
                        menu(activity)?.childFragmentManager?.findFragmentByTag(StoriesFragment.TAG)?.view?.let { view ->
                            stories = FragmentStoriesBinding.bind(view)
                            val adapter = stories!!.rvStories.adapter as androidx.recyclerview.widget.ListAdapter<BilingualStory, *>
                            ready = adapter.currentList.any { row -> row.title == storyTitle } && !stories!!.refreshStories.isRefreshing
                        }
                    }; ready }
                    println("PASS: Story pull gesture and automatic refresh after reader; level selection preserved")
                }
                scenario.onActivity { FragmentMenuBinding.bind(menu(it)!!.requireView()).lnLearn.performClick() }
                var learn: FragmentLearnBinding? = null
                await("Learn opened") { scenario.onActivity { menu(it)?.childFragmentManager?.findFragmentByTag(LearnFragment.TAG)?.view?.let { view -> learn = FragmentLearnBinding.bind(view) } }; learn != null }
                scenario.onActivity { learn!!.btnDictation.performClick() }
                var dictation: DictationDialog? = null
                fun dictationRoot() = dictation?.dialog?.window?.decorView
                await("New listening lesson loaded automatically") { var ready = false; scenario.onActivity {
                    dictation = menu(it)?.childFragmentManager?.findFragmentByTag(DictationDialog.TAG) as? DictationDialog
                    val state = dictation?.let { dialog -> ViewModelProvider(dialog)[DictationVM::class.java].state.value }
                    val lesson = state?.lessons?.firstOrNull { row -> row.id == "qa-sync-$marker" }
                    ready = lesson != null && dictationRoot()?.let { root -> nodes(root).any { node -> node.tag == "lesson:qa-sync-$marker" } } == true
                    if (ready) {
                        assertEquals(2, lesson!!.sentences.size)
                        assertEquals("My sister makes breakfast for us.", lesson.sentences[1].text)
                        assertEquals("Chị tôi làm bữa sáng cho chúng tôi.", lesson.sentences[1].translation)
                        val card = nodes(dictationRoot()!!).first { node -> node.tag == "lesson:qa-sync-$marker" }
                        card.requestRectangleOnScreen(Rect(0, 0, card.width, card.height), true)
                    }
                }; ready }
                if (testWebCrud) {
                    webAction("dictation-edit")
                    if (testOffline) {
                        scenario.moveToState(Lifecycle.State.CREATED); scenario.moveToState(Lifecycle.State.RESUMED)
                        await("Offline listening refresh retains cached lesson") { var ready = false; scenario.onActivity {
                            val state = ViewModelProvider(dictation!!)[DictationVM::class.java].state.value
                            ready = !state.loading && state.message.contains("Đang dùng dữ liệu trên máy") && state.lessons.any { row -> row.id == "qa-sync-$marker" && row.title == "QA Listening $marker" }
                            if (ready) capture(dictationRoot()!!, "resource-offline-dictation-edit.png")
                        }; ready }
                        webAction("dictation-edit-reconnect")
                    }
                    scenario.moveToState(Lifecycle.State.CREATED); scenario.moveToState(Lifecycle.State.RESUMED)
                    await("Web listening edit appears on returning to app") { var ready = false; scenario.onActivity {
                        val lesson = ViewModelProvider(dictation!!)[DictationVM::class.java].state.value.lessons.firstOrNull { row -> row.id == "qa-sync-$marker" }
                        ready = lesson?.title == "QA Listening $marker edited" && texts(dictationRoot()).contains(lesson.title)
                        if (ready) { assertEquals("MEDIUM", lesson!!.level); assertEquals("Chủ đề đã sửa", lesson.topic); assertEquals(firstTranslation, lesson.sentences[0].translation) }
                    }; ready }
                }
                if (testRefresh) {
                    rename("dictation", "qa-sync-$marker", "QA Listening $marker pull")
                    var swipe: SwipeRefreshLayout? = null
                    scenario.onActivity { swipe = nodes(dictationRoot()!!).filterIsInstance<SwipeRefreshLayout>().single() }
                    swipeDown(swipe!!)
                    await("Listening pull refresh downloads updated title") { var ready = false; scenario.onActivity {
                        ready = texts(dictationRoot()).contains("QA Listening $marker pull") && !swipe!!.isRefreshing
                    }; ready }
                }
                scenario.onActivity {
                    capture(dictationRoot()!!, "resource-sync-app-dictation.png")
                    val card = nodes(dictationRoot()!!).first { node -> node.tag == "lesson:qa-sync-$marker" }
                    nodes(card).filterIsInstance<TextView>().first { node -> node.text.toString().startsWith("Bắt đầu nghe") }.performClick()
                }
                await("First of two sentences opened") { var ready = false; scenario.onActivity { ready = texts(dictationRoot()).contains("CÂU 1 / 2") }; ready }
                if (testRefresh) {
                    scenario.onActivity {
                        assertFalse(nodes(dictationRoot()!!).filterIsInstance<SwipeRefreshLayout>().single().isEnabled)
                        nodes(dictationRoot()!!).filterIsInstance<EditText>().first().setText("My unfinished sentence")
                    }
                    scenario.moveToState(Lifecycle.State.CREATED); scenario.moveToState(Lifecycle.State.RESUMED)
                    scenario.onActivity { assertEquals("My unfinished sentence", nodes(dictationRoot()!!).filterIsInstance<EditText>().first().text.toString()) }
                }
                scenario.onActivity { nodes(dictationRoot()!!).first { node -> node.contentDescription == "Phát audio" }.performClick() }
                await("Uploaded web audio plays on Android") { var ready = false; scenario.onActivity { ready = texts(dictationRoot()).any { text -> text.startsWith("Đang phát") } }; ready }
                assertTrue(DictationStore.audioFile("qa-sync-$marker", 0).length() > 44)
                scenario.onActivity {
                    nodes(dictationRoot()!!).filterIsInstance<EditText>().first().setText("I usually wake up at seven.")
                    nodes(dictationRoot()!!).filterIsInstance<TextView>().first { node -> node.text.toString() == "Kiểm tra" }.performClick()
                }
                await("Listening answer and translation correct") { var ready = false; scenario.onActivity {
                    ready = texts(dictationRoot()).contains(firstTranslation)
                    if (ready) capture(dictationRoot()!!, "resource-sync-app-dictation-checked.png")
                }; ready }
                if (testWebCrud) {
                    // Ensure this particular attempt reached the backend before archiving.
                    // Other disposable QA attempts may still be waiting in the device outbox.
                    val active = runBlocking(Dispatchers.Main) { ViewModelProvider(dictation!!)[DictationVM::class.java].state.value.active!! }
                    runBlocking {
                        val remote = ApiClient.retrofit.create(DictationApi::class.java).save("Bearer ${auth.accessToken}", active.id, active.state).result!!
                        assertEquals(active.id, remote.id)
                        assertEquals("I usually wake up at seven.", remote.state.answers[0])
                    }
                    webAction("dictation-delete")
                    scenario.onActivity { nodes(dictationRoot()!!).first { node -> node.contentDescription == "Quay lại" }.performClick() }
                    if (testOffline) {
                        await("Offline listening deletion keeps last known catalog") { var ready = false; scenario.onActivity {
                            val state = ViewModelProvider(dictation!!)[DictationVM::class.java].state.value
                            ready = !state.loading && state.message.contains("Đang dùng dữ liệu trên máy") && state.lessons.any { row -> row.id == "qa-sync-$marker" && !row.archived }
                            if (ready) capture(dictationRoot()!!, "resource-offline-dictation-delete.png")
                        }; ready }
                        webAction("dictation-delete-reconnect")
                        var swipe: SwipeRefreshLayout? = null
                        scenario.onActivity { swipe = nodes(dictationRoot()!!).filterIsInstance<SwipeRefreshLayout>().single() }
                        swipeDown(swipe!!)
                    }
                    await("Deleted listening lesson hidden from catalog") { var ready = false; scenario.onActivity {
                        val state = ViewModelProvider(dictation!!)[DictationVM::class.java].state.value
                        ready = state.lessons.any { row -> row.id == "qa-sync-$marker" && row.archived } && nodes(dictationRoot()!!).none { node -> node.tag == "lesson:qa-sync-$marker" }
                        if (ready) capture(dictationRoot()!!, "resource-crud-app-dictation-deleted.png")
                    }; ready }
                    scenario.onActivity { nodes(dictationRoot()!!).filterIsInstance<TextView>().first { node -> node.text.toString() == "Đã luyện" }.performClick() }
                    await("Deleted listening lesson retains history") { var ready = false; scenario.onActivity {
                        val title = nodes(dictationRoot()!!).filterIsInstance<TextView>().firstOrNull { node -> node.text.toString() == "QA Listening $marker edited" }
                        val card = title?.parent as? View
                        val button = card?.let { view -> nodes(view).filterIsInstance<TextView>().firstOrNull { node -> node.text.toString() == "Học tiếp" } }
                        if (button != null) { button.performClick(); ready = true }
                    }; ready }
                    await("Archived listening attempt reopens intact") { var ready = false; scenario.onActivity {
                        ready = texts(dictationRoot()).contains("CÂU 1 / 2") && nodes(dictationRoot()!!).filterIsInstance<EditText>().any { input -> input.text.toString() == "I usually wake up at seven." }
                        if (ready) capture(dictationRoot()!!, "resource-crud-app-dictation-history.png")
                    }; ready }
                }
                if (testRefresh) {
                    rename("dictation", "qa-sync-$marker", "QA Listening $marker return")
                    scenario.onActivity { nodes(dictationRoot()!!).first { node -> node.contentDescription == "Quay lại" }.performClick() }
                    await("Returning from exercise automatically refreshes catalog") { var ready = false; scenario.onActivity {
                        ready = texts(dictationRoot()).contains("QA Listening $marker return")
                    }; ready }
                    println("PASS: Listening pull gesture and automatic refresh after exercise; draft preserved across resume and swipe disabled during exercise")
                }
                scenario.onActivity { dictation!!.dismiss() }
                println("PASS: Web listening lesson has both sentences/translations; uploaded audio plays and answer checks correctly")
                scenario.onActivity { learn!!.btnConversation.performClick() }
                var conversation: ConversationDialog? = null
                var conversationTitle = "QA Conversation $marker"
                fun conversationRoot() = conversation?.dialog?.window?.decorView
                await("New conversation appears automatically") { var ready = false; scenario.onActivity {
                    conversation = menu(it)?.childFragmentManager?.findFragmentByTag("conversation-practice") as? ConversationDialog
                    val state = conversation?.let { dialog -> ViewModelProvider(dialog)[ConversationVM::class.java].state.value }
                    val entry = state?.catalog?.scenarios?.firstOrNull { row -> row.id == "qa-chat-$marker" }
                    ready = entry != null && texts(conversationRoot()).contains("QA Conversation $marker")
                    if (ready) {
                        assertEquals("a friendly station ticket clerk", entry!!.role)
                        assertEquals("Hello! Where would you like to travel today?", entry.opening)
                        assertEquals(2, entry.objectives.size)
                        val card = nodes(conversationRoot()!!).first { node -> node.isClickable && node.contentDescription?.toString()?.startsWith("QA Conversation $marker.") == true }
                        card.requestRectangleOnScreen(Rect(0, 0, card.width, card.height), true)
                    }
                }; ready }
                if (testWebCrud) {
                    webAction("conversation-edit")
                    if (testOffline) {
                        scenario.moveToState(Lifecycle.State.CREATED); scenario.moveToState(Lifecycle.State.RESUMED)
                        await("Offline scenario refresh keeps cached title") { var ready = false; scenario.onActivity {
                            val state = ViewModelProvider(conversation!!)[ConversationVM::class.java].state.value
                            ready = state.offline && !state.busy && texts(conversationRoot()).contains(conversationTitle)
                            if (ready) capture(conversationRoot()!!, "resource-offline-conversation-edit.png")
                        }; ready }
                        webAction("conversation-edit-reconnect")
                    }
                    conversationTitle += " edited"
                    scenario.moveToState(Lifecycle.State.CREATED); scenario.moveToState(Lifecycle.State.RESUMED)
                    await("Web conversation edit appears on returning to app") { var ready = false; scenario.onActivity {
                        val entry = ViewModelProvider(conversation!!)[ConversationVM::class.java].state.value.catalog?.scenarios?.firstOrNull { row -> row.id == "qa-chat-$marker" }
                        ready = entry?.title == conversationTitle && texts(conversationRoot()).contains(conversationTitle)
                        if (ready) { assertEquals("a helpful railway ticket agent", entry!!.role); assertEquals(opening, entry.opening); assertEquals("Xác nhận điểm đến", entry.objectives[0].label) }
                    }; ready }
                }
                if (testRefresh) {
                    conversationTitle += " pull"
                    rename("conversation", "qa-chat-$marker", conversationTitle)
                    var swipe: SwipeRefreshLayout? = null
                    scenario.onActivity { swipe = nodes(conversationRoot()!!).filterIsInstance<SwipeRefreshLayout>().single() }
                    swipeDown(swipe!!)
                    await("Conversation pull refresh downloads new title") { var ready = false; scenario.onActivity {
                        ready = texts(conversationRoot()).contains(conversationTitle) && !swipe!!.isRefreshing
                    }; ready }
                }
                scenario.onActivity {
                    capture(conversationRoot()!!, "resource-sync-app-conversation.png")
                    nodes(conversationRoot()!!).first { node -> node.isClickable && node.contentDescription?.toString()?.startsWith("$conversationTitle.") == true }.performClick()
                }
                var sheet: Dialog? = null
                await("Both web objectives visible in scenario preview") { var ready = false; scenario.onActivity {
                    val field = ConversationDialog::class.java.getDeclaredField("scenarioSheet").apply { isAccessible = true }
                    sheet = field.get(conversation) as? Dialog
                    val content = sheet?.window?.decorView
                    ready = texts(content).containsAll(listOf(if (testWebCrud) "Xác nhận điểm đến" else "Nêu điểm đến", "Hỏi giá vé"))
                    if (ready) capture(content!!, "resource-sync-app-conversation-preview.png")
                }; ready }
                scenario.onActivity { nodes(sheet!!.window!!.decorView).first { node -> node.tag == "conversation-start-scenario" }.performClick() }
                await("Custom scenario opens with correct greeting") { var ready = false; scenario.onActivity {
                    val state = ViewModelProvider(conversation!!)[ConversationVM::class.java].state.value
                    ready = state.session?.scenarioId == "qa-chat-$marker" && texts(conversationRoot()).contains(opening)
                    if (ready) capture(conversationRoot()!!, "resource-sync-app-conversation-opening.png")
                }; ready }
                if (testWebCrud) {
                    var sessionId = ""
                    scenario.onActivity { sessionId = ViewModelProvider(conversation!!)[ConversationVM::class.java].state.value.session!!.id }
                    webAction("conversation-delete")
                    scenario.onActivity { DialogConversationBinding.bind(conversation!!.requireView()).closeConversation.performClick() }
                    await("Return to archived scenario list") {
                        instrumentation.uiAutomation.rootInActiveWindow?.findAccessibilityNodeInfosByText("Về tình huống")
                            ?.firstOrNull { it.isClickable }?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) == true
                    }
                    if (testOffline) {
                        await("Offline archived conversation remains in last known catalog") { var ready = false; scenario.onActivity {
                            val state = ViewModelProvider(conversation!!)[ConversationVM::class.java].state.value
                            ready = state.offline && !state.busy && state.session == null && state.catalog?.scenarios?.any { entry -> entry.id == "qa-chat-$marker" } == true
                            if (ready) capture(conversationRoot()!!, "resource-offline-conversation-delete.png")
                        }; ready }
                        webAction("conversation-delete-reconnect")
                        var swipe: SwipeRefreshLayout? = null
                        scenario.onActivity { swipe = nodes(conversationRoot()!!).filterIsInstance<SwipeRefreshLayout>().single() }
                        swipeDown(swipe!!)
                    }
                    await("Deleted conversation hidden; pinned session retained") { var ready = false; scenario.onActivity {
                        val state = ViewModelProvider(conversation!!)[ConversationVM::class.java].state.value
                        ready = !state.busy && state.session == null && state.catalog?.scenarios?.none { entry -> entry.id == "qa-chat-$marker" } == true && state.history.any { entry -> entry.id == sessionId }
                        if (ready) {
                            assertTrue(nodes(conversationRoot()!!).none { node -> node.contentDescription?.toString()?.startsWith("$conversationTitle.") == true })
                            capture(conversationRoot()!!, "resource-crud-app-conversation-deleted.png")
                            val title = nodes(conversationRoot()!!).filterIsInstance<TextView>().first { node -> node.text.toString() == conversationTitle }
                            nodes(title.parent as View).filterIsInstance<TextView>().first { node -> node.text.toString().startsWith("Tiếp tục") }.performClick()
                        }
                    }; ready }
                    await("Archived conversation history reopens") { var ready = false; scenario.onActivity {
                        ready = ViewModelProvider(conversation!!)[ConversationVM::class.java].state.value.session?.id == sessionId && texts(conversationRoot()).contains(opening)
                        if (ready) capture(conversationRoot()!!, "resource-crud-app-conversation-history.png")
                    }; ready }
                    File(instrumentation.targetContext.filesDir, "test-artifacts/resource-crud-state.txt").writeText("$marker:done")
                }
                if (testRefresh) {
                    var sessionId = ""
                    scenario.onActivity {
                        assertFalse(nodes(conversationRoot()!!).filterIsInstance<SwipeRefreshLayout>().single().isEnabled)
                        sessionId = ViewModelProvider(conversation!!)[ConversationVM::class.java].state.value.session!!.id
                    }
                    scenario.moveToState(Lifecycle.State.CREATED); scenario.moveToState(Lifecycle.State.RESUMED)
                    scenario.onActivity { assertEquals(sessionId, ViewModelProvider(conversation!!)[ConversationVM::class.java].state.value.session!!.id) }
                    conversationTitle += " return"
                    rename("conversation", "qa-chat-$marker", conversationTitle)
                    scenario.onActivity { DialogConversationBinding.bind(conversation!!.requireView()).closeConversation.performClick() }
                    await("Return to scenario confirmation") {
                        val root = instrumentation.uiAutomation.rootInActiveWindow
                        val button = root?.findAccessibilityNodeInfosByText("Về tình huống")?.firstOrNull { it.isClickable }
                        button?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) == true
                    }
                    await("Returning from conversation refreshes catalog") { var ready = false; scenario.onActivity {
                        ready = ViewModelProvider(conversation!!)[ConversationVM::class.java].state.value.session == null && texts(conversationRoot()).contains(conversationTitle)
                    }; ready }
                    println("PASS: Conversation pull gesture and automatic refresh after session; active session preserved on resume")
                }
                scenario.onActivity { conversation!!.dismiss() }
                println("PASS: Web conversation role, two objectives and opening arrive intact; new session opens in Android")
            }
        } finally { previous.forEach { (key, value) -> if (value == null) preferences.clearPref(key) else preferences.savePref(key, value) } }
        instrumentation.waitForIdleSync()
    }
}
