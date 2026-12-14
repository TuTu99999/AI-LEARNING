package com.danghung.elearning.conversation

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.widget.NestedScrollView
import com.danghung.elearning.R
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog

/** Task preview is scrollable on small screens and keeps the primary action explicit. */
internal class ConversationScenarioSheet(
    context: Context,
    scenario: Scenario,
    level: String,
    onStart: () -> Unit
) : BottomSheetDialog(context) {
    init {
        val ui = ConversationViews(context)
        with(ui) {
            val content = column().apply {
                setPadding(dp(20), dp(10), dp(20), dp(24))
                background = surface("#FFFFFF", 26, false)
            }
            content.addView(View(context).apply {
                background = surface("#BBC6D8", 3, false)
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(4)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    bottomMargin = dp(14)
                }
            })
            val top = row()
            top.addView(label("${levelName(level)} · 5–10 lượt", 12f, true, blue).apply {
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
            top.addView(replay { dismiss() }.apply {
                setIconResource(R.drawable.ic_conversation_close)
                contentDescription = "Đóng nhiệm vụ"
            })
            content.addView(top)
            val heading = row()
            heading.addView(column().apply {
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                addView(iconTile(scenario.id))
                addView(label(scenario.title, 24f, true).apply { setPadding(0, dp(12), 0, dp(6)) })
                addView(label(roleDescription(scenario.id), 14f, color = muted))
            })
            heading.addView(ConversationAvatar(context).apply {
                reaction = "PLEASED"
                layoutParams = LinearLayout.LayoutParams(dp(104), dp(118))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            })
            content.addView(heading)
            section(content, "Nhiệm vụ của bạn")
            scenario.objectives.forEachIndexed { index, objective ->
                val task = row().apply {
                    background = surface("#F8FAFF", 16)
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    minimumHeight = dp(56)
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
                }
                task.addView(label("%02d".format(index + 1), 14f, true, blue).apply {
                    gravity = Gravity.CENTER
                    background = surface("#E9F0FF", 12, false)
                    layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
                })
                task.addView(label(objective.label, 15f).apply {
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(12) }
                })
                content.addView(task)
            }
            content.addView(button("Bắt đầu trò chuyện", true) {
                dismiss()
                onStart()
            }.apply {
                tag = "conversation-start-scenario"
                setIconResource(R.drawable.ic_conversation_arrow)
                iconGravity = com.google.android.material.button.MaterialButton.ICON_GRAVITY_TEXT_END
                iconTint = android.content.res.ColorStateList.valueOf(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) }
            })
            content.addView(button("Chọn tình huống khác") { dismiss() }.apply {
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
            })
            setContentView(NestedScrollView(context).apply {
                isFillViewport = false
                addView(content)
            })
            setOnShowListener {
                findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet)?.apply {
                    background = surface("#FFFFFF", 26, false)
                    val limit = (context.resources.displayMetrics.heightPixels * .88f).toInt()
                    layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
                    val scroll = getChildAt(0)
                    if (scroll != null) {
                        scroll.measure(
                            View.MeasureSpec.makeMeasureSpec(if (width > 0) width else context.resources.displayMetrics.widthPixels, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(limit, View.MeasureSpec.AT_MOST)
                        )
                        layoutParams.height = minOf(scroll.measuredHeight, limit)
                    }
                    requestLayout()
                    BottomSheetBehavior.from(this).apply {
                        skipCollapsed = true
                        state = BottomSheetBehavior.STATE_EXPANDED
                    }
                }
            }
        }
    }

    private fun roleDescription(id: String): String = when (id) {
        "cafe" -> "Bạn là khách. AI là nhân viên quán."
        "directions" -> "Bạn hỏi đường. AI là người địa phương."
        "hotel" -> "Bạn là khách. AI là lễ tân."
        "shopping" -> "Bạn là khách. AI là nhân viên cửa hàng."
        else -> "Bạn ứng tuyển. AI là người phỏng vấn."
    }
}
