package com.danghung.elearning.notebook

import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.danghung.elearning.CommonUtils
import com.danghung.elearning.R
import com.danghung.elearning.view.activity.HomeActivity
import com.danghung.elearning.view.fragment.LoginFragment
import com.danghung.elearning.view.fragment.SecurityFragment
import com.danghung.elearning.view.fragment.SplashFragment
import com.danghung.elearning.viewmodel.LoginVM
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StartupRestorationTest {
    @Test fun restoredSplashBindsHostCallbackAndCancelsOldNavigation() {
        val prefs = CommonUtils.getInstance()
        val keys = listOf(LoginVM.KEY_TOKEN, LoginVM.KEY_REFRESH_TOKEN, "KEY_ONBOARDING_COMPLETED", SecurityFragment.KEY_LOGIN_FINGER)
        val original = keys.associateWith { prefs.getPref(it) }
        try {
            prefs.savePref("KEY_ONBOARDING_COMPLETED", "true")
            prefs.clearPref(SecurityFragment.KEY_LOGIN_FINGER)
            ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
                scenario.onActivity { host ->
                    // Match the framework's restored-fragment path: no manual callback setter.
                    host.supportFragmentManager.beginTransaction()
                        .replace(R.id.ln_main, SplashFragment(), SplashFragment.TAG).commitNow()
                }
                fun awaitLogin() {
                    val deadline = SystemClock.elapsedRealtime() + 25000
                    while (SystemClock.elapsedRealtime() < deadline) {
                        var ready = false
                        scenario.onActivity { ready = it.supportFragmentManager.findFragmentByTag(LoginFragment.TAG)?.isResumed == true }
                        if (ready) return
                        SystemClock.sleep(100)
                    }
                    fail("Startup did not reach Login after restoring Splash")
                }
                awaitLogin()
                scenario.recreate()
                awaitLogin()
            }
        } finally {
            for ((key, value) in original) if (value == null) prefs.clearPref(key) else prefs.savePref(key, value)
        }
    }
}
