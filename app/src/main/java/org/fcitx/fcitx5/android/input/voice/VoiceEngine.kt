/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Tianyin IME Contributors
 */
package org.fcitx.fcitx5.android.input.voice

/**
 * 語音輸入狀態機狀態定義
 */
sealed class VoiceState {
    /** 待機中 */
    data object Idle : VoiceState()

    /** 啟動辨識服務中 */
    data object Starting : VoiceState()

    /** 正在收音與即時辨識 */
    data class Listening(
        val partialText: String = "",
        val rmsDb: Float = 0f
    ) : VoiceState()

    /** 已結束收音，等待最終辨識結果 */
    data object Processing : VoiceState()

    /** 辨識過程發生錯誤 */
    data class Error(
        val code: Int,
        val message: String
    ) : VoiceState()
}

/**
 * 語音辨識引擎回呼介面（一律攜帶 sessionId 供輪次隔離）
 */
interface VoiceEngineListener {
    fun onReadyForSpeech(sessionId: Long)
    fun onRmsChanged(sessionId: Long, rmsDb: Float)
    fun onPartialResult(sessionId: Long, text: String)
    fun onFinalResult(sessionId: Long, text: String)
    fun onError(sessionId: Long, code: Int, message: String)
    fun onEndOfSpeech(sessionId: Long)
}

/**
 * 語音辨識引擎抽象介面（Day 2 為系統 SpeechRecognizer，Day 3 可抽換 SherpaOnnxVoiceEngine）
 */
interface VoiceEngine {
    fun isAvailable(): Boolean
    fun setListener(listener: VoiceEngineListener?)
    fun startListening(sessionId: Long, locale: String = "zh-TW")
    fun stopListening(sessionId: Long)
    fun cancel(sessionId: Long)
    fun destroy()
}

/**
 * 可取消的逾時排程器抽象介面（供純 Kotlin 狀態機與單元測試注入）
 */
fun interface VoiceTimeoutScheduler {
    fun schedule(delayMs: Long, task: () -> Unit): () -> Unit
}
