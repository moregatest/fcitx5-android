/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Tianyin IME Contributors
 */
package org.fcitx.fcitx5.android.input.voice

/**
 * 內嵌語音輸入核心狀態控制器（純 Kotlin、零 Android 依賴，支援輪次隔離與逾時保護）
 */
class VoiceInputController(
    private val engine: VoiceEngine,
    private val hasRecordPermission: () -> Boolean,
    private val canStartInput: () -> Boolean = { true },
    private val hasActiveComposing: () -> Boolean = { false },
    private val timeoutScheduler: VoiceTimeoutScheduler? = null,
    private val startTimeoutMs: Long = DEFAULT_START_TIMEOUT_MS,
    private val processingTimeoutMs: Long = DEFAULT_PROCESSING_TIMEOUT_MS,
    private val onStateChanged: (VoiceState) -> Unit = {},
    private val onCommitText: (String) -> Unit = {},
    private val onPermissionRequired: () -> Unit = {},
    private val onErrorNotice: (String) -> Unit = {},
    private val locale: String = "zh-TW"
) : VoiceEngineListener {

    var state: VoiceState = VoiceState.Idle
        private set

    private var nextSessionId: Long = 0L
    private var activeSessionId: Long? = null
    private var destroyed: Boolean = false
    private var cancelPendingTimeout: (() -> Unit)? = null

    init {
        engine.setListener(this)
    }

    /**
     * 切換語音輸入狀態：待機時開始收音，收音中則停止並進入辨識，處理中則強制取消
     */
    fun toggle() {
        if (destroyed) return
        when (state) {
            is VoiceState.Idle,
            is VoiceState.Error -> startNewSession()
            is VoiceState.Starting,
            is VoiceState.Listening -> stopListening()
            is VoiceState.Processing -> cancelActiveSession()
        }
    }

    private fun startNewSession() {
        if (!canStartInput()) return
        if (hasActiveComposing()) {
            onErrorNotice("請先完成目前的注音選字，再使用語音輸入")
            return
        }
        if (!hasRecordPermission()) {
            onPermissionRequired()
            return
        }
        if (!engine.isAvailable()) {
            emitErrorAndReset(ERROR_ENGINE_UNAVAILABLE, "此裝置未提供可用的語音辨識服務")
            return
        }
        val sid = ++nextSessionId
        activeSessionId = sid
        updateState(VoiceState.Starting)
        scheduleTimeout(sid, startTimeoutMs, "語音辨識啟動逾時，請再試一次")
        engine.startListening(sid, locale)
    }

    /**
     * 主動結束收音並等待最終辨識結果
     */
    fun stopListening() {
        if (destroyed) return
        val sid = activeSessionId ?: return
        if (state !is VoiceState.Starting && state !is VoiceState.Listening) return
        updateState(VoiceState.Processing)
        scheduleTimeout(sid, processingTimeoutMs, "語音辨識逾時，請再試一次")
        engine.stopListening(sid)
    }

    /**
     * 立即使當前輪次失效並取消底層引擎，防止遲到回呼上屏或干擾後續錄音
     */
    fun cancelActiveSession() {
        val sid = activeSessionId
        activeSessionId = null
        clearTimeout()
        if (sid != null) {
            engine.cancel(sid)
        }
        if (state !is VoiceState.Idle) {
            updateState(VoiceState.Idle)
        }
    }

    /**
     * 鍵盤收起、欄位切換或輸入重啟時強制中止收音並安全歸位
     */
    fun onKeyboardHidden() {
        cancelActiveSession()
    }

    override fun onReadyForSpeech(sessionId: Long) {
        if (destroyed || sessionId != activeSessionId) return
        if (state is VoiceState.Starting || state is VoiceState.Listening) {
            clearTimeout()
            updateState(VoiceState.Listening())
        }
    }

    override fun onRmsChanged(sessionId: Long, rmsDb: Float) {
        if (destroyed || sessionId != activeSessionId) return
        val current = state as? VoiceState.Listening ?: return
        updateState(current.copy(rmsDb = rmsDb))
    }

    override fun onPartialResult(sessionId: Long, text: String) {
        if (destroyed || sessionId != activeSessionId) return
        if (state !is VoiceState.Starting && state !is VoiceState.Listening) return
        clearTimeout()
        val currentRms = (state as? VoiceState.Listening)?.rmsDb ?: 0f
        updateState(VoiceState.Listening(partialText = text, rmsDb = currentRms))
    }

    override fun onEndOfSpeech(sessionId: Long) {
        if (destroyed || sessionId != activeSessionId) return
        if (state is VoiceState.Starting || state is VoiceState.Listening) {
            updateState(VoiceState.Processing)
            scheduleTimeout(sessionId, processingTimeoutMs, "語音辨識逾時，請再試一次")
        }
    }

    override fun onFinalResult(sessionId: Long, text: String) {
        if (destroyed || sessionId != activeSessionId) return
        // 先使輪次失效，避免同輪重複結果再次上屏
        activeSessionId = null
        clearTimeout()
        if (text.isNotBlank() && canStartInput()) {
            onCommitText(text)
        }
        updateState(VoiceState.Idle)
    }

    override fun onError(sessionId: Long, code: Int, message: String) {
        if (destroyed || sessionId != activeSessionId) return
        activeSessionId = null
        clearTimeout()
        emitErrorAndReset(code, message)
    }

    /**
     * 服務銷毀時釋放底層語音引擎資源並拒絕所有後續遲到回呼
     */
    fun destroy() {
        destroyed = true
        activeSessionId = null
        clearTimeout()
        engine.setListener(null)
        engine.destroy()
        if (state !is VoiceState.Idle) {
            updateState(VoiceState.Idle)
        }
    }

    private fun scheduleTimeout(sessionId: Long, delayMs: Long, message: String) {
        clearTimeout()
        val scheduler = timeoutScheduler ?: return
        cancelPendingTimeout = scheduler.schedule(delayMs) {
            handleTimeout(sessionId, message)
        }
    }

    private fun handleTimeout(sessionId: Long, message: String) {
        if (destroyed || sessionId != activeSessionId) return
        activeSessionId = null
        clearTimeout()
        engine.cancel(sessionId)
        emitErrorAndReset(ERROR_TIMEOUT, message)
    }

    private fun clearTimeout() {
        cancelPendingTimeout?.invoke()
        cancelPendingTimeout = null
    }

    private fun emitErrorAndReset(code: Int, message: String) {
        updateState(VoiceState.Error(code, message))
        onErrorNotice(message)
        updateState(VoiceState.Idle)
    }

    private fun updateState(newState: VoiceState) {
        state = newState
        onStateChanged(newState)
    }

    companion object {
        const val ERROR_ENGINE_UNAVAILABLE = -1
        const val ERROR_TIMEOUT = -2
        const val DEFAULT_START_TIMEOUT_MS = 8_000L
        const val DEFAULT_PROCESSING_TIMEOUT_MS = 8_000L
    }
}
