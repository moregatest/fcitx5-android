/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Tianyin IME Contributors
 */
package org.fcitx.fcitx5.android.input.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceInputControllerTest {

    private class FakeVoiceEngine(
        var available: Boolean = true
    ) : VoiceEngine {
        var currentListener: VoiceEngineListener? = null
        var startCount = 0
        var lastLocale: String? = null
        var stopCount = 0
        var cancelCount = 0
        var destroyCount = 0

        override fun isAvailable(): Boolean = available

        override fun setListener(listener: VoiceEngineListener?) {
            this.currentListener = listener
        }

        override fun startListening(locale: String) {
            startCount++
            lastLocale = locale
        }

        override fun stopListening() {
            stopCount++
        }

        override fun cancel() {
            cancelCount++
        }

        override fun destroy() {
            destroyCount++
        }
    }

    @Test
    fun `權限不足時不啟動引擎且觸發 onPermissionRequired`() {
        val engine = FakeVoiceEngine(available = true)
        var permissionRequested = 0
        val controller = VoiceInputController(
            engine = engine,
            hasRecordPermission = { false },
            onPermissionRequired = { permissionRequested++ }
        )

        controller.toggle()

        assertEquals(1, permissionRequested)
        assertEquals(0, engine.startCount)
        assertEquals(VoiceState.Idle, controller.state)
    }

    @Test
    fun `正常語音輸入流程應完整流轉狀態並將最終結果直接上屏`() {
        val engine = FakeVoiceEngine(available = true)
        val states = mutableListOf<VoiceState>()
        val composingHistory = mutableListOf<String>()
        val committed = mutableListOf<String>()

        val controller = VoiceInputController(
            engine = engine,
            hasRecordPermission = { true },
            onStateChanged = { states.add(it) },
            onComposingText = { composingHistory.add(it) },
            onCommitText = { committed.add(it) }
        )

        controller.toggle()
        assertEquals(VoiceState.Starting, controller.state)
        assertEquals(1, engine.startCount)
        assertEquals("zh-TW", engine.lastLocale)

        engine.currentListener?.onReadyForSpeech()
        assertEquals(VoiceState.Listening(), controller.state)

        engine.currentListener?.onPartialResult("明天開會")
        assertEquals(VoiceState.Listening(partialText = "明天開會"), controller.state)
        assertEquals(listOf("明天開會"), composingHistory)

        engine.currentListener?.onFinalResult("明天開會討論進度")
        assertEquals(listOf("明天開會", ""), composingHistory)
        assertEquals(listOf("明天開會討論進度"), committed)
        assertEquals(VoiceState.Idle, controller.state)
        assertTrue(states.contains(VoiceState.Starting))
        assertTrue(states.any { it is VoiceState.Listening })
        assertEquals(VoiceState.Idle, states.last())
    }

    @Test
    fun `聆聽中再次點擊 toggle 應呼叫 stopListening 並進入 Processing`() {
        val engine = FakeVoiceEngine(available = true)
        val controller = VoiceInputController(
            engine = engine,
            hasRecordPermission = { true }
        )

        controller.toggle()
        engine.currentListener?.onReadyForSpeech()
        assertEquals(VoiceState.Listening(), controller.state)

        controller.toggle()
        assertEquals(1, engine.stopCount)
        assertEquals(VoiceState.Processing, controller.state)
    }

    @Test
    fun `引擎回報錯誤時應清空預編輯並安全歸位 Idle 且可再次啟動`() {
        val engine = FakeVoiceEngine(available = true)
        val composingHistory = mutableListOf<String>()
        val errors = mutableListOf<String>()

        val controller = VoiceInputController(
            engine = engine,
            hasRecordPermission = { true },
            onComposingText = { composingHistory.add(it) },
            onErrorNotice = { errors.add(it) }
        )

        controller.toggle()
        engine.currentListener?.onReadyForSpeech()
        engine.currentListener?.onPartialResult("測試中")
        engine.currentListener?.onError(7, "沒有聽清楚，請再說一次")

        assertEquals(listOf("測試中", ""), composingHistory)
        assertEquals(listOf("沒有聽清楚，請再說一次"), errors)
        assertEquals(VoiceState.Idle, controller.state)

        // 確認歸位後可再次正常啟動，不會卡死
        controller.toggle()
        assertEquals(VoiceState.Starting, controller.state)
        assertEquals(2, engine.startCount)
    }

    @Test
    fun `鍵盤收起時應強制取消進行中錄音並清空預編輯`() {
        val engine = FakeVoiceEngine(available = true)
        val composingHistory = mutableListOf<String>()

        val controller = VoiceInputController(
            engine = engine,
            hasRecordPermission = { true },
            onComposingText = { composingHistory.add(it) }
        )

        controller.toggle()
        engine.currentListener?.onReadyForSpeech()
        engine.currentListener?.onPartialResult("說到一半")

        controller.onKeyboardHidden()

        assertEquals(1, engine.cancelCount)
        assertEquals(listOf("說到一半", ""), composingHistory)
        assertEquals(VoiceState.Idle, controller.state)
    }

    @Test
    fun `語音辨識引擎不可用時應回報明確錯誤且不崩潰`() {
        val engine = FakeVoiceEngine(available = false)
        val errors = mutableListOf<String>()

        val controller = VoiceInputController(
            engine = engine,
            hasRecordPermission = { true },
            onErrorNotice = { errors.add(it) }
        )

        controller.toggle()

        assertEquals(0, engine.startCount)
        assertEquals(1, errors.size)
        assertTrue(errors.first().contains("語音辨識"))
        assertEquals(VoiceState.Idle, controller.state)
    }
}
