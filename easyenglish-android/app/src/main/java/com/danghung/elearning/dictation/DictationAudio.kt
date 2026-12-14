package com.danghung.elearning.dictation

import android.content.Context
import android.media.*
import kotlinx.coroutines.*

internal class DictationAudio(private val context: Context, private val scope: CoroutineScope, private val owner: String,
    private val status: (String) -> Unit, private val failure: (String) -> Unit) {
    private var player: MediaPlayer? = null
    private var request: Job? = null
    private var generation = 0
    private var speed = 1f
    private val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setOnAudioFocusChangeListener { change -> if (change < 0) stop() }.build()
    fun play(lessonId: String, index: Int) {
        stop(); val revision = generation
        status("Đang tải câu nghe…")
        request = scope.launch {
            try {
                val file = DictationStore.audio(owner, lessonId, index)
                if (revision != generation) return@launch
                if (manager.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { status("Phát audio"); failure("Âm thanh đang được ứng dụng khác sử dụng. Thử lại nhé."); return@launch }
                val next = MediaPlayer(); player = next
                next.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                next.setDataSource(file.absolutePath)
                next.setOnPreparedListener { if (generation == revision) { next.start(); setSpeed(speed); status("Đang phát · Chạm để dừng") } }
                next.setOnCompletionListener { if (generation == revision) stop() }
                next.setOnErrorListener { _, _, _ -> stop(); failure("Không phát được audio. Hãy thử lại."); true }
                next.prepareAsync()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                if (revision == generation) { stop(); failure("Chưa tải được audio. Câu đã nghe vẫn dùng được khi mất mạng.") }
            }
        }
    }
    fun toggle(lessonId: String, index: Int) { if (player != null || request?.isActive == true) stop() else play(lessonId, index) }
    fun setSpeed(value: Float) { speed = value; player?.let { runCatching { if (it.isPlaying) it.playbackParams = PlaybackParams().setSpeed(speed).setPitch(1f) } } }
    fun stop() {
        generation++; request?.cancel(); request = null
        player?.release(); player = null; manager.abandonAudioFocusRequest(focus); status("Nghe câu này")
    }
}
