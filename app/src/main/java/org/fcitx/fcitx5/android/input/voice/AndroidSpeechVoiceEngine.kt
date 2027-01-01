/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Tianyin IME Contributors
 */
package org.fcitx.fcitx5.android.input.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log

/**
 * 基於 Android 系統 SpeechRecognizer 的內嵌語音辨識引擎實作
 * 每輪建立專屬 RecognitionListener 並於取消／錯誤後淘汰舊實例，徹底杜絕跨輪回呼汙染。
 */
class AndroidSpeechVoiceEngine(
    context: Context
) : VoiceEngine {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var currentSessionId: Long? = null

    @Volatile
    private var listener: VoiceEngineListener? = null

    override fun isAvailable(): Boolean {
        return SpeechRecognizer.isRecognitionAvailable(appContext)
    }

    override fun setListener(listener: VoiceEngineListener?) {
        this.listener = listener
    }

    override fun startListening(sessionId: Long, locale: String) {
        runOnMain {
            // 每輪重新建立辨識器與專屬監聽器，避免系統服務把舊排隊事件送進新輪次
            releaseRecognizerLocked()
            currentSessionId = sessionId
            try {
                val sr = SpeechRecognizer.createSpeechRecognizer(appContext)
                sr.setRecognitionListener(createSessionListener(sessionId))
                recognizer = sr
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, locale)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 5000L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 4000L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
                }
                Log.i(TAG, "startListening: session=$sessionId locale=$locale")
                sr.startListening(intent)
            } catch (e: Exception) {
                Log.w(TAG, "startListening failed: session=$sessionId ${e.javaClass.simpleName}: ${e.message}")
                releaseRecognizerLocked()
                if (currentSessionId == sessionId) {
                    currentSessionId = null
                    listener?.onError(sessionId, SpeechRecognizer.ERROR_CLIENT, "無法啟動語音辨識服務")
                }
            }
        }
    }

    override fun stopListening(sessionId: Long) {
        runOnMain {
            if (currentSessionId != sessionId) return@runOnMain
            Log.i(TAG, "stopListening: session=$sessionId")
            try {
                recognizer?.stopListening()
            } catch (e: Exception) {
                Log.w(TAG, "stopListening failed: session=$sessionId ${e.javaClass.simpleName}")
                releaseRecognizerLocked()
                currentSessionId = null
                listener?.onError(sessionId, SpeechRecognizer.ERROR_CLIENT, "停止語音辨識失敗，請重試")
            }
        }
    }

    override fun cancel(sessionId: Long) {
        runOnMain {
            if (currentSessionId == sessionId) {
                currentSessionId = null
            }
            Log.i(TAG, "cancel: session=$sessionId")
            releaseRecognizerLocked()
        }
    }

    override fun destroy() {
        runOnMain {
            Log.i(TAG, "destroy")
            currentSessionId = null
            releaseRecognizerLocked()
        }
    }

    private fun createSessionListener(sessionId: Long): RecognitionListener =
        object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (currentSessionId != sessionId) return
                Log.i(TAG, "onReadyForSpeech: session=$sessionId")
                listener?.onReadyForSpeech(sessionId)
            }

            override fun onBeginningOfSpeech() {
                if (currentSessionId != sessionId) return
                Log.i(TAG, "onBeginningOfSpeech: session=$sessionId")
            }

            override fun onRmsChanged(rmsdB: Float) {
                if (currentSessionId != sessionId) return
                listener?.onRmsChanged(sessionId, rmsdB)
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                if (currentSessionId != sessionId) return
                Log.i(TAG, "onEndOfSpeech: session=$sessionId")
                listener?.onEndOfSpeech(sessionId)
            }

            override fun onError(error: Int) {
                if (currentSessionId != sessionId) return
                currentSessionId = null
                val message = mapErrorMessage(error)
                Log.w(TAG, "onError: session=$sessionId code=$error ($message)")
                // 錯誤後立即淘汰舊實例，避免下次重用殘留排隊要求
                releaseRecognizerLocked()
                listener?.onError(sessionId, error, message)
            }

            override fun onResults(results: Bundle?) {
                if (currentSessionId != sessionId) return
                currentSessionId = null
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                Log.i(TAG, "onResults: session=$sessionId length=${text.length}")
                // 收到最終結果後立即釋放舊實例，避免遠端 Binder 閒置斷線導致下一輪偶發失敗
                releaseRecognizerLocked()
                listener?.onFinalResult(sessionId, text)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (currentSessionId != sessionId) return
                val text = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                if (text.isNotEmpty()) {
                    listener?.onPartialResult(sessionId, text)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        }

    private fun releaseRecognizerLocked() {
        val sr = recognizer ?: return
        recognizer = null
        try {
            sr.setRecognitionListener(null)
            sr.cancel()
            sr.destroy()
        } catch (e: Exception) {
            Log.w(TAG, "releaseRecognizer failed: ${e.javaClass.simpleName}")
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    companion object {
        private const val TAG = "VoiceInput"

        fun mapErrorMessage(error: Int): String = when (error) {
            SpeechRecognizer.ERROR_AUDIO -> "麥克風錄音發生錯誤"
            SpeechRecognizer.ERROR_CLIENT -> "語音辨識用戶端錯誤"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "缺少麥克風錄音權限"
            SpeechRecognizer.ERROR_NETWORK -> "網路連線錯誤，無法完成語音辨識"
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "語音辨識網路逾時"
            SpeechRecognizer.ERROR_NO_MATCH -> "沒有聽清楚，請再說一次"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "語音辨識服務忙碌中，請稍候再試"
            SpeechRecognizer.ERROR_SERVER -> "語音辨識伺服器錯誤"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "未偵測到語音輸入"
            SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> "語音辨識請求過於頻繁，請稍候再試"
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> "語音辨識服務連線中斷，請再試一次"
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "不支援目前的語音辨識語言"
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "目前的語音辨識語言暫時無法使用"
            SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT -> "無法檢查語音辨識支援狀態"
            SpeechRecognizer.ERROR_CANNOT_LISTEN_TO_DOWNLOAD_EVENTS -> "無法監聽語音模型下載狀態"
            else -> "語音辨識失敗（錯誤碼 $error）"
        }
    }
}
