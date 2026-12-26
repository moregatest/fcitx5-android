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
 */
class AndroidSpeechVoiceEngine(
    context: Context
) : VoiceEngine {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null

    @Volatile
    private var listener: VoiceEngineListener? = null

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            Log.i(TAG, "onReadyForSpeech")
            listener?.onReadyForSpeech()
        }

        override fun onBeginningOfSpeech() {
            Log.i(TAG, "onBeginningOfSpeech")
        }

        override fun onRmsChanged(rmsdB: Float) {
            listener?.onRmsChanged(rmsdB)
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            Log.i(TAG, "onEndOfSpeech")
            listener?.onEndOfSpeech()
        }

        override fun onError(error: Int) {
            val message = mapErrorMessage(error)
            Log.w(TAG, "onError: code=$error ($message)")
            listener?.onError(error, message)
        }

        override fun onResults(results: Bundle?) {
            val text = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                .orEmpty()
            Log.i(TAG, "onResults: length=${text.length}")
            listener?.onFinalResult(text)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                .orEmpty()
            if (text.isNotEmpty()) {
                listener?.onPartialResult(text)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    override fun isAvailable(): Boolean {
        return SpeechRecognizer.isRecognitionAvailable(appContext)
    }

    override fun setListener(listener: VoiceEngineListener?) {
        this.listener = listener
    }

    override fun startListening(locale: String) {
        runOnMain {
            try {
                val sr = ensureRecognizer()
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, locale)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                Log.i(TAG, "startListening: locale=$locale")
                sr.startListening(intent)
            } catch (e: Exception) {
                Log.w(TAG, "startListening failed: ${e.javaClass.simpleName}: ${e.message}")
                listener?.onError(SpeechRecognizer.ERROR_CLIENT, "無法啟動語音辨識服務")
            }
        }
    }

    override fun stopListening() {
        runOnMain {
            Log.i(TAG, "stopListening")
            try {
                recognizer?.stopListening()
            } catch (e: Exception) {
                Log.w(TAG, "stopListening failed: ${e.javaClass.simpleName}")
            }
        }
    }

    override fun cancel() {
        runOnMain {
            Log.i(TAG, "cancel")
            try {
                recognizer?.cancel()
            } catch (e: Exception) {
                Log.w(TAG, "cancel failed: ${e.javaClass.simpleName}")
            }
        }
    }

    override fun destroy() {
        runOnMain {
            Log.i(TAG, "destroy")
            try {
                recognizer?.setRecognitionListener(null)
                recognizer?.destroy()
            } catch (e: Exception) {
                Log.w(TAG, "destroy failed: ${e.javaClass.simpleName}")
            } finally {
                recognizer = null
            }
        }
    }

    private fun ensureRecognizer(): SpeechRecognizer {
        return recognizer ?: SpeechRecognizer.createSpeechRecognizer(appContext).also {
            it.setRecognitionListener(recognitionListener)
            recognizer = it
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
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "不支援目前的語音辨識語言"
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "目前的語音辨識語言暫時無法使用"
            else -> "語音辨識失敗（錯誤碼 $error）"
        }
    }
}
