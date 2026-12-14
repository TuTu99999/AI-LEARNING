package com.danghung.elearning.conversation

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.danghung.elearning.CommonUtils
import com.danghung.elearning.api.ApiClient
import com.danghung.elearning.api.AuthApi
import com.danghung.elearning.api.req.AuthReq
import com.danghung.elearning.api.req.LogoutReq
import com.danghung.elearning.viewmodel.LoginVM
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class ConversationVoiceDeviceTest {
    @Test fun realVoicePlaysCancelsFallsBackAndCleansTemporaryFiles() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val username = InstrumentationRegistry.getArguments().getString("qaUsername") ?: error("Missing QA account")
        require(username.startsWith("learning-eval-voice-"))
        val prefs = CommonUtils.getInstance()
        val before = prefs.getPref(LoginVM.KEY_TOKEN)
        val authApi = ApiClient.retrofit.create(AuthApi::class.java)
        val auth = authApi.login(AuthReq(username, "LearningTest@123")).execute().body()!!.result!!
        val api = ApiClient.retrofit.create(ConversationApi::class.java)
        val bearer = "Bearer ${auth.accessToken}"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        var player: ConversationAudioPlayer? = null
        try {
            prefs.savePref(LoginVM.KEY_TOKEN, auth.accessToken!!)
            val session = api.start(bearer, StartConversation("cafe", "EASY", UUID.randomUUID().toString())).result!!
            // Warm the server cache, retain an exact copy of the audio used by this test.
            val bytes = api.voice(bearer, session.id, "opening").use { it.bytes() }
            assertTrue(bytes.copyOfRange(0,4).contentEquals("RIFF".toByteArray()))
            val folder = File(context.filesDir, "test-artifacts").apply { mkdirs() }
            File(folder, "bot-natural-voice.wav").writeBytes(bytes)
            val played = CountDownLatch(1)
            val finished = CountDownLatch(1)
            val fallback = CountDownLatch(1)
            instrumentation.runOnMainSync {
                player = ConversationAudioPlayer(scope, context.cacheDir, {}, { played.countDown() }, { finished.countDown() })
                player!!.speak(session.id, "opening", false) { fallback.countDown() }
            }
            assertTrue("Cloud audio did not start", played.await(20, TimeUnit.SECONDS))
            assertEquals("Unexpected fallback", 1L, fallback.count)
            instrumentation.runOnMainSync { player!!.setSlow(true) }
            assertTrue("Cloud audio did not finish", finished.await(25, TimeUnit.SECONDS))
            val missing = CountDownLatch(1)
            instrumentation.runOnMainSync { player!!.speak(session.id, "missing", false) { missing.countDown() } }
            assertTrue("Missing audio must use device fallback", missing.await(10, TimeUnit.SECONDS))
            var cancelledFallback = false
            instrumentation.runOnMainSync {
                player!!.speak(session.id, "opening", false) { cancelledFallback = true }
                player!!.stop()
            }
            delay(500)
            assertFalse(cancelledFallback)
            assertTrue("Playback left a temporary audio file", context.cacheDir.listFiles().orEmpty().none { it.name.startsWith("conversation-voice-") })
        } finally {
            instrumentation.runOnMainSync { player?.stop() }
            scope.cancel()
            if (before == null) prefs.clearPref(LoginVM.KEY_TOKEN) else prefs.savePref(LoginVM.KEY_TOKEN, before)
            authApi.logout(LogoutReq(auth.accessToken!!,auth.refreshToken!!)).execute()
        }
    }
}
