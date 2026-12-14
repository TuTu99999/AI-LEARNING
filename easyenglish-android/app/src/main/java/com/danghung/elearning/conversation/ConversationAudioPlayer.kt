package com.danghung.elearning.conversation

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import com.danghung.elearning.CommonUtils
import com.danghung.elearning.api.ApiClient
import com.danghung.elearning.viewmodel.LoginVM
import kotlinx.coroutines.*
import java.io.File

/** Cloud audio belongs to one utterance. A new turn cancels loading and releases playback. */
internal class ConversationAudioPlayer(
    private val scope: CoroutineScope,
    private val cacheDir: File,
    private val onLoading: () -> Unit,
    private val onPlaying: () -> Unit,
    private val onDone: () -> Unit
) {
    private val api = ApiClient.retrofit.create(ConversationApi::class.java)
    private var job: Job? = null
    private var player: MediaPlayer? = null
    private var file: File? = null
    private var generation = 0
    private var slow = false

    fun speak(sessionId: String, eventId: String, slower: Boolean, fallback: () -> Unit) {
        stop()
        slow = slower
        val revision = generation
        onLoading()
        job = scope.launch {
            var temp: File? = null
            try {
                val auth = "Bearer ${CommonUtils.getInstance().getPref(LoginVM.KEY_TOKEN).orEmpty()}"
                val audio = withTimeout(15000) { api.voice(auth, sessionId, eventId) }
                temp = withContext(Dispatchers.IO) {
                    audio.use { response ->
                        val bytes = response.bytes()
                        check(bytes.size in 44..(2 * 1024 * 1024))
                        check(bytes.copyOfRange(0, 4).contentEquals("RIFF".toByteArray()))
                        File.createTempFile("conversation-voice-", ".wav", cacheDir).also { it.writeBytes(bytes) }
                    }
                }
                if (generation != revision) return@launch
                file = temp
                val next = MediaPlayer()
                player = next
                next.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                next.setDataSource(temp!!.absolutePath)
                next.setOnPreparedListener {
                    if (revision == generation) {
                        next.start()
                        setSlow(slow)
                        onPlaying()
                    }
                }
                next.setOnCompletionListener { if (revision == generation) { stop(); onDone() } }
                next.setOnErrorListener { _, _, _ ->
                    if (revision == generation) { stop(); onDone(); fallback() }
                    true
                }
                next.prepareAsync()
            } catch (error: Exception) {
                if (error is CancellationException && error !is TimeoutCancellationException) throw error
                if (generation == revision) { stop(); onDone(); fallback() }
            } finally {
                if (temp != file) temp?.delete()
            }
        }
    }

    fun setSlow(value: Boolean) {
        slow = value
        player?.let { runCatching { if (it.isPlaying) it.playbackParams = PlaybackParams().setSpeed(if (slow) .8f else 1f).setPitch(1f) } }
    }

    fun stop() {
        generation++
        job?.cancel()
        job = null
        player?.release()
        player = null
        file?.delete()
        file = null
    }
}
