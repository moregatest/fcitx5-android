/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Tianyin IME Contributors
 */
package org.fcitx.fcitx5.android.input.voice

/**
 * Android 16 即時更新通知（Live Updates / Promoted Ongoing Notification）顯示規格
 * 對應狀態列黑色膠囊／原子島左側動態音波圖示（0..5 幀）與右側極短狀態文字。
 */
data class VoiceLiveUpdateSpec(
    val shortCriticalText: String,
    val title: String,
    val contentText: String,
    val showStopAction: Boolean,
    val waveFrame: Int = 0
) {
    /**
     * 判斷除音波幀數外之實質文字與操作內容是否一致（用於區分即時更新與音波節流更新）
     */
    fun hasSameContentAs(other: VoiceLiveUpdateSpec?): Boolean {
        if (other == null) return false
        return shortCriticalText == other.shortCriticalText &&
            title == other.title &&
            contentText == other.contentText &&
            showStopAction == other.showStopAction
    }
}

/**
 * 音壓（rmsDb）與 6 幀向量音波圖示（0..5）之純 Kotlin 映射器
 */
object VoiceWaveformMapper {
    const val MIN_RMS_DB = -2f
    const val MAX_RMS_DB = 10f
    const val FRAME_COUNT = 6

    /**
     * 將 Android SpeechRecognizer 回報之 rmsDb 歸一化至 0f..1f
     */
    fun normalizeRmsDb(rmsDb: Float): Float {
        if (rmsDb.isNaN()) return 0f
        return ((rmsDb - MIN_RMS_DB) / (MAX_RMS_DB - MIN_RMS_DB)).coerceIn(0f, 1f)
    }

    /**
     * 依歸一化音量與脈動相位選擇 0..5 號音波幀：
     * 靜默為 0、微弱為 1、中音量於 2/3 左右流動交替、高音量於 4/5 雙峰大振幅跳動。
     */
    fun toWaveFrame(rmsDb: Float, pulseStep: Int): Int {
        val norm = normalizeRmsDb(rmsDb)
        val alt = (pulseStep and 1) != 0
        return when {
            norm < 0.14f -> 0
            norm < 0.36f -> 1
            norm < 0.68f -> if (alt) 3 else 2
            else -> if (alt) 5 else 4
        }
    }
}

/**
 * 將語音輸入狀態機映射為即時更新通知規格（純 Kotlin，零 Android 依賴）
 */
object VoiceLiveUpdateMapper {
    const val SHORT_TEXT_STARTING = "啟動中"
    const val SHORT_TEXT_LISTENING = "聆聽中"
    const val SHORT_TEXT_PROCESSING = "辨識中"

    fun fromState(state: VoiceState, pulseStep: Int = 0): VoiceLiveUpdateSpec? = when (state) {
        is VoiceState.Idle,
        is VoiceState.Error -> null
        is VoiceState.Starting -> VoiceLiveUpdateSpec(
            shortCriticalText = SHORT_TEXT_STARTING,
            title = "天音語音輸入",
            contentText = "正在啟動語音辨識…",
            showStopAction = true,
            waveFrame = 1
        )
        is VoiceState.Listening -> {
            val preview = state.partialText.trim()
            VoiceLiveUpdateSpec(
                shortCriticalText = SHORT_TEXT_LISTENING,
                title = "天音語音輸入・聆聽中",
                contentText = preview.ifEmpty { "正在收音，說完可點擊停止" },
                showStopAction = true,
                waveFrame = VoiceWaveformMapper.toWaveFrame(state.rmsDb, pulseStep)
            )
        }
        is VoiceState.Processing -> VoiceLiveUpdateSpec(
            shortCriticalText = SHORT_TEXT_PROCESSING,
            title = "天音語音輸入・辨識中",
            contentText = "正在完成語音辨識…",
            showStopAction = false,
            waveFrame = 2
        )
    }
}

/**
 * 即時更新通知智慧節流派發器：
 * - 狀態或辨識文字變動時 0ms 立即派發；
 * - 僅音波震動幀變動時依 waveThrottleMs（預設 260ms，約每秒最多 3.8 次）節流更新，
 *   兼顧狀態列膠囊／原子島左側音波隨音量跳動的視覺手感，並避免觸發 Android 通知頻率限流。
 */
class VoiceLiveUpdateDispatcher(
    private val onShowOrUpdate: (VoiceLiveUpdateSpec) -> Unit,
    private val onDismiss: () -> Unit,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val waveThrottleMs: Long = DEFAULT_WAVE_THROTTLE_MS
) {
    private var activeSpec: VoiceLiveUpdateSpec? = null
    private var lastDispatchMs: Long = Long.MIN_VALUE
    private var pulseStep: Int = 0

    fun onVoiceStateChanged(state: VoiceState) {
        val now = clockMs()
        val elapsedSinceLast = if (lastDispatchMs == Long.MIN_VALUE) {
            Long.MAX_VALUE
        } else {
            now - lastDispatchMs
        }
        val nextPulse = if (state is VoiceState.Listening && elapsedSinceLast >= waveThrottleMs) {
            pulseStep + 1
        } else {
            pulseStep
        }
        val nextSpec = VoiceLiveUpdateMapper.fromState(state, nextPulse)

        if (nextSpec == null) {
            if (activeSpec != null) {
                activeSpec = null
                lastDispatchMs = Long.MIN_VALUE
                pulseStep = 0
                onDismiss()
            }
            return
        }

        val contentChanged = !nextSpec.hasSameContentAs(activeSpec)
        val waveChanged = activeSpec == null || nextSpec.waveFrame != activeSpec?.waveFrame

        if (!contentChanged && !waveChanged) return
        if (!contentChanged && elapsedSinceLast < waveThrottleMs) return

        activeSpec = nextSpec
        lastDispatchMs = now
        pulseStep = nextPulse
        onShowOrUpdate(nextSpec)
    }

    fun reset() {
        val hadActive = activeSpec != null
        activeSpec = null
        lastDispatchMs = Long.MIN_VALUE
        pulseStep = 0
        if (hadActive) {
            onDismiss()
        }
    }

    companion object {
        const val DEFAULT_WAVE_THROTTLE_MS = 260L
    }
}
