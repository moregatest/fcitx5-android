/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Tianyin IME Contributors
 */
package org.fcitx.fcitx5.android.input.voice

/**
 * 內嵌語音輸入核心狀態控制器（純 Kotlin、零 Android 依賴，支援輪次隔離、暫態自動重試、部分結果救援與逾時保護）
 */
class VoiceInputController(
    private val engine: VoiceEngine,
    private val hasRecordPermission: () -> Boolean,
    private val canStartInput: () -> Boolean = { true },
    private val hasActiveComposing: () -> Boolean = { false },
    private val timeoutScheduler: VoiceTimeoutScheduler? = null,
    private val startTimeoutMs: Long = DEFAULT_START_TIMEOUT_MS,
    private val processingTimeoutMs: Long = DEFAULT_PROCESSING_TIMEOUT_MS,
    private val retryDelayMs: Long = DEFAULT_RETRY_DELAY_MS,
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
    private var lastPartialText: String = ""
    private var retriedCurrentAttempt: Boolean = false
    private var destroyed: Boolean = false
    private var cancelPendingTimeout: (() -> Unit)? = null
    private var cancelPendingRetry: (() -> Unit)? = null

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
        clearPendingRetry()
        lastPartialText = ""
        retriedCurrentAttempt = false
        launchEngineSession()
    }

    private fun launchEngineSession() {
        val sid = ++nextSessionId
        activeSessionId = sid
        updateState(VoiceState.Starting)
        scheduleTimeout(sid, startTimeoutMs, "語音辨識啟動逾時，請再試一次")
        engine.startListening(sid, locale)
    }

    /**
     * 主動結束收音並等待最終辨識結果；若仍在重試退避等待期則直接安全取消
     */
    fun stopListening() {
        if (destroyed) return
        if (state !is VoiceState.Starting && state !is VoiceState.Listening) return
        val sid = activeSessionId
        if (sid == null) {
            cancelActiveSession()
            return
        }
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
        lastPartialText = ""
        retriedCurrentAttempt = false
        clearTimeout()
        clearPendingRetry()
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
        if (text.isNotBlank()) {
            lastPartialText = text
        }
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
        lastPartialText = ""
        retriedCurrentAttempt = false
        clearTimeout()
        clearPendingRetry()
        if (text.isNotBlank() && canStartInput()) {
            onCommitText(text)
        }
        updateState(VoiceState.Idle)
    }

    override fun onError(sessionId: Long, code: Int, message: String) {
        if (destroyed || sessionId != activeSessionId) return
        val currentState = state
        val partialBackup = lastPartialText
        activeSessionId = null
        clearTimeout()

        // 1. 啟動階段遇到暫態系統服務錯誤（如服務剛斷線或忙碌）：自動延遲退避重試一次
        if (currentState is VoiceState.Starting &&
            !retriedCurrentAttempt &&
            isTransientStartError(code) &&
            timeoutScheduler != null
        ) {
            retriedCurrentAttempt = true
            engine.cancel(sessionId)
            scheduleRetry()
            return
        }

        // 2. 已收音並拿到即時部分辨識結果，但收尾時遇暫態錯誤／無匹配：改以部分結果安全救援上屏
        if ((currentState is VoiceState.Listening || currentState is VoiceState.Processing) &&
            partialBackup.isNotBlank() &&
            isRecoverableWithPartialText(code)
        ) {
            lastPartialText = ""
            retriedCurrentAttempt = false
            clearPendingRetry()
            if (canStartInput()) {
                onCommitText(partialBackup)
            }
            updateState(VoiceState.Idle)
            return
        }

        lastPartialText = ""
        retriedCurrentAttempt = false
        clearPendingRetry()
        emitErrorAndReset(code, message)
    }

    /**
     * 服務銷毀時釋放底層語音引擎資源並拒絕所有後續遲到回呼
     */
    fun destroy() {
        destroyed = true
        activeSessionId = null
        lastPartialText = ""
        retriedCurrentAttempt = false
        clearTimeout()
        clearPendingRetry()
        engine.setListener(null)
        engine.destroy()
        if (state !is VoiceState.Idle) {
            updateState(VoiceState.Idle)
        }
    }

    private fun scheduleRetry() {
        clearPendingRetry()
        val scheduler = timeoutScheduler ?: return
        cancelPendingRetry = scheduler.schedule(retryDelayMs) {
            cancelPendingRetry = null
            if (destroyed || state !is VoiceState.Starting) return@schedule
            if (!canStartInput() || !hasRecordPermission()) {
                retriedCurrentAttempt = false
                updateState(VoiceState.Idle)
                return@schedule
            }
            if (!engine.isAvailable()) {
                retriedCurrentAttempt = false
                emitErrorAndReset(ERROR_ENGINE_UNAVAILABLE, "此裝置未提供可用的語音辨識服務")
                return@schedule
            }
            launchEngineSession()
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
        val currentState = state
        val partialBackup = lastPartialText
        activeSessionId = null
        lastPartialText = ""
        retriedCurrentAttempt = false
        clearTimeout()
        clearPendingRetry()
        engine.cancel(sessionId)

        // 若進入處理階段逾時前已取得即時辨識結果，優先上屏避免白講一場
        if (currentState is VoiceState.Processing && partialBackup.isNotBlank()) {
            if (canStartInput()) {
                onCommitText(partialBackup)
            }
            updateState(VoiceState.Idle)
            return
        }
        emitErrorAndReset(ERROR_TIMEOUT, message)
    }

    private fun clearTimeout() {
        cancelPendingTimeout?.invoke()
        cancelPendingTimeout = null
    }

    private fun clearPendingRetry() {
        cancelPendingRetry?.invoke()
        cancelPendingRetry = null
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

        // 與 android.speech.SpeechRecognizer 錯誤碼常數對齊（純 Kotlin 便於 JVM 單元測試）
        const val ERROR_NETWORK_TIMEOUT = 1
        const val ERROR_NETWORK = 2
        const val ERROR_AUDIO = 3
        const val ERROR_CLIENT = 5
        const val ERROR_SPEECH_TIMEOUT = 6
        const val ERROR_NO_MATCH = 7
        const val ERROR_RECOGNIZER_BUSY = 8
        const val ERROR_SERVER_DISCONNECTED = 11

        const val DEFAULT_START_TIMEOUT_MS = 8_000L
        const val DEFAULT_PROCESSING_TIMEOUT_MS = 8_000L
        const val DEFAULT_RETRY_DELAY_MS = 250L

        /**
         * 啟動期（尚未就緒收音）可透過短暫退避自動重試恢復之系統暫態錯誤
         */
        fun isTransientStartError(code: Int): Boolean = code == ERROR_AUDIO ||
            code == ERROR_CLIENT ||
            code == ERROR_RECOGNIZER_BUSY ||
            code == ERROR_SERVER_DISCONNECTED

        /**
         * 已收到部分辨識文字後，收尾階段可用部分結果救援上屏之錯誤碼
         */
        fun isRecoverableWithPartialText(code: Int): Boolean = code == ERROR_NETWORK_TIMEOUT ||
            code == ERROR_NETWORK ||
            code == ERROR_CLIENT ||
            code == ERROR_SPEECH_TIMEOUT ||
            code == ERROR_NO_MATCH ||
            code == ERROR_SERVER_DISCONNECTED ||
            code == ERROR_TIMEOUT
    }
}
