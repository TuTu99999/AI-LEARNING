package com.danghung.elearning.conversation

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.DialogFragment
import com.danghung.elearning.databinding.DialogConversationFinishBinding

/** Dismissal keeps the session active; only explicit confirmation requests its summary. */
class ConversationFinishDialog : DialogFragment() {
    companion object {
        const val TAG = "conversation-finish"
        const val RESULT_KEY = "conversation-finish-confirmed"
    }

    private var binding: DialogConversationFinishBinding? = null
    private var confirmed = false

    override fun onCreateDialog(savedInstanceState: Bundle?) =
        Dialog(requireContext(), com.google.android.material.R.style.Theme_MaterialComponents_Light_NoActionBar)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        DialogConversationFinishBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding!!
        b.finishAvatar.reaction = "PLEASED"
        b.finishClose.setOnClickListener { dismiss() }
        b.finishContinue.setOnClickListener { dismiss() }
        b.finishConfirm.setOnClickListener {
            if (!confirmed) {
                confirmed = true
                b.finishConfirm.isEnabled = false
                parentFragmentManager.setFragmentResult(RESULT_KEY, bundleOf())
                dismiss()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val window = dialog?.window ?: return
        val content = binding?.root ?: return
        val metrics = resources.displayMetrics
        fun dp(value: Int) = (value * metrics.density).toInt()
        val bars = ViewCompat.getRootWindowInsets(requireActivity().window.decorView)
            ?.getInsets(WindowInsetsCompat.Type.systemBars())
        val width = minOf(dp(400), metrics.widthPixels - dp(40) - (bars?.left ?: 0) - (bars?.right ?: 0))
        val maxHeight = metrics.heightPixels - dp(48) - (bars?.top ?: 0) - (bars?.bottom ?: 0)
        content.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(maxHeight, View.MeasureSpec.AT_MOST))
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND or WindowManager.LayoutParams.FLAG_SECURE)
        window.setDimAmount(.32f)
        window.setGravity(Gravity.CENTER)
        window.setLayout(width, content.measuredHeight)
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }
}
