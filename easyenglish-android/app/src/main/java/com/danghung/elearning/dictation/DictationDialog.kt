package com.danghung.elearning.dictation

import android.app.Dialog
import android.content.*
import android.graphics.Color
import android.media.AudioManager
import android.os.Bundle
import android.text.*
import android.text.style.StrikethroughSpan
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import android.view.*
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.*
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

class DictationDialog: DialogFragment() {
    companion object { const val TAG = "dictation-practice" }
    private val model by lazy { ViewModelProvider(this)[DictationVM::class.java] }
    private lateinit var ui: DictationViews
    private lateinit var body: LinearLayout
    private lateinit var actions: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var refresh: SwipeRefreshLayout
    private lateinit var heading: TextView
    private lateinit var message: TextView
    private var audio: DictationAudio? = null
    private var play: MaterialButton? = null
    private var playbackLabel: TextView? = null
    private var checkButton: MaterialButton? = null
    private var edit: EditText? = null
    private var feedbackView: View? = null
    private var lastKey = ""
    private var level = "ALL"
    private var history = false
    private var speed = 1f
    private var shownHint = 0
    private var sentenceKey = ""
    private var downloadBusy = false
    private var rootView: View? = null
    private val noisy = object: BroadcastReceiver() { override fun onReceive(context: Context?, intent: Intent?) { audio?.stop() } }
    override fun onCreateDialog(state: Bundle?) = Dialog(requireContext(), com.google.android.material.R.style.Theme_MaterialComponents_Light_NoActionBar)
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        ui = DictationViews(requireContext())
        level = state?.getString("level") ?: "ALL"; history = state?.getBoolean("history") ?: false
        speed = (state?.getFloat("speed") ?: 1f).takeIf { it in listOf(.5f, .75f, 1f) } ?: 1f
        val root = ui.column().apply { setBackgroundColor(Color.parseColor("#F6F8FD")) }
        val bar = ui.row().apply { setPadding(ui.dp(12), ui.dp(4), ui.dp(12), ui.dp(4)); setBackgroundColor(Color.parseColor("#F6F8FD")) }
        bar.addView(ui.iconButton("back", "Quay lại") { back() })
        heading = ui.text("Nghe chép chính tả", 17f, true).apply { gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        bar.addView(heading)
        bar.addView(ui.iconButton("more", "Tùy chọn bài nghe") { showOptions(bar.getChildAt(2)) })
        root.addView(bar)
        message = ui.text("", 12f, color = ui.muted).apply { setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(8)); visibility = View.GONE }
        root.addView(message)
        scroll = ScrollView(requireContext()).apply { isFillViewport = false }
        body = ui.column().apply { setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(16)) }
        scroll.addView(body)
        refresh = SwipeRefreshLayout(requireContext()).apply {
            tag = "dictation-catalog-refresh"
            setColorSchemeColors(ui.blue)
            setOnChildScrollUpCallback { _, _ -> scroll.canScrollVertically(-1) }
            setOnRefreshListener {
                model.refresh()
                isRefreshing = model.state.value.loading
            }
            addView(scroll)
        }
        root.addView(refresh, LinearLayout.LayoutParams(-1, 0, 1f))
        actions = ui.column().apply { setPadding(ui.dp(20), ui.dp(10), ui.dp(20), ui.dp(12)); setBackgroundColor(Color.WHITE) }
        root.addView(actions)
        rootView = root
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            insets
        }
        return root
    }
    override fun onViewCreated(view: View, state: Bundle?) {
        audio = DictationAudio(requireContext(), viewLifecycleOwner.lifecycleScope, model.owner,
            { label ->
                playbackLabel?.text = label
                play?.icon = ui.icon(if (label.startsWith("Đang phát")) "pause" else "play")
                play?.contentDescription = if (label.startsWith("Đang phát")) "Dừng audio" else "Phát audio"
            }, { text -> model.message(text) }).also { it.setSpeed(speed) }
        viewLifecycleOwner.lifecycleScope.launch { viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            model.state.collect { value -> render(value) }
        } }
    }
    override fun onStart() {
        super.onStart(); dialog?.window?.let {
            WindowCompat.setDecorFitsSystemWindows(it, false)
            it.statusBarColor = Color.TRANSPARENT; it.navigationBarColor = Color.TRANSPARENT
            WindowInsetsControllerCompat(it, requireView()).apply { isAppearanceLightStatusBars = true; isAppearanceLightNavigationBars = true }
            it.setLayout(-1, -1); it.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        dialog?.setOnKeyListener { _, code, event -> if (code == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) { back(); true } else false }
        androidx.core.content.ContextCompat.registerReceiver(requireContext(), noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
    }
    override fun onStop() { model.flush(); audio?.stop(); runCatching { requireContext().unregisterReceiver(noisy) }; super.onStop() }
    override fun onResume() {
        super.onResume()
        if (model.state.value.active == null) model.refresh()
    }
    override fun onDestroyView() { audio?.stop(); audio = null; play = null; playbackLabel = null; checkButton = null; edit = null; rootView = null; lastKey = ""; super.onDestroyView() }
    override fun onSaveInstanceState(outState: Bundle) { outState.putString("level", level); outState.putBoolean("history", history); outState.putFloat("speed", speed); super.onSaveInstanceState(outState) }
    private fun back() {
        if (model.state.value.active != null) { hideKeyboard(); audio?.stop(); model.catalog() } else dismiss()
    }
    private fun hideKeyboard() { (context?.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(edit?.windowToken, 0) }
    private fun showOptions(anchor: View) {
        val current = model.state.value.active
        val lesson = model.state.value.lessons.firstOrNull { it.id == current?.state?.lessonId }
        PopupMenu(requireContext(), anchor).apply {
            if (lesson != null) {
                menu.add(0, 1, 0, if (downloadBusy) "Đang tải audio…" else "Tải audio để nghe offline").isEnabled = !downloadBusy
                menu.add(0, 2, 1, "Bắt đầu lượt mới")
                menu.add(0, 3, 2, "Về danh sách bài học")
            } else menu.add(0, 4, 0, "Tải lại bài và tiến độ").isEnabled = !model.state.value.loading
            menu.add(0, 5, 3, "Đóng")
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    1 -> lesson?.let { downloadLesson(it) }
                    2 -> lesson?.let { hideKeyboard(); model.open(it, false) }
                    3 -> back()
                    4 -> model.refresh()
                    5 -> dismiss()
                }; true
            }; show()
        }
    }
    private fun downloadLesson(lesson: DictationLesson) {
        if (downloadBusy) return
        downloadBusy = true; model.message("Đang tải audio cả bài…")
        viewLifecycleOwner.lifecycleScope.launch {
            try { lesson.sentences.indices.forEach { DictationStore.audio(model.owner, lesson.id, it) }; model.message("Đã tải audio. Bài này có thể nghe khi không có mạng.") }
            catch (error: Exception) { if (error is kotlinx.coroutines.CancellationException) throw error; model.message("Chưa tải đủ audio. Kiểm tra mạng và thử lại.") }
            finally { downloadBusy = false }
        }
    }
    private fun render(value: DictationUi) {
        message.text = value.message; message.visibility = if (value.message.isBlank()) View.GONE else View.VISIBLE
        val active = value.active
        refresh.isEnabled = active == null
        refresh.isRefreshing = active == null && value.loading
        val key = if (active == null) "catalog:$level:$history:${value.attempts.hashCode()}:${value.lessons.hashCode()}"
            else "${active.id}:${active.state.index}:${active.state.checked}:${active.state.assisted}:${value.summary}:${value.feedbackVersion}:${value.revealed}"
        if (key == lastKey) return
        val newSentence = "${active?.id}:${active?.state?.index}"
        if (newSentence != sentenceKey) { shownHint = 0; sentenceKey = newSentence }
        lastKey = key
        audio?.stop(); play = null; playbackLabel = null; checkButton = null; edit = null; feedbackView = null; body.removeAllViews(); actions.removeAllViews(); actions.visibility = View.GONE
        heading.text = if (active == null) "Nghe chép chính tả" else if (value.summary) "Kết quả luyện nghe" else "Luyện nghe"
        if (active == null) catalog(value) else {
            val lesson = value.lessons.firstOrNull { it.id == active.state.lessonId }
            if (lesson == null) { body.addView(ui.text("Chưa tải được nội dung bài. Quay lại và thử tải lại.")); return }
            if (value.summary) summary(lesson, active) else exercise(lesson, active)
        }
        scroll.post { scroll.scrollTo(0, 0) }
    }
    private fun catalog(value: DictationUi) {
        val tabs = ui.row()
        tabs.background = ui.background("#EAF0FA", 14, "#EAF0FA"); tabs.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4))
        tabs.addView(ui.smallButton("Bài học") { history = false; lastKey = ""; render(model.state.value) }.apply {
            backgroundTintList = android.content.res.ColorStateList.valueOf(if (!history) Color.WHITE else Color.TRANSPARENT)
            setTextColor(if (!history) ui.blue else ui.muted); textSize = 13f
        })
        tabs.addView(ui.smallButton("Đã luyện") { history = true; lastKey = ""; render(model.state.value) }.apply {
            backgroundTintList = android.content.res.ColorStateList.valueOf(if (history) Color.WHITE else Color.TRANSPARENT)
            setTextColor(if (history) ui.blue else ui.muted); textSize = 13f
        }); body.addView(tabs); ui.space(body, 20)
        if (history) {
            if (value.attempts.isEmpty()) ui.card(body).addView(ui.text("Bài nghe đầu tiên đang chờ bạn. Hãy chọn một bài ở mục Bài học.", color = ui.muted))
            for (attempt in value.attempts) {
                val lesson = value.lessons.firstOrNull { it.id == attempt.state.lessonId } ?: continue
                val card = ui.card(body)
                card.addView(ui.text(lesson.title, 16f, true)); card.addView(ui.text("${SimpleDateFormat("dd/MM · HH:mm", Locale.getDefault()).format(Date(attempt.updatedAt))} · ${if (attempt.completed) "Đã hoàn thành" else "Đang học"}", 11f, color = ui.muted))
                ui.space(card, 7)
                card.addView(ui.text("Lần đầu: ${DictationGrader.accuracy(lesson, attempt.state, true)}% · Hiện tại: ${DictationGrader.accuracy(lesson, attempt.state, false)}%", 12f, color = ui.blue))
                card.addView(ui.text(if (attempt.conflict) "Có thay đổi trên thiết bị khác" else if (attempt.pending) "Đã lưu trên máy · Chờ đồng bộ" else "Đã lưu lên tài khoản", 10f, color = ui.muted))
                ui.space(card); card.addView(ui.button(if (attempt.completed) "Xem kết quả" else "Học tiếp") { model.resume(attempt) })
            }
        } else {
            val levels = ui.row()
            listOf("ALL" to "Tất cả", "EASY" to "Dễ", "MEDIUM" to "Vừa", "HARD" to "Khó").forEach { (key, label) -> levels.addView(ui.smallButton(label) { level = key; lastKey = ""; render(model.state.value) }.apply {
                backgroundTintList = android.content.res.ColorStateList.valueOf(if (level == key) ui.blue else Color.WHITE)
                setTextColor(if (level == key) Color.WHITE else ui.muted); minHeight = ui.dp(40)
                layoutParams.height = ui.dp(40)
            }) }
            body.addView(levels); ui.space(body, 18)
            value.lessons.filter { !it.archived && (level == "ALL" || it.level == level) }.forEach { lesson ->
                val card = ui.card(body, padding = 16).apply { tag = "lesson:${lesson.id}" }
                val row = ui.row()
                val color = if (lesson.level == "EASY") Color.rgb(9, 137, 126) else ui.blue
                row.addView(ImageView(requireContext()).apply { setImageDrawable(ui.icon("headphones")); imageTintList = android.content.res.ColorStateList.valueOf(color)
                    background = ui.background(if (lesson.level == "EASY") "#EAF8F4" else "#EDF3FF", 14, "#FFFFFF")
                    setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12))
                }, LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)).apply { marginEnd = ui.dp(13) })
                val info = ui.column()
                info.addView(ui.text(lesson.title, 16f, true)); ui.space(info, 3)
                info.addView(ui.text("${lesson.topic} · ${lesson.sentences.size} câu", 11f, color = ui.muted))
                row.addView(info, LinearLayout.LayoutParams(0, -2, 1f)); card.addView(row); ui.space(card, 12)
                val attempt = value.attempts.firstOrNull { it.state.lessonId == lesson.id && !it.completed }
                val bottom = ui.row()
                bottom.addView(ui.badge(levelLabel(lesson.level), color, if (lesson.level == "EASY") "#EAF8F4" else "#EDF3FF"))
                bottom.addView(View(requireContext()), LinearLayout.LayoutParams(0, 1, 1f))
                bottom.addView(ui.link(if (attempt == null) "Bắt đầu nghe →" else "Tiếp tục câu ${attempt.state.index + 1} →") { model.open(lesson) })
                card.addView(bottom)
            }
            if (value.loading && value.lessons.isEmpty()) body.addView(ui.text("Đang tải bài nghe…", color = ui.muted))
        }
        ui.space(body)
        if (value.attempts.any { it.conflict }) body.addView(ui.button("Dùng tiến độ trên tài khoản") {
            AlertDialog.Builder(requireContext()).setTitle("Dùng bản trên tài khoản?").setMessage("Chỉ các lượt đang xung đột sẽ thay bằng bản trên tài khoản. Bạn có thể bắt đầu lượt mới nếu muốn giữ một lần luyện riêng.")
                .setNegativeButton("Để sau", null).setPositiveButton("Tải bản tài khoản") { _, _ -> model.refresh(true) }.show()
        })
    }
    private fun exercise(lesson: DictationLesson, attempt: DictationAttempt) {
        val state = attempt.state
        val index = state.index
        val sentence = lesson.sentences[index]
        val checked = state.checked[index]
        val meta = ui.row()
        meta.addView(ui.badge(levelLabel(lesson.level), Color.rgb(9, 137, 126), "#EAF8F4"))
        meta.addView(ui.text(lesson.topic, 12f, color = ui.muted).apply {
            setPadding(ui.dp(10), 0, 0, 0); layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        meta.addView(ui.text("CÂU ${index + 1} / ${lesson.sentences.size}", 11f, true, ui.blue).apply { layoutParams = LinearLayout.LayoutParams(-2, -2) })
        body.addView(meta); ui.space(body, 12)
        body.addView(ui.text(lesson.title, 25f, true)); ui.space(body, 16)
        val progress = ui.row()
        lesson.sentences.indices.forEach { number ->
            progress.addView(View(requireContext()).apply {
                background = ui.background(if (state.checked[number] || number == index) "#2C61EF" else "#E1E8F4", 3, "#F6F8FD")
                contentDescription = "Câu ${number + 1}: ${if (state.checked[number]) "đã kiểm tra" else if (number == index) "đang luyện" else "chưa luyện"}"
            }, LinearLayout.LayoutParams(0, ui.dp(5), 1f).apply { if (number < lesson.sentences.lastIndex) marginEnd = ui.dp(6) })
        }
        body.addView(progress); ui.space(body, 24)

        val audioCard = ui.card(body, padding = 16)
        val controls = ui.row()
        play = ui.iconButton("play", "Phát audio", true) { audio?.toggle(lesson.id, index) }.apply {
            cornerRadius = ui.dp(28); iconSize = ui.dp(24)
            layoutParams = LinearLayout.LayoutParams(ui.dp(56), ui.dp(56)).apply { marginEnd = ui.dp(18) }
        }
        controls.addView(play)
        controls.addView(ui.waveform(), LinearLayout.LayoutParams(0, ui.dp(32), 1f))
        val speedButton = ui.link(speedLabel()) {}.apply {
            textSize = 13f; minWidth = 0; gravity = Gravity.CENTER; includeFontPadding = false
            setPadding(ui.dp(8), 0, ui.dp(8), 0)
            icon = ui.icon("down"); iconSize = ui.dp(14); iconPadding = ui.dp(3)
            iconGravity = MaterialButton.ICON_GRAVITY_TEXT_END
            backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#EDF3FF"))
            layoutParams = LinearLayout.LayoutParams(ui.dp(72), ui.dp(44)).apply { marginStart = ui.dp(12) }
            contentDescription = "Tốc độ phát"
        }
        val speedChoices = ui.row().apply {
            visibility = View.GONE
            background = ui.background("#F0F4FC", 12, "#F0F4FC")
            setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4))
        }
        fun paintSpeeds() {
            listOf(.5f, .75f, 1f).forEachIndexed { i, value ->
                (speedChoices.getChildAt(i) as MaterialButton).apply {
                    isSelected = speed == value
                    backgroundTintList = android.content.res.ColorStateList.valueOf(if (isSelected) ui.blue else Color.TRANSPARENT)
                    setTextColor(if (isSelected) Color.WHITE else ui.muted)
                    contentDescription = "Tốc độ ${value}×${if (isSelected) ", đang chọn" else ""}"
                }
            }
        }
        listOf(.5f, .75f, 1f).forEach { value ->
            speedChoices.addView(ui.smallButton("${value}×") {
                speed = value; audio?.setSpeed(value); speedButton.text = speedLabel()
                paintSpeeds(); speedChoices.visibility = View.GONE
                speedButton.isActivated = false
            })
        }
        paintSpeeds()
        speedButton.setOnClickListener {
            speedChoices.visibility = if (speedChoices.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            speedButton.isActivated = speedChoices.visibility == View.VISIBLE
        }
        controls.addView(speedButton); audioCard.addView(controls); ui.space(audioCard, 10)
        playbackLabel = ui.text("Nghe câu này", 11f, color = ui.muted).apply {
            gravity = Gravity.CENTER; setOnClickListener { audio?.toggle(lesson.id, index) }
        }
        audioCard.addView(playbackLabel); ui.space(audioCard, 6); audioCard.addView(speedChoices); ui.space(body, 8)

        val answerCard = ui.card(body, padding = 18)
        val answerHeader = ui.row()
        answerHeader.addView(ui.text("Bản chép của bạn", 13f, true).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        if (checked) answerHeader.addView(ui.badge("Đã kiểm tra"))
        answerCard.addView(answerHeader); ui.space(answerCard, 10)
        edit = EditText(requireContext()).apply {
            setText(state.answers[index]); hint = "Nhập câu bạn nghe được…"; textSize = 18f
            setTextColor(ui.ink); setHintTextColor(Color.parseColor("#9AA8BC")); setBackgroundColor(Color.TRANSPARENT)
            setPadding(0, ui.dp(8), 0, ui.dp(8)); setLineSpacing(ui.dp(4).toFloat(), 1f)
            minLines = if (checked) 1 else 4; maxLines = 7; gravity = Gravity.TOP
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            filters = arrayOf(InputFilter.LengthFilter(1000)); isEnabled = !checked
            contentDescription = "Đáp án nghe chép chính tả"
            doAfterTextChanged {
                if (!checked) { feedbackView?.visibility = View.GONE; model.edit(it.toString()); checkButton?.isEnabled = DictationGrader.words(it.toString()).isNotEmpty() }
            }
        }
        answerCard.addView(edit, LinearLayout.LayoutParams(-1, -2))
        if (!checked) {
            val helpers = ui.row()
            helpers.addView(ui.link("Gợi ý") {
                shownHint = minOf(shownHint + 1, DictationGrader.words(sentence.text).size)
                model.hint(); lastKey = ""; render(model.state.value)
            }.apply { icon = ui.icon("hint"); iconSize = ui.dp(17); iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START; iconPadding = ui.dp(5); setPadding(0, 0, ui.dp(12), 0) })
            helpers.addView(View(requireContext()), LinearLayout.LayoutParams(0, 1, 1f))
            helpers.addView(ui.link("Xem đáp án") {
                showRevealConfirmation()
            }.apply { setTextColor(ui.muted); setPadding(ui.dp(12), 0, 0, 0) })
            answerCard.addView(helpers)
            if (shownHint > 0) {
                ui.space(answerCard, 5)
                answerCard.addView(ui.text("${DictationGrader.words(sentence.text).take(shownHint).joinToString(" ")} …", 14f, color = ui.blue))
            }
        }
        val feedback = model.state.value.feedback?.takeIf { model.state.value.feedbackAnswer == state.answers[index] }
        if (checked || feedback != null) {
            hideKeyboard()
            val result = feedback ?: DictationGrader.grade(sentence.text, state.answers[index])
            val correct = result.accuracy == 100
            val panel = ui.card(body, if (correct) "#ECF9F4" else "#FFFFFF", 16)
            feedbackView = panel
            panel.addView(ui.text(if (correct) "Chính xác! 100%" else "${result.correct}/${result.expectedCount} từ đúng", 16f, true,
                if (correct) Color.rgb(8, 133, 110) else ui.ink))
            ui.space(panel, 10)
            if (!correct) {
                val words = ChipGroup(requireContext()).apply { isSingleLine = false; chipSpacingHorizontal = ui.dp(6); chipSpacingVertical = ui.dp(5) }
                DictationFeedback.words(result).forEach { word ->
                    words.addView(Chip(requireContext()).apply {
                        text = if (word.kind == "EXTRA") SpannableString(word.label).apply { setSpan(StrikethroughSpan(), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) } else word.label
                        textSize = 15f; isClickable = false; isCheckable = false
                        setEnsureMinTouchTargetSize(false); chipMinHeight = ui.dp(34).toFloat(); chipStrokeWidth = 0f
                        chipBackgroundColor = android.content.res.ColorStateList.valueOf(Color.parseColor(when (word.kind) { "CORRECT" -> "#E7F7F0"; "MISSING" -> "#EDF2FA"; else -> "#FFF0EC" }))
                        setTextColor(Color.parseColor(when (word.kind) { "CORRECT" -> "#168369"; "MISSING" -> "#8190A8"; else -> "#BF5845" }))
                        contentDescription = when (word.kind) { "CORRECT" -> "${word.label}: đúng"; "MISSING" -> "Thiếu một từ"; "EXTRA" -> "${word.label}: từ thừa"; else -> "${word.label}: chưa đúng" }
                    })
                }
                panel.addView(words); ui.space(panel, 10)
                panel.addView(ui.text("Xanh: đúng · Đỏ: cần sửa · ____: thiếu từ", 11f, color = ui.muted))
            } else {
                panel.addView(ui.text(sentence.translation, 13f, color = ui.muted))
                if (model.state.value.revealed) {
                    ui.space(panel, 8); panel.addView(ui.text("Câu đúng", 11f, true, ui.muted))
                    panel.addView(ui.text(sentence.text, 16f))
                }
            }
        }
        actions.visibility = View.VISIBLE
        if (checked) {
            actions.addView(ui.button("Làm lại câu này") { shownHint = 0; model.retrySentence() })
            ui.space(actions, 8)
        }
        val navigation = ui.row()
        navigation.addView(ui.iconButton("back", "Câu trước") { model.move(index - 1) }.apply {
            isEnabled = index > 0; alpha = if (isEnabled) 1f else .3f
            backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#F0F4FA"))
            layoutParams = LinearLayout.LayoutParams(ui.dp(48), ui.dp(52)).apply { marginEnd = ui.dp(12) }
        })
        checkButton = ui.button(if (!checked) "Kiểm tra" else if (index == lesson.sentences.lastIndex || state.checked.all { it }) "Xem tổng kết" else "Câu tiếp theo", true) {
            hideKeyboard()
            if (!checked) model.check() else if (index == lesson.sentences.lastIndex || state.checked.all { it }) model.summary() else model.move(index + 1)
        }.apply {
            icon = ui.icon(if (checked) "arrow" else "check"); iconSize = ui.dp(20); iconPadding = ui.dp(8)
            iconGravity = if (checked) MaterialButton.ICON_GRAVITY_TEXT_END else MaterialButton.ICON_GRAVITY_TEXT_START
            textSize = 16f; gravity = Gravity.CENTER
            insetTop = 0; insetBottom = 0
            isEnabled = checked || DictationGrader.words(state.answers[index]).isNotEmpty()
            layoutParams = LinearLayout.LayoutParams(0, ui.dp(52), 1f)
        }
        navigation.addView(checkButton); actions.addView(navigation)
    }
    private fun showRevealConfirmation() {
        val confirmation = Dialog(requireContext())
        val panel = ui.column().apply {
            setPadding(ui.dp(24), ui.dp(24), ui.dp(24), ui.dp(20))
            background = ui.background("#FFFFFF", 24)
        }
        panel.addView(ImageView(requireContext()).apply {
            setImageDrawable(ui.icon("headphones")); setColorFilter(ui.blue)
            background = ui.background("#EDF3FF", 16, "#EDF3FF")
            setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12))
            layoutParams = LinearLayout.LayoutParams(ui.dp(52), ui.dp(52))
        })
        ui.space(panel, 20)
        panel.addView(ui.text("Mở đáp án câu này?", 22f, true))
        ui.space(panel, 10)
        panel.addView(ui.text("Bạn vẫn có thể làm lại. Lần này sẽ được ghi nhận là có trợ giúp.", 15f, color = ui.muted))
        ui.space(panel, 24)
        val buttons = ui.row()
        buttons.addView(ui.button("Nghe tiếp") { confirmation.dismiss() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ui.dp(50), 1f).apply { marginEnd = ui.dp(10) }
            insetTop = 0; insetBottom = 0
        })
        buttons.addView(ui.button("Xem đáp án", true) { confirmation.dismiss(); hideKeyboard(); model.reveal() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ui.dp(50), 1f); insetTop = 0; insetBottom = 0
        })
        panel.addView(buttons); confirmation.setContentView(panel)
        confirmation.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        confirmation.show()
        val width = (resources.displayMetrics.widthPixels - ui.dp(40)).coerceAtMost(ui.dp(420))
        confirmation.window?.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
    }
    private fun speedLabel() = "${if (speed == 1f) "1" else speed.toString()}×"
    private fun summary(lesson: DictationLesson, attempt: DictationAttempt) {
        val card = ui.card(body, "#EDF3FF", 24)
        card.addView(ui.text(if (attempt.completed) "Hoàn thành bài nghe!" else "Tiến độ bài nghe", 24f, true))
        ui.space(card, 16)
        card.addView(ui.text("${DictationGrader.accuracy(lesson, attempt.state, true)}%", 44f, true, ui.blue))
        card.addView(ui.text("Độ chính xác lần đầu · ${attempt.state.checked.count { it }}/${lesson.sentences.size} câu đã kiểm tra", 12f, color = ui.muted))
        ui.space(card)
        card.addView(ui.text("Hiện tại: ${DictationGrader.accuracy(lesson, attempt.state, false)}% · ${attempt.state.assisted.count { it }} câu có trợ giúp", 13f, color = ui.muted))
        body.addView(ui.text("Xem lại từng câu", 17f, true)); ui.space(body)
        lesson.sentences.forEachIndexed { index, sentence ->
            val row = ui.card(body)
            row.addView(ui.text("Câu ${index + 1} · ${if (attempt.state.checked[index]) "${DictationGrader.grade(sentence.text, attempt.state.answers[index]).accuracy}%" else "Chưa kiểm tra"}", 13f, true))
            row.addView(ui.text(sentence.text, 14f)); row.addView(ui.text(sentence.translation, 12f, color = ui.muted)); ui.space(row, 6)
            row.addView(ui.button("Làm lại câu ${index + 1}") { shownHint = 0; model.move(index); model.retrySentence(); model.leaveSummary() })
        }
        body.addView(ui.button("Bắt đầu lượt mới", true) { model.open(lesson, false) }); ui.space(body)
        body.addView(ui.button("Về danh sách bài học") { model.catalog() })
    }
    private fun levelLabel(key: String) = when (key) { "EASY" -> "Dễ"; "MEDIUM" -> "Vừa"; else -> "Khó" }
}
