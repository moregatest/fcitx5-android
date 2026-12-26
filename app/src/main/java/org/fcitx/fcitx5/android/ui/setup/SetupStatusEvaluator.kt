/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Tianyin IME Contributors
 */
package org.fcitx.fcitx5.android.ui.setup

/**
 * 天音四步開箱導引步驟定義（純 Kotlin、零 Android 依賴，供 UI 與 JUnit 4 單元測試共用）
 */
enum class SetupStep {
    Enable,
    Select,
    RimeSetup,
    VoiceAndTry
}

/**
 * 當前天音輸入法安裝與就緒狀態快照
 */
data class SetupSnapshot(
    val imeEnabled: Boolean,
    val imeSelected: Boolean,
    val rimePluginInstalled: Boolean,
    val rimeConfigReady: Boolean,
    val rimeEnabledInFcitx: Boolean,
    val recordAudioGranted: Boolean
) {
    val isRimeReady: Boolean
        get() = rimePluginInstalled && rimeConfigReady && rimeEnabledInFcitx
}

/**
 * 開箱導引觸發與進度判斷純邏輯評估器
 */
object SetupStatusEvaluator {

    /**
     * 只要本次行程未主動略過，且任一核心步驟未就緒（未啟用、未設為預設、或已裝 RIME 外掛但尚未就緒台灣注音），即自動導引。
     * 麥克風權限屬選用功能，不因未授權而重複打擾已就緒使用者。
     */
    fun shouldAutoLaunchSetup(
        snapshot: SetupSnapshot,
        skippedThisSession: Boolean
    ): Boolean {
        if (skippedThisSession) return false
        return firstIncompleteStep(snapshot) != null
    }

    /**
     * 找出第一個尚未完成的核心步驟；若核心步驟皆已就緒則回傳 null
     */
    fun firstIncompleteStep(snapshot: SetupSnapshot): SetupStep? {
        if (!snapshot.imeEnabled) return SetupStep.Enable
        if (!snapshot.imeSelected) return SetupStep.Select
        if (snapshot.rimePluginInstalled && !snapshot.isRimeReady) return SetupStep.RimeSetup
        return null
    }

    /**
     * 產生 MainFragment 頂部「天音快速設定」的即時狀態摘要文案
     */
    fun buildMainSummaryText(snapshot: SetupSnapshot): String {
        if (!snapshot.imeEnabled) {
            return "⚠ 尚未於系統啟用天音輸入法，點此開啟 4 步導引精靈"
        }
        if (!snapshot.imeSelected) {
            return "⚠ 已啟用但尚未設為預設輸入法，點此開啟導引精靈"
        }
        val rimePart = when {
            !snapshot.rimePluginInstalled -> "尚未安裝 RIME 外掛"
            snapshot.isRimeReady -> "台灣注音已就緒"
            else -> "台灣注音待一鍵初始化"
        }
        val voicePart = if (snapshot.recordAudioGranted) "語音已授權" else "語音待授權"
        val prefix = if (snapshot.rimePluginInstalled && !snapshot.isRimeReady) "⚠" else "✓"
        return "$prefix 已啟用並設為預設 · $rimePart · $voicePart"
    }
}
