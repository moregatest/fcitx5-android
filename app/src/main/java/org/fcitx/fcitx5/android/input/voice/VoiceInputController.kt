/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Tianyin IME Contributors
 */
package org.fcitx.fcitx5.android.input.voice

/**
 * 內嵌語音輸入核心狀態控制器（純 Kotlin、零 Android 依賴）：
 * 支援輪次隔離、暫態自動重試、部分結果救援、逾時保護，以及「按停止才結束」之連續聽寫自動續錄模式。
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
    private val continuousMode: Boolean = false,
    private val continueDelayMs: Long = DEFAULT_CONTINUE_DELAY_MS,
    private val maxSilentContinues: Int = DEFAULT_MAX_SILENT_CONTINUES,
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
    private var userRequestedStop: Boolean = false
    private var consecutiveSilentRounds: Int = 0
    private var committedSegmentsCount: Int = 0
    private var destroyed: Boolean = false
    private var cancelPendingTimeout: (() -> Unit)? = null
    private var cancelPendingRetry: (() -> Unit)? = null

    init {
        engine.setListener(this)
    }

    /**
     * 切換語音輸入狀態：待機時開始收音，收音中則主動停止並收尾上屏，處理中則強制取消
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
        userRequestedStop = false
        consecutiveSilentRounds = 0
        committedSegmentsCount = 0
        launchEngineSession(keepListeningUi = false)
    }

    private fun launchEngineSession(keepListeningUi: Boolean) {
        val sid = ++nextSessionId
        activeSessionId = sid
        if (!keepListeningUi) {
            updateState(VoiceState.Starting)
        }
        scheduleTimeout(sid, startTimeoutMs, "語音辨識啟動逾時，請再試一次")
        engine.startListening(sid, locale)
    }

    /**
     * 主動結束收音並等待最終辨識結果（不再續錄）；若仍在退避／續錄等待期則直接安全歸位
     */
    fun stopListening() {
        if (destroyed) return
        if (state !is VoiceState.Starting && state !is VoiceState.Listening) return
        userRequestedStop = true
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
        userRequestedStop = false
        consecutiveSilentRounds = 0
        committedSegmentsCount = 0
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
            retriedCurrentAttempt = false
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
            // 連續聽寫且使用者未主動點停止時，維持聆聽外觀避免頂部膠囊頻繁在「聆聽中／辨識中」閃動，
            // 仍掛上處理逾時保護防止底層卡死
            if (!shouldContinueAfterSegment()) {
                updateState(VoiceState.Processing)
            }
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

        val hasText = text.isNotBlank()
        if (hasText && canStartInput()) {
            committedSegmentsCount++
            consecutiveSilentRounds = 0
            onCommitText(text)
        } else if (!hasText) {
            consecutiveSilentRounds++
        }

        if (shouldContinueAfterSegment() && canStartInput()) {
            if (!hasText && consecutiveSilentRounds > maxSilentContinues) {
                finishSilentlyToIdle()
                return
            }
            scheduleNextContinuousSegment()
            return
        }
        finishSilentlyToIdle()
    }

    override fun onError(sessionId: Long, code: Int, message: String) {
        if (destroyed || sessionId != activeSessionId) return
        val currentState = state
        val partialBackup = lastPartialText
        activeSessionId = null
        clearTimeout()

        // 1. 啟動期（或續錄剛啟動）遇暫態系統服務錯誤：自動延遲退避重試一次
        if ((currentState is VoiceState.Starting ||
                (shouldContinueAfterSegment() && partialBackup.isBlank())) &&
            !retriedCurrentAttempt &&
            isTransientStartError(code) &&
            timeoutScheduler != null
        ) {
            retriedCurrentAttempt = true
            engine.cancel(sessionId)
            scheduleDelayedLaunch(retryDelayMs, keepListeningUi = currentState is VoiceState.Listening)
            return
        }

        // 2. 已收到即時部分文字但收尾遇暫態錯誤／無匹配：先救援上屏
        if ((currentState is VoiceState.Listening || currentState is VoiceState.Processing) &&
            partialBackup.isNotBlank() &&
            isRecoverableWithPartialText(code)
        ) {
            lastPartialText = ""
            retriedCurrentAttempt = false
            clearPendingRetry()
            if (canStartInput()) {
                committedSegmentsCount++
                consecutiveSilentRounds = 0
                onCommitText(partialBackup)
            }
            if (shouldContinueAfterSegment() && canStartInput()) {
                scheduleNextContinuousSegment()
            } else {
                finishSilentlyToIdle()
            }
            return
        }

        // 3. 連續聽寫期間因換氣停頓收到無聲／無匹配：未超過靜默續錄上限前靜默續接，超過則優雅結束；
        //    若前面已有成功上屏文字且使用者主動點停止收尾時遇無聲／無匹配，亦直接安靜收起不跳誤報
        if (code == ERROR_NO_MATCH || code == ERROR_SPEECH_TIMEOUT) {
            if (shouldContinueAfterSegment()) {
                lastPartialText = ""
                retriedCurrentAttempt = false
                consecutiveSilentRounds++
                if (consecutiveSilentRounds <= maxSilentContinues && canStartInput()) {
                    scheduleNextContinuousSegment()
                    return
                }
                if (committedSegmentsCount > 0) {
                    finishSilentlyToIdle()
                    return
                }
            } else if (userRequestedStop && committedSegmentsCount > 0) {
                finishSilentlyToIdle()
                return
            }
        }

        lastPartialText = ""
        retriedCurrentAttempt = false
        userRequestedStop = false
        consecutiveSilentRounds = 0
        committedSegmentsCount = 0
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
        userRequestedStop = false
        consecutiveSilentRounds = 0
        committedSegmentsCount = 0
        clearTimeout()
        clearPendingRetry()
        engine.setListener(null)
        engine.destroy()
        if (state !is VoiceState.Idle) {
            updateState(VoiceState.Idle)
        }
    }

    private fun shouldContinueAfterSegment(): Boolean =
        continuousMode && !userRequestedStop && timeoutScheduler != null

    private fun scheduleNextContinuousSegment() {
        // 維持 Listening 狀態（清空預覽字），讓頂部膠囊與紅點列保持穩定不閃退
        updateState(VoiceState.Listening(partialText = "", rmsDb = 0f))
        scheduleDelayedLaunch(continueDelayMs, keepListeningUi = true)
    }

    private fun scheduleDelayedLaunch(delayMs: Long, keepListeningUi: Boolean) {
        clearPendingRetry()
        val scheduler = timeoutScheduler ?: return
        cancelPendingRetry = scheduler.schedule(delayMs) {
            cancelPendingRetry = null
            if (destroyed || userRequestedStop) return@schedule
            if (state !is VoiceState.Starting && state !is VoiceState.Listening) return@schedule
            if (!canStartInput() || !hasRecordPermission()) {
                finishSilentlyToIdle()
                return@schedule
            }
            if (!engine.isAvailable()) {
                retriedCurrentAttempt = false
                emitErrorAndReset(ERROR_ENGINE_UNAVAILABLE, "此裝置未提供可用的語音辨識服務")
                return@schedule
            }
            launchEngineSession(keepListeningUi = keepListeningUi)
        }
    }

    private fun finishSilentlyToIdle() {
        activeSessionId = null
        lastPartialText = ""
        retriedCurrentAttempt = false
        userRequestedStop = false
        consecutiveSilentRounds = 0
        committedSegmentsCount = 0
        clearTimeout()
        clearPendingRetry()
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
        val currentState = state
        val partialBackup = lastPartialText
        activeSessionId = null
        lastPartialText = ""
        retriedCurrentAttempt = false
        clearTimeout()
        clearPendingRetry()
        engine.cancel(sessionId)

        // 若進入處理階段（或連續模式收尾）逾時前已取得即時辨識結果，優先上屏避免白講一場
        if ((currentState is VoiceState.Processing || currentState is VoiceState.Listening) &&
            partialBackup.isNotBlank()
        ) {
            if (canStartInput()) {
                committedSegmentsCount++
                consecutiveSilentRounds = 0
                onCommitText(partialBackup)
            }
            if (shouldContinueAfterSegment() && canStartInput()) {
                scheduleNextContinuousSegment()
            } else {
                finishSilentlyToIdle()
            }
            return
        }
        userRequestedStop = false
        consecutiveSilentRounds = 0
        committedSegmentsCount = 0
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
        const val DEFAULT_CONTINUE_DELAY_MS = 150L
        const val DEFAULT_MAX_SILENT_CONTINUES = 2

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
