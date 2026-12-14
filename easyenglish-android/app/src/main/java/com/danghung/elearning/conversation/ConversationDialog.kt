package com.danghung.elearning.conversation

import android.Manifest
import android.app.Dialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.*
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import com.danghung.elearning.R
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.danghung.elearning.databinding.DialogConversationBinding
import com.danghung.elearning.notebook.NotebookStore
import com.danghung.elearning.record.AndroidAudioRecorder
import kotlinx.coroutines.*
import java.io.File
import java.util.Locale
import java.util.UUID

/** UI owns microphone/TTS; ViewModel owns cancellable HTTP and durable session state. */
class ConversationDialog : DialogFragment(), TextToSpeech.OnInitListener {
    private var binding: DialogConversationBinding? = null
    private val model: ConversationVM by lazy { ViewModelProvider(this)[ConversationVM::class.java] }
    private var tts: TextToSpeech? = null
    private var voiceReady = false
    private var recorder: AndroidAudioRecorder? = null
    private var clip: File? = null
    private var recording = false
    private var startedAt = 0L
    private var autoStop: Job? = null
    private var retryTurn: String? = null
    private var lastSpoken = ""
    private var lastRender = ""
    private var currentLevel = "EASY"
    private var playing = false
    private var voiceLoading = false
    private var nativeSpeechId: String? = null
    private var audioPlayer: ConversationAudioPlayer? = null
    private var scenarioSheet: ConversationScenarioSheet? = null
    private lateinit var views: ConversationViews
    private var tasksExpanded = false
    private var transcriptKey = ""
    private var showFinishedTranscript = false
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRecording() else context?.let {
            AlertDialog.Builder(it).setTitle("Cần quyền micro")
                .setMessage("Cho phép micro để luyện nói. Bạn vẫn có thể nhập câu bằng bàn phím.")
                .setNegativeButton("Để sau", null).setPositiveButton("Mở cài đặt") { _, _ ->
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${it.packageName}")))
                }.show()
        }
    }
    override fun onCreateDialog(state: Bundle?) = Dialog(requireContext(), com.google.android.material.R.style.Theme_MaterialComponents_Light_NoActionBar)
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        DialogConversationBinding.inflate(inflater, container, false).also { binding = it }.root
    override fun onViewCreated(view: View, state: Bundle?) {
        val b = binding!!
        views = ConversationViews(requireContext())
        b.refreshConversation.setColorSchemeColors(Color.parseColor("#2861EF"))
        b.refreshConversation.setOnChildScrollUpCallback { _, _ -> b.conversationScroll.canScrollVertically(-1) }
        b.refreshConversation.setOnRefreshListener {
            model.load()
            b.refreshConversation.isRefreshing = model.state.value.busy && model.state.value.session == null
        }
        childFragmentManager.setFragmentResultListener(ConversationFinishDialog.RESULT_KEY, viewLifecycleOwner) { _, _ ->
            val current = model.state.value
            if (current.session != null && current.session.status != "FINISHED" && !current.busy && !current.offline) {
                model.send("FINISH")
            }
        }
        currentLevel = state?.getString("level") ?: "EASY"
        ViewCompat.setOnApplyWindowInsetsListener(b.root) { root, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime())
            root.setPadding(dp(20) + bars.left, dp(8) + bars.top, dp(20) + bars.right, dp(8) + maxOf(bars.bottom, keyboard.bottom))
            insets
        }
        b.root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateStageVisibility() }
        tts = TextToSpeech(requireContext(), this)
        audioPlayer = ConversationAudioPlayer(viewLifecycleOwner.lifecycleScope, requireContext().cacheDir,
            onLoading = { voiceLoading = true; updateStatus() },
            onPlaying = { voiceLoading = false; playing = true; updateStatus() },
            onDone = { voiceLoading = false; playing = false; updateStatus() })
        b.closeConversation.setOnClickListener { navigateBack() }
        b.taskSummary.setOnClickListener {
            tasksExpanded = !tasksExpanded
            b.taskDetails.visibility = if (tasksExpanded) View.VISIBLE else View.GONE
            b.taskChevron.rotation = if (tasksExpanded) 180f else 0f
            b.taskSummary.contentDescription = if (tasksExpanded) "Thu gọn nhiệm vụ" else "Mở rộng nhiệm vụ"
            updateStageVisibility()
        }
        b.retryConversation.setOnClickListener { if (model.hasPending()) model.retry() else if (model.state.value.session != null) model.open(model.state.value.session!!.id) else model.load() }
        b.conversationMic.setOnClickListener {
            if (recording) stopRecording(true)
            else if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startRecording()
            else permission.launch(Manifest.permission.RECORD_AUDIO)
        }
        b.conversationHint.setOnClickListener { stopSpeech(); model.send("HINT") }
        b.conversationMore.setOnClickListener {
            if (model.state.value.session != null) showMore() else showHistory()
        }
        b.conversationEnd.setOnClickListener { stopRecording(false); finishSession() }
        b.conversationType.setOnClickListener { inputText() }
        b.conversationSend.setOnClickListener {
            val text = b.conversationText.text.toString().trim()
            if (text.isBlank()) { b.conversationText.error = "Hãy nhập câu trả lời"; return@setOnClickListener }
            stopSpeech()
            model.send(if (retryTurn == null) "TURN" else "RETRY", text, retryTurn.orEmpty())
            retryTurn = null; b.retryTarget.visibility = View.GONE; b.conversationText.text.clear()
            (requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(b.conversationText.windowToken,0)
            b.conversationText.clearFocus()
            b.conversationCompose.visibility = View.GONE
            updateStageVisibility()
        }
        b.conversationSlow.setOnCheckedChangeListener { _, checked ->
            tts?.setSpeechRate(if (checked) .78f else .94f)
            audioPlayer?.setSlow(checked)
        }
        b.conversationCaptions.setOnCheckedChangeListener { _, _ -> lastRender = ""; render(model.state.value) }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { model.state.collect { render(it) } }
        }
        render(model.state.value)
    }
    override fun onResume() {
        super.onResume()
        if (model.state.value.session == null) model.load()
    }
    override fun onStart() {
        super.onStart()
        dialog?.window?.apply {
            setLayout(-1, -1)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            WindowCompat.setDecorFitsSystemWindows(this, false)
            WindowCompat.getInsetsController(this, binding!!.root).apply {
                isAppearanceLightStatusBars = true
                isAppearanceLightNavigationBars = true
            }
        }
        binding?.root?.let { ViewCompat.requestApplyInsets(it) }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("level", currentLevel)
        super.onSaveInstanceState(outState)
    }
    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val engine = tts ?: return
            val code = engine.setLanguage(Locale.US)
            voiceReady = code != TextToSpeech.LANG_MISSING_DATA && code != TextToSpeech.LANG_NOT_SUPPORTED
            engine.voices?.filter { it.locale.language == "en" && !it.isNetworkConnectionRequired }
                ?.maxWithOrNull(compareBy<android.speech.tts.Voice> { if (it.locale.country == "US") 1 else 0 }
                    .thenBy { it.quality }.thenBy { -it.latency })?.let { engine.voice = it }
            engine.setPitch(1.04f)
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) { activity?.runOnUiThread { if (id == nativeSpeechId) { playing = true; updateStatus() } } }
                override fun onDone(id: String?) { activity?.runOnUiThread { if (id == nativeSpeechId) { playing = false; updateStatus() } } }
                @Deprecated("Legacy TTS callback") override fun onError(id: String?) { activity?.runOnUiThread { playing = false; message("Không phát được giọng nói. Bạn có thể đọc phụ đề hoặc thử nghe lại."); updateStatus() } }
            })
        }
        activity?.runOnUiThread {
            if (binding != null) { lastRender = ""; render(model.state.value) }
        }
    }
    private fun dp(value: Int) = views.dp(value)
    private fun label(value: String, size: Float = 14f, bold: Boolean = false, color: String = "#1D293D") =
        views.label(value, size, bold, Color.parseColor(color))
    private fun button(value: String, solid: Boolean = false, action: () -> Unit) =
        views.button(value, solid, action).apply { isEnabled = !model.state.value.busy && !recording }
    private fun card(parent: LinearLayout, color: String = "#FFFFFF") = views.card(parent, color)
    private fun render(state: ConversationState) {
        val b = binding ?: return
        if (model.owner != com.danghung.elearning.learning.ReviewReminder.currentIdentity()) { dismiss(); return }
        b.conversationMessage.text = state.message
        b.conversationMessage.visibility = if (state.message.isNotEmpty()) View.VISIBLE else View.GONE
        b.retryConversation.visibility = if (state.message.isNotEmpty() && !state.busy) View.VISIBLE else View.GONE
        b.voiceControls.visibility = if (ConversationFeedbackPresentation.showVoiceControls(state.session, retryTurn)) View.VISIBLE else View.GONE
        b.refreshConversation.isEnabled = state.session == null
        b.refreshConversation.isRefreshing = state.session == null && state.busy
        b.taskPanel.visibility = if (state.session != null) View.VISIBLE else View.GONE
        b.conversationMore.setIconResource(if (state.session == null) R.drawable.ic_conversation_history else R.drawable.ic_conversation_more)
        b.conversationMore.contentDescription = if (state.session == null) "Lịch sử trò chuyện" else "Thêm lựa chọn"
        updateStageVisibility()
        updateStatus()
        val renderKey = "${state.session}|${state.catalog}|${state.history}|${state.busy}|${currentLevel}|${b.conversationCaptions.isChecked}|$showFinishedTranscript"
        if (lastRender == renderKey) return
        lastRender = renderKey
        b.conversationContent.removeAllViews()
        if (state.session == null) renderCatalog(state) else renderSession(state.session, state.catalog)
    }
    private fun renderCatalog(state: ConversationState) {
        val b = binding ?: return
        b.conversationTitle.text = "Luyện giao tiếp"
        ConversationCatalogView(requireContext()).render(
            b.conversationContent, state, currentLevel,
            onLevel = { currentLevel = it; lastRender = ""; render(model.state.value) },
            onScenario = { confirmScenario(it) },
            onOpen = { stopSpeech(); model.open(it) }
        )
    }

    private fun confirmScenario(scenario: Scenario) {
        if (model.state.value.busy || model.state.value.offline) return
        scenarioSheet?.dismiss()
        scenarioSheet = ConversationScenarioSheet(requireContext(), scenario, currentLevel) {
            lastSpoken = ""
            showFinishedTranscript = false
            tasksExpanded = false
            model.start(scenario.id, currentLevel)
        }.also { it.show() }
    }
    private fun renderSession(session: ConversationSession, catalog: Catalog?) {
        val b = binding!!; val column = b.conversationContent
        val scenario = session.scenario ?: catalog?.scenarios?.firstOrNull { it.id == session.scenarioId }
        b.conversationTitle.text = scenario?.title ?: "Luyện giao tiếp"
        renderTasks(session, scenario)
        fun bubble(text: String, bot: Boolean, title: String = if (bot) "AI Partner" else "Bạn") {
            views.bubble(column, text, bot, title, b.conversationCaptions.isChecked || title == "Gợi ý cho bạn") { speak(text) }
        }
        val opening = scenario?.opening.orEmpty()
        val finished = session.status == "FINISHED"
        if (finished) {
            column.addView(label(if (showFinishedTranscript) "Hội thoại của bạn" else "Nhận xét cuộc trò chuyện", 22f, true))
            column.addView(button(if (showFinishedTranscript) "← Quay lại nhận xét" else "Xem lại hội thoại") {
                showFinishedTranscript = !showFinishedTranscript
                transcriptKey = ""
                render(model.state.value)
            })
            if (!showFinishedTranscript && session.events.none { it.action == "FINISH" }) {
                column.addView(label("Chưa tải được nhận xét của phiên này."))
                column.addView(button("Tải lại nhận xét") { model.open(session.id) })
            }
        }
        if ((!finished || showFinishedTranscript) && opening.isNotBlank()) bubble(opening, true)
        var feedbackAnchor: View? = null
        ConversationFeedbackPresentation.events(session, showFinishedTranscript).forEach { event ->
            when (event.action) {
                "TURN" -> {
                    bubble(event.text, false)
                    val actions = LinearLayout(requireContext())
                    actions.addView(button("Sửa câu này") { stopSpeech(); model.send("COACH", target = event.id) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
                    actions.addView(button("Nói lại") { chooseRetry(event.id) }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
                    column.addView(actions)
                    bubble(event.reply, true)
                }
                "HINT" -> bubble(event.reply, true, "Gợi ý cho bạn")
                "REPHRASE" -> bubble(event.reply, true, "Nói dễ hơn")
                "RETRY" -> { bubble(event.text, false, "Bản nói lại"); feedbackAnchor = renderCoach(event, column) }
                "COACH", "FINISH" -> feedbackAnchor = renderCoach(event, column)
            }
        }
        if (session.status == "FINISHED") {
            card(column, "#EAF7F3").apply {
                addView(label("Bạn đã hoàn thành phiên luyện", 18f, true))
                addView(label("Xem lại nhận xét, chọn một câu để nói lại hoặc bắt đầu tình huống khác.", color = "#516178"))
                addView(button("Luyện lại tình huống", true) { stopSpeech(); retryTurn = null; model.start(session.scenarioId, session.level) })
            }
        } else if (session.events.count { it.action == "TURN" } >= 5) {
            column.addView(button("Kết thúc và xem nhận xét", true) { finishSession() })
        }
        if (session.status == "FINISHED") {
            column.addView(button("Chọn tình huống khác") { returnToCatalog() })
        }
        val last = session.events.lastOrNull()
        val autoText = last?.takeIf { it.action in listOf("TURN", "REPHRASE") }?.reply ?: if (session.events.isEmpty()) opening else ""
        val speechId = session.id + ":" + (last?.id ?: "opening")
        if (autoText.isNotBlank() && lastSpoken != speechId && !recording) { lastSpoken = speechId; speak(autoText) }
        val nextKey = session.id + ":" + (last?.id ?: "")
        if (transcriptKey != nextKey) {
            transcriptKey = nextKey
            val target = feedbackAnchor?.takeIf { last?.action in setOf("COACH", "RETRY") }
            column.doOnLayout {
                if (binding !== b) return@doOnLayout
                when {
                    finished -> b.conversationScroll.scrollTo(0, 0)
                    target != null -> b.conversationScroll.smoothScrollTo(0, target.top)
                    else -> b.conversationScroll.fullScroll(View.FOCUS_DOWN)
                }
            }
        }
    }
    private fun renderTasks(session: ConversationSession, scenario: Scenario?) {
        val b = binding ?: return
        val completed = session.objectives.map { it.objective_id }.toSet()
        val tasks = scenario?.objectives.orEmpty()
        val count = tasks.count { it.id in completed }
        b.conversationLevel.text = levelName(session.level)
        b.taskProgressLabel.text = "$count/${tasks.size} nhiệm vụ"
        b.taskProgress.max = tasks.size.coerceAtLeast(1)
        b.taskProgress.progress = count
        b.taskSummary.contentDescription = "$count/${tasks.size} nhiệm vụ. ${if (tasksExpanded) "Thu gọn" else "Mở rộng"}"
        b.taskDetails.visibility = if (tasksExpanded) View.VISIBLE else View.GONE
        b.taskChevron.rotation = if (tasksExpanded) 180f else 0f
        b.taskDetails.removeAllViews()
        tasks.forEach {
            b.taskDetails.addView(label("${if (it.id in completed) "✓" else "○"} ${it.label}", 13f).apply {
                setPadding(0, dp(8), 0, dp(4))
            })
        }
    }
    private fun renderCoach(event: ConversationEvent, column: LinearLayout): View =
        card(column, "#F0F8F7").apply {
            addView(label(if (event.action == "FINISH") "Nhìn lại cuộc trò chuyện" else "Góc luyện tập", 18f, true, "#087E75"))
            event.result.strengths.orEmpty().forEach { addView(label("✓ $it", 14f)) }
            event.result.corrections.orEmpty().forEach { correction ->
                addView(label("Bạn nói: ${correction.original}", 14f, color = "#68778E"))
                addView(label(correction.improved, 16f, true))
                addView(label(correction.explanation, 14f))
                addView(button("Luyện lại câu này") { chooseRetry(correction.turn_id) })
            }
            event.result.retry_comparison?.takeIf { it.isNotBlank() }?.let { addView(label(it, 14f)) }
            event.result.vocabulary.orEmpty().forEach { word ->
                addView(label("${word.term} · ${word.meaning}", 15f, true))
                addView(label(word.example, 13f, color = "#68778E"))
                addView(button("Lưu từ vào sổ tay") {
                    viewLifecycleOwner.lifecycleScope.launch {
                        try { NotebookStore.vocabulary(model.owner, word.term, word.meaning, word.example); message("Đã lưu từ trên máy. Mở Sổ tay để lưu lâu dài khi cần.") }
                        catch (_: Exception) { message("Chưa lưu được từ. Hãy thử lại.") }
                    }
                })
            }
        }
    private fun chooseRetry(id: String) {
        retryTurn = id; stopSpeech()
        binding?.retryTarget?.apply { visibility = View.VISIBLE; text = "Đang luyện lại câu đã chọn · Chạm đây để hủy"; setOnClickListener { retryTurn = null; visibility = View.GONE; render(model.state.value) } }
        binding?.conversationMic?.isEnabled = true
        binding?.voiceControls?.visibility = View.VISIBLE
        updateStageVisibility()
        updateStatus()
        message("Bấm mic để nói lại. Bản cũ vẫn được giữ.")
    }
    private fun showMore() {
        val session = model.state.value.session ?: return
        AlertDialog.Builder(requireContext()).setItems(arrayOf("Nói dễ hơn", "Nhập câu bằng bàn phím", "Dừng phát tiếng", "Cài giọng tiếng Anh", "Kết thúc và nhận xét", "Về tình huống & lịch sử")) { _, index ->
            when (index) {
                0 -> { stopSpeech(); if (session.status == "ACTIVE") model.send("REPHRASE") }
                1 -> inputText()
                2 -> stopSpeech()
                3 -> runCatching { startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)) }.onFailure { message("Mở Cài đặt → Chuyển văn bản thành giọng nói để thêm giọng tiếng Anh.") }
                4 -> finishSession()
                5 -> returnToCatalog()
            }
        }.show()
    }
    private fun inputText() {
        if (model.state.value.session?.status == "FINISHED" && retryTurn == null) { message("Chọn Nói lại ở một câu để luyện tiếp."); return }
        val b = binding ?: return
        val show = b.conversationCompose.visibility != View.VISIBLE
        b.conversationCompose.visibility = if (show) View.VISIBLE else View.GONE
        updateStageVisibility()
        val keyboard = requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        if (show) {
            b.conversationText.requestFocus()
            b.conversationText.post {
                if (binding === b && b.conversationCompose.visibility == View.VISIBLE && b.conversationText.hasFocus()) {
                    keyboard.showSoftInput(b.conversationText, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
                }
            }
        } else keyboard.hideSoftInputFromWindow(b.conversationText.windowToken, 0)
    }

    private fun finishSession() {
        val current = model.state.value
        if (current.session == null || current.session.status == "FINISHED" || current.busy || current.offline) return
        if (childFragmentManager.isStateSaved || childFragmentManager.findFragmentByTag(ConversationFinishDialog.TAG) != null) return
        stopSpeech()
        ConversationFinishDialog().showNow(childFragmentManager, ConversationFinishDialog.TAG)
    }
    private fun startRecording() {
        if (recording || model.state.value.busy) return
        stopSpeech()
        val file = File(requireContext().cacheDir, "conversation-${UUID.randomUUID()}.m4a")
        try {
            recorder = AndroidAudioRecorder(requireContext()); recorder!!.start(file)
            clip = file; recording = true; startedAt = SystemClock.elapsedRealtime()
            updateStatus()
            autoStop = viewLifecycleOwner.lifecycleScope.launch { delay(59000); if (recording) stopRecording(true) }
        } catch (_: Exception) { file.delete(); recorder?.cancelSafely(); recorder = null; message("Không mở được micro. Kiểm tra quyền và thử lại.") }
    }
    private fun stopRecording(send: Boolean) {
        if (!recording) return
        autoStop?.cancel(); recording = false
        val file = clip; clip = null
        val duration = SystemClock.elapsedRealtime() - startedAt
        val stopped = runCatching { recorder?.stop() }.isSuccess
        recorder = null
        if (!send || !stopped || duration < 500 || file == null || file.length() == 0L) {
            file?.delete(); if (send) message("Bản thu quá ngắn hoặc chưa có tiếng. Hãy thử lại.")
        } else {
            model.send(if (retryTurn == null) "TURN" else "RETRY", target = retryTurn.orEmpty(), audio = file)
            retryTurn = null; binding?.retryTarget?.visibility = View.GONE
        }
        updateStatus()
    }
    private fun AndroidAudioRecorder.cancelSafely() { runCatching { stop() } }
    private fun speak(text: String) {
        if (recording) return
        stopSpeech()
        val state = model.state.value
        val session = state.session
        val event = session?.events?.lastOrNull { it.reply == text && it.action in listOf("TURN", "HINT", "REPHRASE") }
        val opening = session?.scenario?.opening ?: state.catalog?.scenarios?.firstOrNull { it.id == session?.scenarioId }?.opening
        val eventId = event?.id ?: if (text == opening) "opening" else null
        if (session != null && eventId != null && !state.offline) {
            audioPlayer?.speak(session.id, eventId, binding?.conversationSlow?.isChecked == true) { nativeSpeak(text) }
        } else nativeSpeak(text)
    }
    private fun nativeSpeak(text: String) {
        if (binding == null || recording) return
        if (!voiceReady) { message("Chưa phát được giọng nói. Bạn có thể bật phụ đề hoặc cài giọng tiếng Anh."); return }
        tts?.setSpeechRate(if (binding?.conversationSlow?.isChecked == true) .78f else .94f)
        nativeSpeechId = UUID.randomUUID().toString()
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, nativeSpeechId)
    }
    private fun stopSpeech() { audioPlayer?.stop(); nativeSpeechId = null; tts?.stop(); voiceLoading = false; playing = false; updateStatus() }
    private fun updateStatus() {
        val b = binding ?: return
        val state = model.state.value
        val busy = state.busy
        b.conversationHint.isEnabled = !busy && !recording && !state.offline && state.session?.status == "ACTIVE"
        b.conversationMore.isEnabled = !busy && !recording
        b.conversationType.isEnabled = !busy && !recording && !state.offline
        b.conversationSend.isEnabled = !busy && !recording && !state.offline
        b.conversationEnd.isEnabled = !busy && !recording && !state.offline && state.session?.status == "ACTIVE"
        b.conversationMic.isEnabled = recording || (!busy && !state.offline && (state.session?.status == "ACTIVE" || retryTurn != null))
        b.voiceAvatar.reaction = MascotReaction.from(state.session?.events?.lastOrNull())
        b.voiceAvatar.mode = when { recording -> "LISTENING"; busy || voiceLoading -> "THINKING"; playing -> "SPEAKING"; else -> "READY" }
        b.voiceStatus.text = when {
            recording -> "Đang nghe bạn…"
            busy -> "AI đang suy nghĩ…"
            voiceLoading -> "Đang chuẩn bị giọng nói…"
            playing -> "AI đang nói"
            state.session?.status == "FINISHED" -> "Một cuộc trò chuyện, thêm tự tin"
            else -> "Sẵn sàng cùng bạn"
        }
        b.voiceStatus.background = views.surface(if (recording) "#FFECEE" else "#E3F5F0", 18, false)
        b.conversationMic.setIconResource(if (recording) R.drawable.ic_conversation_stop else R.drawable.ic_conversation_mic)
        b.conversationMic.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor(if (recording) "#E85C64" else "#2861EF"))
        b.conversationMic.contentDescription = if (recording) "Dừng và gửi bản thu" else "Bắt đầu thu âm"
        b.micCaption.text = when {
            recording -> "Chạm để dừng và gửi · tối đa 60 giây"
            busy -> "Đang chuẩn bị phản hồi…"
            state.session?.status == "FINISHED" && retryTurn == null -> "Chọn một câu để luyện lại"
            else -> "Chạm để nói"
        }
    }

    private fun updateStageVisibility() {
        val b = binding ?: return
        val available = b.root.height - b.root.paddingTop - b.root.paddingBottom
        val compact = available > 0 && available < dp(620)
        val visible = ConversationFeedbackPresentation.showVoiceControls(model.state.value.session, retryTurn) && b.conversationCompose.visibility != View.VISIBLE && !compact && !tasksExpanded
        val target = if (visible) View.VISIBLE else View.GONE
        if (b.voiceStage.visibility != target) b.voiceStage.visibility = target
    }

    private fun navigateBack() {
        val session = model.state.value.session
        if (session == null) { dismiss(); return }
        if (recording || session.status == "ACTIVE") {
            AlertDialog.Builder(requireContext()).setTitle("Tạm dừng trò chuyện?")
                .setMessage("Các lượt đã gửi được giữ trong lịch sử.")
                .setNegativeButton("Nói tiếp", null)
                .setPositiveButton("Về tình huống") { _, _ -> returnToCatalog() }.show()
        } else returnToCatalog()
    }

    private fun returnToCatalog() {
        stopRecording(false)
        stopSpeech()
        retryTurn = null
        binding?.conversationText?.let {
            (requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                .hideSoftInputFromWindow(it.windowToken, 0)
            it.clearFocus()
        }
        binding?.retryTarget?.visibility = View.GONE
        binding?.conversationCompose?.visibility = View.GONE
        tasksExpanded = false
        showFinishedTranscript = false
        transcriptKey = ""
        model.catalog()
    }

    private fun showHistory() {
        val b = binding ?: return
        val anchor = b.conversationContent.findViewWithTag<View>("conversation-history-anchor")
        if (anchor == null) message("Chưa có cuộc trò chuyện nào. Chọn một tình huống để bắt đầu.")
        else b.conversationScroll.smoothScrollTo(0, anchor.top)
    }
    private fun message(value: String) { binding?.conversationMessage?.apply { text = value; visibility = View.VISIBLE } }
    override fun onStop() { stopRecording(false); stopSpeech(); super.onStop() }
    override fun onDestroyView() { scenarioSheet?.dismiss(); scenarioSheet = null; autoStop?.cancel(); stopRecording(false); audioPlayer?.stop(); audioPlayer = null; tts?.shutdown(); tts = null; voiceReady = false; binding = null; lastRender = ""; super.onDestroyView() }
}
