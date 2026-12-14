package com.danghung.elearning.notebook

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.DialogFragment

internal fun DialogFragment.sizeNotebookCard(root: View) {
    val window = dialog?.window ?: return
    val metrics = resources.displayMetrics
    fun dp(value: Int) = (value * metrics.density).toInt()
    val bars = ViewCompat.getRootWindowInsets(requireActivity().window.decorView)?.getInsets(WindowInsetsCompat.Type.systemBars())
    val width = minOf(dp(400), metrics.widthPixels - dp(40) - (bars?.left ?: 0) - (bars?.right ?: 0))
    val maxHeight = metrics.heightPixels - dp(48) - (bars?.top ?: 0) - (bars?.bottom ?: 0)
    root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(maxHeight, View.MeasureSpec.AT_MOST))
    window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
    window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND or WindowManager.LayoutParams.FLAG_SECURE)
    window.setDimAmount(.30f)
    window.setGravity(Gravity.CENTER)
    window.setLayout(width, root.measuredHeight)
}
