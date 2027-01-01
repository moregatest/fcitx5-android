/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Tianyin IME Contributors
 */
package org.fcitx.fcitx5.android.input.voice

/**
 * Android 16 即時更新通知（Live Updates / Promoted Ongoing Notification）顯示規格
 * 對應狀態列黑色膠囊／原子島左側麥克風圖示與右側極短狀態文字。
 */
data class VoiceLiveUpdateSpec(
    val shortCriticalText: String,
    val title: String,
    val contentText: String,
    val showStopAction: Boolean
)

/**
 * 將語音輸入狀態機映射為即時更新通知規格（純 Kotlin，零 Android 依賴）
 */
object VoiceLiveUpdateMapper {
    const val SHORT_TEXT_STARTING = "啟動中"
    const val SHORT_TEXT_LISTENING = "聆聽中"
    const val SHORT_TEXT_PROCESSING = "辨識中"

    fun fromState(state: VoiceState): VoiceLiveUpdateSpec? = when (state) {
        is VoiceState.Idle,
        is VoiceState.Error -> null
        is VoiceState.Starting -> VoiceLiveUpdateSpec(
            shortCriticalText = SHORT_TEXT_STARTING,
            title = "天音語音輸入",
            contentText = "正在啟動語音辨識…",
            showStopAction = true
        )
        is VoiceState.Listening -> {
            val preview = state.partialText.trim()
            VoiceLiveUpdateSpec(
                shortCriticalText = SHORT_TEXT_LISTENING,
                title = "天音語音輸入・聆聽中",
                contentText = preview.ifEmpty { "正在收音，說完可點擊停止" },
                showStopAction = true
            )
        }
        is VoiceState.Processing -> VoiceLiveUpdateSpec(
            shortCriticalText = SHORT_TEXT_PROCESSING,
            title = "天音語音輸入・辨識中",
            contentText = "正在完成語音辨識…",
            showStopAction = false
        )
    }
}

/**
 * 即時更新通知節流派發器：過濾高頻 rmsDb 變動，僅在實質狀態或即時文字變化時更新前景通知，
 * 避免觸發系統通知頻率限制或造成膠囊閃爍。
 */
class VoiceLiveUpdateDispatcher(
    private val onShowOrUpdate: (VoiceLiveUpdateSpec) -> Unit,
    private val onDismiss: () -> Unit
) {
    private var activeSpec: VoiceLiveUpdateSpec? = null

    fun onVoiceStateChanged(state: VoiceState) {
        val nextSpec = VoiceLiveUpdateMapper.fromState(state)
        if (nextSpec == activeSpec) return
        activeSpec = nextSpec
        if (nextSpec != null) {
            onShowOrUpdate(nextSpec)
        } else {
            onDismiss()
        }
    }

    fun reset() {
        val hadActive = activeSpec != null
        activeSpec = null
        if (hadActive) {
            onDismiss()
        }
    }
}
