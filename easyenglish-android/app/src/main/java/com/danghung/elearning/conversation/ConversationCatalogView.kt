package com.danghung.elearning.conversation

import android.content.Context
import android.view.View
import android.widget.LinearLayout
import com.danghung.elearning.R

/** Renders selectable scenarios and history without owning session/network state. */
internal class ConversationCatalogView(context: Context) {
    private val ui = ConversationViews(context)

    fun render(
        parent: LinearLayout,
        state: ConversationState,
        level: String,
        onLevel: (String) -> Unit,
        onScenario: (Scenario) -> Unit,
        onOpen: (String) -> Unit
    ) = with(ui) {
        val hero = row().apply {
            background = surface("#E9F0FF", 20, false)
            setPadding(dp(16), dp(14), dp(8), dp(14))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) }
        }
        hero.addView(column().apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            addView(label("Nói tự tin hơn mỗi ngày", 20f, true))
            addView(label("Chọn một tình huống để bắt đầu.", 13f, color = muted).apply {
                setPadding(0, dp(6), 0, 0)
            })
        })
        hero.addView(ConversationAvatar(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(84), dp(92))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        parent.addView(hero)

        section(parent, "Trình độ")
        val levels = row().apply {
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = surface()
        }
        listOf("EASY", "MEDIUM", "HARD").forEach { key ->
            levels.addView(button(levelName(key), level == key) { onLevel(key) }.apply {
                tag = "conversation-level-$key"
                isSelected = level == key
                contentDescription = "Trình độ ${levelName(key)}"
                isEnabled = !state.busy
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
        }
        parent.addView(levels)
        section(parent, "Chọn tình huống")
        state.catalog?.scenarios?.forEach { scenario ->
            val item = row().apply {
                tag = "conversation-scenario-${scenario.id}"
                background = surface()
                setPadding(dp(12), dp(12), dp(12), dp(12))
                minimumHeight = dp(84)
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
                isEnabled = !state.busy && !state.offline
                isClickable = true
                isFocusable = true
                val attributes = context.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
                foreground = attributes.getDrawable(0)
                attributes.recycle()
                setOnClickListener { onScenario(scenario) }
                contentDescription = "${scenario.title}. ${scenario.description}. Xem nhiệm vụ"
            }
            item.addView(iconTile(scenario.id))
            item.addView(column().apply {
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(12); marginEnd = dp(8) }
                addView(label(scenario.title, 16f, true))
                addView(label(shortDescription(scenario), 12f, color = muted).apply { setPadding(0, dp(3), 0, 0) })
                addView(label("5–10 lượt", 11f, color = blue).apply { setPadding(0, dp(4), 0, 0) })
            })
            item.addView(icon(R.drawable.ic_conversation_chevron, 18))
            parent.addView(item)
        }

        if (state.history.isNotEmpty()) {
            section(parent, "Gần đây")
            val anchor = View(context).apply {
                tag = "conversation-history-anchor"
                layoutParams = LinearLayout.LayoutParams(1, 1)
            }
            parent.addView(anchor)
            state.history.forEach { session ->
                card(parent).apply {
                    val title = session.scenario?.title ?: state.catalog?.scenarios?.firstOrNull { it.id == session.scenarioId }?.title ?: session.scenarioId
                    addView(label(title, 15f, true))
                    addView(label("${levelName(session.level)} · ${session.turnCount} lượt · ${if (session.status == "FINISHED") "Đã tổng kết" else "Đang luyện"}", 12f, color = muted).apply {
                        setPadding(0, dp(6), 0, 0)
                    })
                    addView(button("Tiếp tục  →") { onOpen(session.id) }.apply { isEnabled = !state.busy })
                }
            }
        }
    }

    private fun shortDescription(scenario: Scenario): String = when (scenario.id) {
        "cafe" -> "Gọi món, hỏi giá"
        "directions" -> "Tìm đường và xác nhận"
        "hotel" -> "Nhận phòng, yêu cầu hỗ trợ"
        "shopping" -> "Chọn đồ, đổi sản phẩm"
        "interview" -> "Giới thiệu bản thân"
        else -> scenario.description
    }
}
