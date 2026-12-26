/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Tianyin IME Contributors
 */
package org.fcitx.fcitx5.android.ui.setup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupStatusEvaluatorTest {

    @Test
    fun `全新安裝未啟用未切換時應自動跳導引並停在步驟 1`() {
        val snapshot = SetupSnapshot(
            imeEnabled = false,
            imeSelected = false,
            rimePluginInstalled = true,
            rimeConfigReady = false,
            rimeEnabledInFcitx = false,
            recordAudioGranted = false
        )
        assertTrue(SetupStatusEvaluator.shouldAutoLaunchSetup(snapshot, skippedThisSession = false))
        assertEquals(SetupStep.Enable, SetupStatusEvaluator.firstIncompleteStep(snapshot))
        assertTrue(SetupStatusEvaluator.buildMainSummaryText(snapshot).contains("尚未於系統啟用"))
    }

    @Test
    fun `已啟用但未設為預設輸入法時應自動跳導引並停在步驟 2`() {
        val snapshot = SetupSnapshot(
            imeEnabled = true,
            imeSelected = false,
            rimePluginInstalled = true,
            rimeConfigReady = true,
            rimeEnabledInFcitx = true,
            recordAudioGranted = false
        )
        assertTrue(SetupStatusEvaluator.shouldAutoLaunchSetup(snapshot, skippedThisSession = false))
        assertEquals(SetupStep.Select, SetupStatusEvaluator.firstIncompleteStep(snapshot))
        assertTrue(SetupStatusEvaluator.buildMainSummaryText(snapshot).contains("尚未設為預設"))
    }

    @Test
    fun `已啟用已切換且有裝 RIME 外掛但尚未就緒台灣注音時應停在步驟 3`() {
        val snapshot = SetupSnapshot(
            imeEnabled = true,
            imeSelected = true,
            rimePluginInstalled = true,
            rimeConfigReady = true,
            rimeEnabledInFcitx = false,
            recordAudioGranted = false
        )
        assertTrue(SetupStatusEvaluator.shouldAutoLaunchSetup(snapshot, skippedThisSession = false))
        assertEquals(SetupStep.RimeSetup, SetupStatusEvaluator.firstIncompleteStep(snapshot))
        assertTrue(SetupStatusEvaluator.buildMainSummaryText(snapshot).contains("待一鍵初始化"))
    }

    @Test
    fun `核心步驟全部就緒時即使未授權麥克風也不應打擾自動彈出導引`() {
        val snapshot = SetupSnapshot(
            imeEnabled = true,
            imeSelected = true,
            rimePluginInstalled = true,
            rimeConfigReady = true,
            rimeEnabledInFcitx = true,
            recordAudioGranted = false
        )
        assertFalse(SetupStatusEvaluator.shouldAutoLaunchSetup(snapshot, skippedThisSession = false))
        assertNull(SetupStatusEvaluator.firstIncompleteStep(snapshot))
        val summary = SetupStatusEvaluator.buildMainSummaryText(snapshot)
        assertTrue(summary.contains("台灣注音已就緒"))
        assertTrue(summary.contains("語音待授權"))
    }

    @Test
    fun `本次行程已點略過時不可重複自動彈出導引`() {
        val snapshot = SetupSnapshot(
            imeEnabled = false,
            imeSelected = false,
            rimePluginInstalled = true,
            rimeConfigReady = false,
            rimeEnabledInFcitx = false,
            recordAudioGranted = false
        )
        assertFalse(SetupStatusEvaluator.shouldAutoLaunchSetup(snapshot, skippedThisSession = true))
    }
}
