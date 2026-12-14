package com.danghung.elearning.learning

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.danghung.elearning.CommonUtils
import com.danghung.elearning.api.ApiClient
import com.danghung.elearning.api.AuthApi
import com.danghung.elearning.api.req.AuthReq
import com.danghung.elearning.api.req.LogoutReq
import com.danghung.elearning.databinding.FragmentLearnBinding
import com.danghung.elearning.view.activity.HomeActivity
import com.danghung.elearning.view.fragment.*
import com.danghung.elearning.viewmodel.LoginVM
import com.google.android.material.chip.Chip
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class LearnDashboardDeviceTest {
    @Test fun realLearnLoadsFiltersAndOpensReviewWithoutLosingNavigation() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val username = InstrumentationRegistry.getArguments().getString("qaUsername") ?: error("Missing QA account")
        require(username.startsWith("learning-eval-learn-"))
        val prefs = CommonUtils.getInstance()
        val keys = listOf(LoginVM.KEY_TOKEN, LoginVM.KEY_REFRESH_TOKEN, "KEY_ONBOARDING_COMPLETED", SecurityFragment.KEY_LOGIN_FINGER)
        val before = keys.associateWith { prefs.getPref(it) }
        val api = ApiClient.retrofit.create(AuthApi::class.java)
        val auth = api.login(AuthReq(username, "LearningTest@123")).execute().body()!!.result!!
        fun await(message: String, predicate: () -> Boolean) {
            val deadline = SystemClock.elapsedRealtime() + 30000
            while (SystemClock.elapsedRealtime() < deadline) { if (predicate()) return; SystemClock.sleep(150) }
            fail(message)
        }
        try {
            prefs.clearPref(SecurityFragment.KEY_LOGIN_FINGER)
            prefs.savePref("KEY_ONBOARDING_COMPLETED", "true")
            ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
                await("Login not ready") {
                    var ready = false
                    scenario.onActivity { ready = it.supportFragmentManager.findFragmentByTag(LoginFragment.TAG)?.isResumed == true }
                    ready
                }
                scenario.onActivity {
                    prefs.savePref(LoginVM.KEY_TOKEN, auth.accessToken!!)
                    prefs.savePref(LoginVM.KEY_REFRESH_TOKEN, auth.refreshToken!!)
                    it.showFragment(MenuFragment.TAG, MenuFragment.TYPE_LEARN, false)
                }
                var ui: FragmentLearnBinding? = null
                await("Learn did not load") {
                    var ready = false
                    scenario.onActivity {
                        val menu = it.supportFragmentManager.findFragmentByTag(MenuFragment.TAG)
                        val view = menu?.childFragmentManager?.findFragmentByTag(LearnFragment.TAG)?.view
                        if (view != null) {
                            ui = FragmentLearnBinding.bind(view)
                            ready = ui!!.historyFilters.childCount == 5 && ui!!.tvReviewDue.text.toString().contains("từ đến hạn")
                        }
                    }
                    ready
                }
                scenario.onActivity { activity ->
                    val b = ui!!
                    val speaking = (0 until b.historyFilters.childCount).map { b.historyFilters.getChildAt(it) }.filterIsInstance<Chip>().first { it.text.toString() == "Speaking" }
                    speaking.performClick()
                    assertTrue(speaking.isChecked)
                    val all = b.historyFilters.getChildAt(0) as Chip
                    all.performClick()
                    assertTrue(all.isChecked)
                    val image = Bitmap.createBitmap(b.root.width, b.root.height, Bitmap.Config.ARGB_8888)
                    b.root.draw(Canvas(image))
                    val directory = File(activity.filesDir, "test-artifacts").apply { mkdirs() }
                    File(directory, "learn-redesign-actual.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
                    image.recycle()
                    b.btnSpacedReview.performClick()
                }
                await("Review navigation failed") {
                    var ready = false
                    scenario.onActivity { ready = it.supportFragmentManager.findFragmentByTag(SpacedReviewFragment.TAG)?.view != null }
                    ready
                }
            }
        } finally {
            for ((key,value) in before) if (value == null) prefs.clearPref(key) else prefs.savePref(key,value)
            api.logout(LogoutReq(auth.accessToken!!,auth.refreshToken!!)).execute()
        }
    }
}
