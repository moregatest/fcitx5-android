/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Tianyin IME Contributors
 */
package org.fcitx.fcitx5.android.input.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.concurrent.CopyOnWriteArraySet

/**
 * 串接權限檢查、逾時排程、AndroidSpeechVoiceEngine 與 VoiceInputController 的語音輸入管理器
 */
class VoiceInputManager(
    context: Context,
    private val canStartInput: () -> Boolean,
    private val hasActiveComposing: () -> Boolean,
    private val onCommitText: (String) -> Unit,
    private val onPermissionRequired: () -> Unit,
    private val onErrorNotice: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val stateListeners = CopyOnWriteArraySet<(VoiceState) -> Unit>()

    private val engine: VoiceEngine = AndroidSpeechVoiceEngine(appContext)

    private val timeoutScheduler = VoiceTimeoutScheduler { delayMs, task ->
        val runnable = Runnable { task() }
        mainHandler.postDelayed(runnable, delayMs)
        val cancelAction: () -> Unit = { mainHandler.removeCallbacks(runnable) }
        cancelAction
    }

    private val controller: VoiceInputController = VoiceInputController(
        engine = engine,
        hasRecordPermission = {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        },
        canStartInput = canStartInput,
        hasActiveComposing = hasActiveComposing,
        timeoutScheduler = timeoutScheduler,
        continuousMode = true,
        onStateChanged = { newState ->
            Log.i(TAG, "state -> ${newState::class.simpleName}")
            notifyStateListeners(newState)
        },
        onCommitText = { text ->
            runOnMain { onCommitText(text) }
        },
        onPermissionRequired = {
            Log.w(TAG, "RECORD_AUDIO permission required")
            runOnMain { onPermissionRequired() }
        },
        onErrorNotice = { message ->
            Log.w(TAG, "error notice: $message")
            runOnMain { onErrorNotice(message) }
        }
    )

    val state: VoiceState
        get() = controller.state

    fun addStateListener(listener: (VoiceState) -> Unit) {
        stateListeners.add(listener)
        runOnMain { listener(controller.state) }
    }

    fun removeStateListener(listener: (VoiceState) -> Unit) {
        stateListeners.remove(listener)
    }

    fun toggle() {
        runOnMain { controller.toggle() }
    }

    fun stopListening() {
        runOnMain { controller.stopListening() }
    }

    fun cancelActiveSession() {
        runOnMain { controller.cancelActiveSession() }
    }

    fun onKeyboardHidden() {
        runOnMain { controller.onKeyboardHidden() }
    }

    fun destroy() {
        stateListeners.clear()
        runOnMain { controller.destroy() }
    }

    private fun notifyStateListeners(newState: VoiceState) {
        runOnMain {
            stateListeners.forEach { it(newState) }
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
    }
}
