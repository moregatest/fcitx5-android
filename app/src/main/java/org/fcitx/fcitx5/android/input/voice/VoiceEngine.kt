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
 * 語音辨識引擎回呼介面（與 Android 框架解耦，方便抽換離線引擎）
 */
interface VoiceEngineListener {
    fun onReadyForSpeech()
    fun onRmsChanged(rmsDb: Float)
    fun onPartialResult(text: String)
    fun onFinalResult(text: String)
    fun onError(code: Int, message: String)
    fun onEndOfSpeech()
}

/**
 * 語音辨識引擎抽象介面（Day 2 為系統 SpeechRecognizer，Day 3 可抽換 SherpaOnnxVoiceEngine）
 */
interface VoiceEngine {
    fun isAvailable(): Boolean
    fun setListener(listener: VoiceEngineListener?)
    fun startListening(locale: String = "zh-TW")
    fun stopListening()
    fun cancel()
    fun destroy()
}
