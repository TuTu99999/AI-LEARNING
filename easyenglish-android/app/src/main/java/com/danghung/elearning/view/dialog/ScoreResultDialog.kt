package com.danghung.elearning.view.dialog

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.isVisible
import com.danghung.elearning.R
import com.danghung.elearning.databinding.ViewScoreResultBinding
import java.util.Locale

/** Shows the submitted band and optionally starts on-demand feedback generation. */
class ScoreResultDialog(
    context: Context,
    skillName: String,
    score: Double?,
    private val onRequestFeedback: (() -> Unit)? = null,
    scoreLabel: String = context.getString(R.string.txt_score_estimated_band),
    awaitingFinalScore: Boolean = false,
    private val onDone: () -> Unit
) : Dialog(context) {

    private val binding = ViewScoreResultBinding.inflate(layoutInflater)
    private var actionHandled = false

    init {
        setContentView(binding.root)
        window?.setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
        setCancelable(true)
        setCanceledOnTouchOutside(false)
        setOnCancelListener { finish(onDone) }

        updateResult(skillName, score, scoreLabel, awaitingFinalScore)
        binding.btnRequestFeedback.setOnClickListener {
            onRequestFeedback?.let { finish(it) }
        }
        binding.btnDone.setOnClickListener {
            finish(onDone)
        }
    }

    private fun finish(action: () -> Unit) {
        if (actionHandled) return
        actionHandled = true
        dismiss()
        action()
    }

    override fun onStart() {
        super.onStart()
        resizeWindow()
        window?.apply {
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(.35f)
            setGravity(Gravity.CENTER)
        }
    }

    private fun resizeWindow() {
        val metrics = context.resources.displayMetrics
        fun dp(value: Int) = (value * metrics.density).toInt()
        val bars = window?.decorView?.let { ViewCompat.getRootWindowInsets(it) }
            ?.getInsets(WindowInsetsCompat.Type.systemBars())
        val width = minOf(dp(360), metrics.widthPixels - dp(40) - (bars?.left ?: 0) - (bars?.right ?: 0))
        val maxHeight = metrics.heightPixels - dp(48) - (bars?.top ?: 0) - (bars?.bottom ?: 0)
        binding.root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(maxHeight, View.MeasureSpec.AT_MOST))
        window?.setLayout(width, binding.root.measuredHeight)
    }

    /** Rebinds a provisional result when the background reviewer publishes the final band. */
    fun updateResult(
        skillName: String,
        score: Double?,
        scoreLabel: String,
        awaitingFinalScore: Boolean = false
    ) {
        binding.tvResultTitle.text = context.getString(R.string.txt_score_result_title, skillName.substringBefore(" ("))
        binding.tvScoreLabel.text = scoreLabel
        binding.tvBandScore.text = score?.let { String.format(Locale.US, "%.1f", it) } ?: "--"
        setAwaitingFinalScore(awaitingFinalScore)
        if (isShowing) binding.root.post { if (isShowing) resizeWindow() }
    }

    fun setAwaitingFinalScore(awaiting: Boolean) {
        binding.tvReviewStatus.isVisible = awaiting
        binding.btnDone.isEnabled = true
        binding.btnDone.alpha = 1f
        binding.btnDone.text = context.getString(R.string.txt_done)
        binding.btnRequestFeedback.isVisible = onRequestFeedback != null
    }
}
