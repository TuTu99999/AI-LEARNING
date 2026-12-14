package com.danghung.elearning.notebook

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import com.danghung.elearning.R
import com.danghung.elearning.learning.ReviewReminder
import com.google.android.material.floatingactionbutton.FloatingActionButton

object NotebookShortcut {
    fun attach(activity: FragmentActivity, root: ViewGroup) {
        val density = activity.resources.displayMetrics.density
        val size = (56 * density).toInt()
        val button = FloatingActionButton(activity).apply {
            contentDescription = "Sổ tay cá nhân"
            tooltipText = "Sổ tay cá nhân"
            setImageResource(R.drawable.ic_notebook)
            imageTintList = null
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#2861EF"))
            customSize = size
            setMaxImageSize((28 * density).toInt())
            shapeAppearanceModel = shapeAppearanceModel.toBuilder().setAllCornerSizes(18 * density).build()
            compatElevation = 4 * density
            visibility = View.GONE
            setOnClickListener {
                if (activity.supportFragmentManager.findFragmentByTag("personal-notebook") == null) {
                    val fromReader = activity.supportFragmentManager.fragments.any { it.isResumed && it.javaClass.simpleName == "StoryReaderFragment" }
                    NotebookDialog().apply { arguments = android.os.Bundle().apply { putString("initial_type", if (fromReader) "HIGHLIGHT" else "NOTE") } }
                        .show(activity.supportFragmentManager, "personal-notebook")
                }
            }
        }
        // FAB computes icon padding from customSize; a larger layout would shift the icon off centre.
        root.addView(button, FrameLayout.LayoutParams(size, size, Gravity.END or Gravity.BOTTOM).apply {
            rightMargin = (16 * density).toInt(); bottomMargin = (88 * density).toInt()
        })
        NotebookDrag.attach(button, root)
        fun update() {
            // During a fade, outgoing login/exam views can remain visible after the next screen resumes.
            fun active(manager: FragmentManager): List<Fragment> = manager.fragments.filter { it.isResumed && it.view != null }.flatMap { listOf(it) + active(it.childFragmentManager) }
            val screens = active(activity.supportFragmentManager).map { it.javaClass.simpleName }
            val inExam = screens.any { it in setOf("ReadingFragment", "ListeningFragment", "WritingFragment", "SpeakingFragment") }
            val noSession = ReviewReminder.currentIdentity().isBlank() || screens.any { it.contains("Login") || it.contains("Splash") || it.contains("Register") }
            button.visibility = if (inExam || noSession || screens.contains("NotebookDialog")) View.GONE else View.VISIBLE
            if (!noSession && screens.any { it == "MenuFragment" }) NotebookSyncWorker.enqueue(activity, ReviewReminder.currentIdentity())
        }
        activity.supportFragmentManager.registerFragmentLifecycleCallbacks(object : FragmentManager.FragmentLifecycleCallbacks() {
            override fun onFragmentResumed(fm: FragmentManager, f: Fragment) { root.post { update() } }
            override fun onFragmentViewDestroyed(fm: FragmentManager, f: Fragment) { root.post { update() } }
        }, true)
    }
}
