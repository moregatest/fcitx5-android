/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Tianyin IME Contributors
 */
package org.fcitx.fcitx5.android.input.voice

/**
 * 內嵌語音輸入核心狀態控制器（純 Kotlin、零 Android 依賴，便於 JUnit 4 單元測試）
 */
class VoiceInputController(
    private val engine: VoiceEngine,
    private val hasRecordPermission: () -> Boolean,
    private val onStateChanged: (VoiceState) -> Unit = {},
    private val onComposingText: (String) -> Unit = {},
    private val onCommitText: (String) -> Unit = {},
    private val onPermissionRequired: () -> Unit = {},
    private val onErrorNotice: (String) -> Unit = {},
    private val locale: String = "zh-TW"
) : VoiceEngineListener {

    var state: VoiceState = VoiceState.Idle
        private set

    private var hasComposingText: Boolean = false

    init {
        engine.setListener(this)
    }

    /**
     * 切換語音輸入狀態：待機時開始收音，收音中則停止並進入辨識
     */
    fun toggle() {
        when (state) {
            is VoiceState.Idle,
            is VoiceState.Error -> {
                if (!hasRecordPermission()) {
                    onPermissionRequired()
                    return
                }
                if (!engine.isAvailable()) {
                    emitErrorAndReset(ERROR_ENGINE_UNAVAILABLE, "此裝置未提供可用的語音辨識服務")
                    return
                }
                updateState(VoiceState.Starting)
                engine.startListening(locale)
            }
            is VoiceState.Starting,
            is VoiceState.Listening -> {
                updateState(VoiceState.Processing)
                engine.stopListening()
            }
            is VoiceState.Processing -> {
                // 辨識等待中再次點擊時強制取消，避免長時間卡住
                onKeyboardHidden()
            }
        }
    }

    override fun onReadyForSpeech() {
        if (state is VoiceState.Starting || state is VoiceState.Listening) {
            updateState(VoiceState.Listening())
        }
    }

    override fun onRmsChanged(rmsDb: Float) {
        val current = state as? VoiceState.Listening ?: return
        updateState(current.copy(rmsDb = rmsDb))
    }

    override fun onPartialResult(text: String) {
        if (state !is VoiceState.Starting && state !is VoiceState.Listening) return
        val currentRms = (state as? VoiceState.Listening)?.rmsDb ?: 0f
        updateState(VoiceState.Listening(partialText = text, rmsDb = currentRms))
        if (text.isNotEmpty()) {
            hasComposingText = true
            onComposingText(text)
        }
    }

    override fun onEndOfSpeech() {
        if (state is VoiceState.Listening) {
            updateState(VoiceState.Processing)
        }
    }

    override fun onFinalResult(text: String) {
        clearComposingIfNeeded()
        if (text.isNotBlank()) {
            onCommitText(text)
        }
        updateState(VoiceState.Idle)
    }

    override fun onError(code: Int, message: String) {
        emitErrorAndReset(code, message)
    }

    /**
     * 鍵盤收起或切換時強制中止收音並安全歸位
     */
    fun onKeyboardHidden() {
        val active = state !is VoiceState.Idle
        if (active) {
            engine.cancel()
        }
        clearComposingIfNeeded()
        if (active) {
            updateState(VoiceState.Idle)
        }
    }

    /**
     * 服務銷毀時釋放底層語音引擎資源
     */
    fun destroy() {
        clearComposingIfNeeded()
        engine.setListener(null)
        engine.destroy()
        updateState(VoiceState.Idle)
    }

    private fun emitErrorAndReset(code: Int, message: String) {
        clearComposingIfNeeded()
        updateState(VoiceState.Error(code, message))
        onErrorNotice(message)
        updateState(VoiceState.Idle)
    }

    private fun clearComposingIfNeeded() {
        if (hasComposingText) {
            hasComposingText = false
            onComposingText("")
        }
    }

    private fun updateState(newState: VoiceState) {
        state = newState
        onStateChanged(newState)
    }

    companion object {
        const val ERROR_ENGINE_UNAVAILABLE = -1
    }
}
