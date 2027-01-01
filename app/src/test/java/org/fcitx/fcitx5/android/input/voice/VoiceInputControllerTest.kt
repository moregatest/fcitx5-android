/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Tianyin IME Contributors
 */
package org.fcitx.fcitx5.android.input.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceInputControllerTest {

    private class FakeVoiceEngine(
        var available: Boolean = true
    ) : VoiceEngine {
        var currentListener: VoiceEngineListener? = null
        val startedSessions = mutableListOf<Long>()
        val stoppedSessions = mutableListOf<Long>()
        val cancelledSessions = mutableListOf<Long>()
        var lastLocale: String? = null
        var destroyCount = 0

        override fun isAvailable(): Boolean = available

        override fun setListener(listener: VoiceEngineListener?) {
            this.currentListener = listener
        }

        override fun startListening(sessionId: Long, locale: String) {
            startedSessions.add(sessionId)
            lastLocale = locale
        }

        override fun stopListening(sessionId: Long) {
            stoppedSessions.add(sessionId)
        }

        override fun cancel(sessionId: Long) {
            cancelledSessions.add(sessionId)
        }

        override fun destroy() {
            destroyCount++
        }
    }

    private class FakeTimeoutScheduler : VoiceTimeoutScheduler {
        private var pendingTask: (() -> Unit)? = null
        var scheduledCount = 0
        var cancelledCount = 0

        override fun schedule(delayMs: Long, task: () -> Unit): () -> Unit {
            scheduledCount++
            pendingTask = task
            return {
                if (pendingTask === task) {
                    pendingTask = null
                    cancelledCount++
                }
            }
        }

        fun firePending() {
            val task = pendingTask ?: return
            pendingTask = null
            task()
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
        assertTrue(engine.startedSessions.isEmpty())
        assertEquals(VoiceState.Idle, controller.state)
    }

    @Test
    fun `正常語音輸入流程應完整流轉狀態並將最終結果直接上屏`() {
        val engine = FakeVoiceEngine(available = true)
        val states = mutableListOf<VoiceState>()
        val committed = mutableListOf<String>()

        val controller = VoiceInputController(
            engine = engine,
            hasRecordPermission = { true },
            onStateChanged = { states.add(it) },
            onCommitText = { committed.add(it) }
        )

        controller.toggle()
        val sid = engine.startedSessions.single()
        assertEquals(VoiceState.Starting, controller.state)
        assertEquals("zh-TW", engine.lastLocale)

        engine.currentListener?.onReadyForSpeech(sid)
        assertEquals(VoiceState.Listening(), controller.state)

        engine.currentListener?.onPartialResult(sid, "明天開會")
        assertEquals(VoiceState.Listening(partialText = "明天開會"), controller.state)

        engine.currentListener?.onEndOfSpeech(sid)
        assertEquals(VoiceState.Processing, controller.state)

        engine.currentListener?.onFinalResult(sid, "明天開會討論進度")
        assertEquals(listOf("明天開會討論進度"), committed)
        assertEquals(VoiceState.Idle, controller.state)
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
        val sid = engine.startedSessions.single()
        engine.currentListener?.onReadyForSpeech(sid)
        assertEquals(VoiceState.Listening(), controller.state)

        controller.toggle()
        assertEquals(listOf(sid), engine.stoppedSessions)
        assertEquals(VoiceState.Processing, controller.state)
    }

    @Test
    fun `取消第一輪後收到第一輪遲到 onFinalResult 必須丟棄不上屏`() {
        val engine = FakeVoiceEngine(available = true)
        val committed = mutableListOf<String>()
        val controller = VoiceInputController(
            engine = engine,
            hasRecordPermission = { true },
            onCommitText = { committed.add(it) }
        )

        controller.toggle()
        val sid1 = engine.startedSessions.single()
        engine.currentListener?.onReadyForSpeech(sid1)
        engine.currentListener?.onPartialResult(sid1, "第一輪預覽")

        controller.onKeyboardHidden()
        assertEquals(listOf(sid1), engine.cancelledSessions)
        assertEquals(VoiceState.Idle, controller.state)

        // 模擬系統服務延遲投遞第一輪結果
        engine.currentListener?.onFinalResult(sid1, "第一輪遲到結果")
        assertTrue(committed.isEmpty())
        assertEquals(VoiceState.Idle, controller.state)
    }

    @Test
    fun `取消第一輪並啟動第二輪後收到第一輪遲到結果與錯誤不可干擾第二輪`() {
        val engine = FakeVoiceEngine(available = true)
        val committed = mutableListOf<String>()
        val errors = mutableListOf<String>()
        val controller = VoiceInputController(
            engine = engine,
            hasRecordPermission = { true },
            onCommitText = { committed.add(it) },
            onErrorNotice = { errors.add(it) }
        )

        controller.toggle()
        val sid1 = engine.startedSessions[0]
        controller.cancelActiveSession()

        controller.toggle()
        val sid2 = engine.startedSessions[1]
        engine.currentListener?.onReadyForSpeech(sid2)
        engine.currentListener?.onPartialResult(sid2, "第二輪進行中")

        // 投遞第一輪殘留結果與錯誤
        engine.currentListener?.onFinalResult(sid1, "第一輪殘留")
        engine.currentListener?.onError(sid1, 7, "第一輪殘留錯誤")

        assertTrue(committed.isEmpty())
        assertTrue(errors.isEmpty())
        assertEquals(VoiceState.Listening(partialText = "第二輪進行中"), controller.state)

        // 第二輪最終結果正常上屏
        engine.currentListener?.onFinalResult(sid2, "第二輪正式結果")
        assertEquals(listOf("第二輪正式結果"), committed)
        assertEquals(VoiceState.Idle, controller.state)
    }

    @Test
    fun `同一輪重複收到兩次 onFinalResult 只可上屏一次`() {
        val engine = FakeVoiceEngine(available = true)
        val committed = mutableListOf<String>()
        val controller = VoiceInputController(
            engine = engine,
            hasRecordPermission = { true },
            onCommitText = { committed.add(it) }
        )

        controller.toggle()
        val sid = engine.startedSessions.single()
        engine.currentListener?.onFinalResult(sid, "天音測試")
        engine.currentListener?.onFinalResult(sid, "天音測試")

        assertEquals(listOf("天音測試"), committed)
        assertEquals(VoiceState.Idle, controller.state)
    }

    @Test
    fun `空白最終結果不應呼叫 commitText 且安全歸位 Idle`() {
        val engine = FakeVoiceEngine(available = true)
        val committed = mutableListOf<String>()
        val controller = VoiceInputController(
            engine = engine,
            hasRecordPermission = { true },
            onCommitText = { committed.add(it) }
        )

        controller.toggle()
        val sid = engine.startedSessions.single()
        engine.currentListener?.onReadyForSpeech(sid)
        engine.currentListener?.onPartialResult(sid, "雜訊")
        engine.currentListener?.onFinalResult(sid, "   ")

        assertTrue(committed.isEmpty())
        assertEquals(VoiceState.Idle, controller.state)
    }

    @Test
    fun `啟動逾時與處理逾時應取消引擎並安全歸位 Idle`() {
        val engine = FakeVoiceEngine(available = true)
        val scheduler = FakeTimeoutScheduler()
        val errors = mutableListOf<String>()
        val controller = VoiceInputController(
            engine = engine,
            hasRecordPermission = { true },
            timeoutScheduler = scheduler,
            onErrorNotice = { errors.add(it) }
        )

        // 1. 啟動期逾時
        controller.toggle()
        val sid1 = engine.startedSessions[0]
        scheduler.firePending()
        assertEquals(listOf(sid1), engine.cancelledSessions)
        assertEquals(VoiceState.Idle, controller.state)
        assertEquals(1, errors.size)

        // 2. 處理期逾時
        controller.toggle()
        val sid2 = engine.startedSessions[1]
        engine.currentListener?.onReadyForSpeech(sid2)
        engine.currentListener?.onEndOfSpeech(sid2)
        assertEquals(VoiceState.Processing, controller.state)
        scheduler.firePending()
        assertEquals(listOf(sid1, sid2), engine.cancelledSessions)
        assertEquals(VoiceState.Idle, controller.state)
        assertEquals(2, errors.size)
    }

    @Test
    fun `銷毀後收到遲到回呼必須丟棄且不崩潰`() {
        val engine = FakeVoiceEngine(available = true)
        val committed = mutableListOf<String>()
        val errors = mutableListOf<String>()
        val controller = VoiceInputController(
            engine = engine,
            hasRecordPermission = { true },
            onCommitText = { committed.add(it) },
            onErrorNotice = { errors.add(it) }
        )

        controller.toggle()
        val sid = engine.startedSessions.single()
        controller.destroy()

        assertEquals(1, engine.destroyCount)
        assertEquals(null, engine.currentListener)
        controller.onFinalResult(sid, "銷毀後結果")
        controller.onError(sid, 5, "銷毀後錯誤")
        controller.toggle()

        assertTrue(committed.isEmpty())
        assertTrue(errors.isEmpty())
        assertEquals(1, engine.startedSessions.size)
        assertEquals(VoiceState.Idle, controller.state)
    }

    @Test
    fun `有未完成注音組字時啟動語音應提示而不啟動引擎`() {
        val engine = FakeVoiceEngine(available = true)
        val errors = mutableListOf<String>()
        val controller = VoiceInputController(
            engine = engine,
            hasRecordPermission = { true },
            hasActiveComposing = { true },
            onErrorNotice = { errors.add(it) }
        )

        controller.toggle()

        assertTrue(engine.startedSessions.isEmpty())
        assertEquals(1, errors.size)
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

        assertTrue(engine.startedSessions.isEmpty())
        assertEquals(1, errors.size)
        assertTrue(errors.first().contains("語音辨識"))
        assertEquals(VoiceState.Idle, controller.state)
    }

    @Test
    fun `密碼欄保護邏輯應完整辨識一般網頁可見與數字密碼`() {
        val textNormal = VoiceInputGuard.TYPE_CLASS_TEXT
        val textPassword = VoiceInputGuard.TYPE_CLASS_TEXT or VoiceInputGuard.TYPE_TEXT_VARIATION_PASSWORD
        val webPassword = VoiceInputGuard.TYPE_CLASS_TEXT or VoiceInputGuard.TYPE_TEXT_VARIATION_WEB_PASSWORD
        val visiblePassword = VoiceInputGuard.TYPE_CLASS_TEXT or VoiceInputGuard.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        val numberPassword = VoiceInputGuard.TYPE_CLASS_NUMBER or VoiceInputGuard.TYPE_NUMBER_VARIATION_PASSWORD
        val numberNormal = VoiceInputGuard.TYPE_CLASS_NUMBER

        assertFalse(VoiceInputGuard.isPasswordInputType(textNormal))
        assertFalse(VoiceInputGuard.isPasswordInputType(numberNormal))
        assertTrue(VoiceInputGuard.isPasswordInputType(textPassword))
        assertTrue(VoiceInputGuard.isPasswordInputType(webPassword))
        assertTrue(VoiceInputGuard.isPasswordInputType(visiblePassword))
        assertTrue(VoiceInputGuard.isPasswordInputType(numberPassword))
        assertTrue(VoiceInputGuard.isPasswordInputType(textNormal, isCapabilityPassword = true))
    }

    @Test
    fun `啟動期遇到暫態系統錯誤應自動退避重試一次且不彈失敗提示`() {
        val engine = FakeVoiceEngine(available = true)
        val scheduler = FakeTimeoutScheduler()
        val committed = mutableListOf<String>()
        val errors = mutableListOf<String>()
        val controller = VoiceInputController(
            engine = engine,
            hasRecordPermission = { true },
            timeoutScheduler = scheduler,
            onCommitText = { committed.add(it) },
            onErrorNotice = { errors.add(it) }
        )

        controller.toggle()
        val sid1 = engine.startedSessions.single()
        assertEquals(VoiceState.Starting, controller.state)

        // 模擬系統服務剛從背景斷線（ERROR_SERVER_DISCONNECTED = 11）
        engine.currentListener?.onError(sid1, VoiceInputController.ERROR_SERVER_DISCONNECTED, "服務斷線")

        // 應停留在 Starting 等候重試，不回報失敗，並已取消舊輪次
        assertEquals(VoiceState.Starting, controller.state)
        assertTrue(errors.isEmpty())
        assertEquals(listOf(sid1), engine.cancelledSessions)
        assertEquals(1, engine.startedSessions.size)

        // 250ms 退避到期：自動以新 sessionId 重試並成功上屏
        scheduler.firePending()
        assertEquals(2, engine.startedSessions.size)
        val sid2 = engine.startedSessions[1]
        engine.currentListener?.onReadyForSpeech(sid2)
        engine.currentListener?.onFinalResult(sid2, "重試成功上屏")

        assertEquals(listOf("重試成功上屏"), committed)
        assertTrue(errors.isEmpty())
        assertEquals(VoiceState.Idle, controller.state)
    }

    @Test
    fun `啟動期重試一次後若仍失敗才回報錯誤，且重試等待期取消不可再啟動引擎`() {
        val engine = FakeVoiceEngine(available = true)
        val scheduler = FakeTimeoutScheduler()
        val errors = mutableListOf<String>()
        val controller = VoiceInputController(
            engine = engine,
            hasRecordPermission = { true },
            timeoutScheduler = scheduler,
            onErrorNotice = { errors.add(it) }
        )

        // 情況 A：重試一次後仍遇到 ERROR_RECOGNIZER_BUSY -> 回報錯誤並歸位 Idle
        controller.toggle()
        val sid1 = engine.startedSessions[0]
        engine.currentListener?.onError(sid1, VoiceInputController.ERROR_RECOGNIZER_BUSY, "忙碌")
        scheduler.firePending()
        val sid2 = engine.startedSessions[1]
        engine.currentListener?.onError(sid2, VoiceInputController.ERROR_RECOGNIZER_BUSY, "忙碌")

        assertEquals(1, errors.size)
        assertEquals(VoiceState.Idle, controller.state)

        // 情況 B：進入退避等待期時使用者主動取消 -> 絕不可在到期後偷偷啟動
        controller.toggle()
        val sid3 = engine.startedSessions[2]
        engine.currentListener?.onError(sid3, VoiceInputController.ERROR_CLIENT, "用戶端錯誤")
        assertEquals(VoiceState.Starting, controller.state)

        controller.cancelActiveSession()
        assertEquals(VoiceState.Idle, controller.state)
        scheduler.firePending()
        assertEquals(3, engine.startedSessions.size)
    }

    @Test
    fun `已有部分辨識文字時收尾遇無匹配或處理逾時應救援上屏且不報失敗`() {
        val engine = FakeVoiceEngine(available = true)
        val scheduler = FakeTimeoutScheduler()
        val committed = mutableListOf<String>()
        val errors = mutableListOf<String>()
        val controller = VoiceInputController(
            engine = engine,
            hasRecordPermission = { true },
            timeoutScheduler = scheduler,
            onCommitText = { committed.add(it) },
            onErrorNotice = { errors.add(it) }
        )

        // 情境 A：收音中已有部分文字，按停止後系統卻回 ERROR_NO_MATCH -> 救援上屏
        controller.toggle()
        val sid1 = engine.startedSessions[0]
        engine.currentListener?.onReadyForSpeech(sid1)
        engine.currentListener?.onPartialResult(sid1, "今天天氣不錯")
        controller.stopListening()
        engine.currentListener?.onError(sid1, VoiceInputController.ERROR_NO_MATCH, "沒有聽清楚")

        assertEquals(listOf("今天天氣不錯"), committed)
        assertTrue(errors.isEmpty())
        assertEquals(VoiceState.Idle, controller.state)

        // 情境 B：收音中已有部分文字，進入 Processing 後處理逾時 -> 救援上屏
        controller.toggle()
        val sid2 = engine.startedSessions[1]
        engine.currentListener?.onReadyForSpeech(sid2)
        engine.currentListener?.onPartialResult(sid2, "明天開會見")
        engine.currentListener?.onEndOfSpeech(sid2)
        scheduler.firePending()

        assertEquals(listOf("今天天氣不錯", "明天開會見"), committed)
        assertTrue(errors.isEmpty())
        assertEquals(VoiceState.Idle, controller.state)

        // 情境 C：使用者主動取消，即使有部分文字也絕不可上屏
        controller.toggle()
        val sid3 = engine.startedSessions[2]
        engine.currentListener?.onReadyForSpeech(sid3)
        engine.currentListener?.onPartialResult(sid3, "不要送出這句")
        controller.cancelActiveSession()

        assertEquals(2, committed.size)
        assertEquals(VoiceState.Idle, controller.state)
    }

    @Test
    fun `即時更新膠囊派發器應正確映射狀態短字並依時間節流更新動態音波幀`() {
        val shown = mutableListOf<VoiceLiveUpdateSpec>()
        var dismissCount = 0
        var nowMs = 1_000L
        val dispatcher = VoiceLiveUpdateDispatcher(
            onShowOrUpdate = { shown.add(it) },
            onDismiss = { dismissCount++ },
            clockMs = { nowMs },
            waveThrottleMs = 260L
        )

        // 1. 初始 Idle 不應觸發多餘撤銷
        dispatcher.onVoiceStateChanged(VoiceState.Idle)
        assertTrue(shown.isEmpty())
        assertEquals(0, dismissCount)

        // 2. 啟動 -> 聆聽（狀態改變應 0ms 立即派發）
        dispatcher.onVoiceStateChanged(VoiceState.Starting)
        nowMs += 50L
        dispatcher.onVoiceStateChanged(VoiceState.Listening(partialText = "", rmsDb = -1.0f))
        assertEquals(2, shown.size)
        assertEquals("啟動中", shown[0].shortCriticalText)
        assertEquals("聆聽中", shown[1].shortCriticalText)
        assertEquals(0, shown[1].waveFrame)
        assertTrue(shown[1].showStopAction)

        // 3. 短於 260ms 內的高頻音量變動應被節流不狂刷通知
        nowMs += 100L
        dispatcher.onVoiceStateChanged(VoiceState.Listening(partialText = "", rmsDb = 5.5f))
        nowMs += 100L
        dispatcher.onVoiceStateChanged(VoiceState.Listening(partialText = "", rmsDb = 9.2f))
        assertEquals(2, shown.size)

        // 4. 超過 260ms 門檻 -> 依高音量躍升至高振幅音波幀（4 或 5）
        nowMs += 100L
        dispatcher.onVoiceStateChanged(VoiceState.Listening(partialText = "", rmsDb = 9.2f))
        assertEquals(3, shown.size)
        assertTrue("高音量應映射到高振幅音波幀 4 或 5", shown[2].waveFrame in 4..5)

        // 5. 再過 260ms 同等高音量 -> 相位交替切換波峰（4 <-> 5）形成流動波浪感
        nowMs += 300L
        dispatcher.onVoiceStateChanged(VoiceState.Listening(partialText = "", rmsDb = 9.2f))
        assertEquals(4, shown.size)
        assertTrue(shown[3].waveFrame in 4..5)
        assertTrue("持續說話應在雙相位波峰間交替波動", shown[3].waveFrame != shown[2].waveFrame)

        // 6. 即時辨識文字變化 -> 不受音波節流影響，0ms 立刻更新通知內文
        nowMs += 30L
        dispatcher.onVoiceStateChanged(VoiceState.Listening(partialText = "測試語音膠囊", rmsDb = 4.0f))
        assertEquals(5, shown.size)
        assertEquals("聆聽中", shown[4].shortCriticalText)
        assertEquals("測試語音膠囊", shown[4].contentText)

        // 7. 進入辨識中 -> 切換為「辨識中」且隱藏停止鈕
        nowMs += 30L
        dispatcher.onVoiceStateChanged(VoiceState.Processing)
        assertEquals(6, shown.size)
        assertEquals("辨識中", shown[5].shortCriticalText)
        assertFalse(shown[5].showStopAction)

        // 8. 歸位 Idle -> 立即撤銷膠囊與前景服務；重複 Idle 不重複撤銷
        dispatcher.onVoiceStateChanged(VoiceState.Idle)
        dispatcher.onVoiceStateChanged(VoiceState.Idle)
        assertEquals(1, dismissCount)
    }

    @Test
    fun `連續聽寫模式應於單句上屏後維持聆聽並自動續錄直到主動按停止`() {
        val engine = FakeVoiceEngine(available = true)
        val scheduler = FakeTimeoutScheduler()
        val committed = mutableListOf<String>()
        val errors = mutableListOf<String>()
        val controller = VoiceInputController(
            engine = engine,
            hasRecordPermission = { true },
            timeoutScheduler = scheduler,
            continuousMode = true,
            onCommitText = { committed.add(it) },
            onErrorNotice = { errors.add(it) }
        )

        // 第一句：系統自動端點偵測送出結果 -> 上屏後維持 Listening 並排程續錄
        controller.toggle()
        val sid1 = engine.startedSessions[0]
        engine.currentListener?.onReadyForSpeech(sid1)
        engine.currentListener?.onPartialResult(sid1, "第一句話")
        engine.currentListener?.onEndOfSpeech(sid1)
        engine.currentListener?.onFinalResult(sid1, "第一句話")

        assertEquals(listOf("第一句話"), committed)
        assertEquals(VoiceState.Listening(), controller.state)
        assertTrue(errors.isEmpty())

        // 150ms 續錄啟動第二句
        scheduler.firePending()
        assertEquals(2, engine.startedSessions.size)
        val sid2 = engine.startedSessions[1]
        engine.currentListener?.onReadyForSpeech(sid2)
        engine.currentListener?.onPartialResult(sid2, "接著講第二句")

        // 使用者主動點擊停止 -> 收完第二句後應歸位 Idle 不再續錄
        controller.stopListening()
        assertEquals(VoiceState.Processing, controller.state)
        assertEquals(listOf(sid2), engine.stoppedSessions)

        engine.currentListener?.onFinalResult(sid2, "接著講第二句")
        assertEquals(listOf("第一句話", "接著講第二句"), committed)
        assertEquals(VoiceState.Idle, controller.state)
        scheduler.firePending()
        assertEquals(2, engine.startedSessions.size)
    }

    @Test
    fun `連續聽寫換氣停頓遇無匹配應靜默續接，連續多次無聲後優雅收起省電`() {
        val engine = FakeVoiceEngine(available = true)
        val scheduler = FakeTimeoutScheduler()
        val committed = mutableListOf<String>()
        val errors = mutableListOf<String>()
        val controller = VoiceInputController(
            engine = engine,
            hasRecordPermission = { true },
            timeoutScheduler = scheduler,
            continuousMode = true,
            maxSilentContinues = 2,
            onCommitText = { committed.add(it) },
            onErrorNotice = { errors.add(it) }
        )

        // 先講完一句成功上屏
        controller.toggle()
        val sid1 = engine.startedSessions[0]
        engine.currentListener?.onReadyForSpeech(sid1)
        engine.currentListener?.onFinalResult(sid1, "前半段")
        scheduler.firePending()

        // 換氣停頓第 1 次無匹配 -> 靜默續接，不彈錯誤
        val sid2 = engine.startedSessions[1]
        engine.currentListener?.onReadyForSpeech(sid2)
        engine.currentListener?.onError(sid2, VoiceInputController.ERROR_NO_MATCH, "沒有聽清楚")
        assertEquals(VoiceState.Listening(), controller.state)
        assertTrue(errors.isEmpty())
        scheduler.firePending()

        // 換氣停頓第 2 次無聲 -> 仍靜默續接
        val sid3 = engine.startedSessions[2]
        engine.currentListener?.onReadyForSpeech(sid3)
        engine.currentListener?.onError(sid3, VoiceInputController.ERROR_SPEECH_TIMEOUT, "未偵測到語音")
        assertEquals(VoiceState.Listening(), controller.state)
        assertTrue(errors.isEmpty())
        scheduler.firePending()

        // 超過 maxSilentContinues(2) 第 3 次無聲且前面已有上屏文字 -> 安靜自動收起省電不跳錯誤
        val sid4 = engine.startedSessions[3]
        engine.currentListener?.onReadyForSpeech(sid4)
        engine.currentListener?.onError(sid4, VoiceInputController.ERROR_SPEECH_TIMEOUT, "未偵測到語音")
        assertEquals(VoiceState.Idle, controller.state)
        assertTrue(errors.isEmpty())
        assertEquals(listOf("前半段"), committed)
    }

    @Test
    fun `連續聽寫續錄間隔期間點停止或取消應立即結束不再啟動新輪次`() {
        val engine = FakeVoiceEngine(available = true)
        val scheduler = FakeTimeoutScheduler()
        val committed = mutableListOf<String>()
        val controller = VoiceInputController(
            engine = engine,
            hasRecordPermission = { true },
            timeoutScheduler = scheduler,
            continuousMode = true,
            onCommitText = { committed.add(it) }
        )

        controller.toggle()
        val sid1 = engine.startedSessions[0]
        engine.currentListener?.onReadyForSpeech(sid1)
        engine.currentListener?.onFinalResult(sid1, "剛講完一句")
        assertEquals(VoiceState.Listening(), controller.state)

        // 在 150ms 續錄排程尚未觸發前按下停止 -> 立刻歸位 Idle，排程不得啟動
        controller.stopListening()
        assertEquals(VoiceState.Idle, controller.state)
        scheduler.firePending()
        assertEquals(1, engine.startedSessions.size)
        assertEquals(listOf("剛講完一句"), committed)
    }

    @Test
    fun `連續聽寫已上屏文字後按停止收尾遇無匹配應優雅結束不跳錯誤提示`() {
        val engine = FakeVoiceEngine(available = true)
        val scheduler = FakeTimeoutScheduler()
        val committed = mutableListOf<String>()
        val errors = mutableListOf<String>()
        val controller = VoiceInputController(
            engine = engine,
            hasRecordPermission = { true },
            timeoutScheduler = scheduler,
            continuousMode = true,
            onCommitText = { committed.add(it) },
            onErrorNotice = { errors.add(it) }
        )

        controller.toggle()
        val sid1 = engine.startedSessions[0]
        engine.currentListener?.onReadyForSpeech(sid1)
        engine.currentListener?.onFinalResult(sid1, "已經說完的句子")
        scheduler.firePending()

        val sid2 = engine.startedSessions[1]
        engine.currentListener?.onReadyForSpeech(sid2)
        controller.stopListening()
        engine.currentListener?.onError(sid2, VoiceInputController.ERROR_NO_MATCH, "沒有聽清楚")

        assertEquals(listOf("已經說完的句子"), committed)
        assertTrue(errors.isEmpty())
        assertEquals(VoiceState.Idle, controller.state)
    }
}
