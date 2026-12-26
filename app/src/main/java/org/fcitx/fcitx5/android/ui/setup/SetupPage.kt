/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.setup

import android.content.Context
import org.fcitx.fcitx5.android.R

enum class SetupPage(val step: SetupStep) {
    Enable(SetupStep.Enable),
    Select(SetupStep.Select),
    RimeSetup(SetupStep.RimeSetup),
    VoiceAndTry(SetupStep.VoiceAndTry);

    fun getStepLabel(): String = "步驟 ${ordinal + 1} / ${entries.size}"

    fun getTitleText(context: Context): String {
        val appName = context.getString(R.string.app_name)
        return when (this) {
            Enable -> "啟用「$appName」"
            Select -> "切換為預設輸入法"
            RimeSetup -> "啟用台灣注音與詞庫"
            VoiceAndTry -> "語音授權與立即試打"
        }
    }

    fun getHintText(context: Context): String {
        val appName = context.getString(R.string.app_name)
        return when (this) {
            Enable -> "請點擊下方按鈕前往系統「螢幕鍵盤」設定，開啟「$appName」開關，完成後按返回回到此頁。"
            Select -> "請點擊下方按鈕開啟系統輸入法選單，並選擇「$appName」作為目前預設鍵盤。"
            RimeSetup -> "自動落地 35,303 筆萌典台灣四字成語與 4,698 筆台灣教育部雙讀音詞庫，並將中州韻（41 鍵大千注音）設為預設中文輸入法。"
            VoiceAndTry -> "授權麥克風即可在工具列一鍵使用內嵌語音輸入（不跳離鍵盤）；您也可以直接點下方輸入框試打 41 鍵大千注音！"
        }
    }

    fun getButtonText(): String = when (this) {
        Enable -> "前往系統設定啟用輸入法"
        Select -> "選擇預設輸入法"
        RimeSetup -> "一鍵啟用台灣注音與詞庫"
        VoiceAndTry -> "授權麥克風（開啟內嵌語音）"
    }

    companion object {
        fun valueOf(value: Int) = entries[value]
        fun fromStep(step: SetupStep) = entries.first { it.step == step }
        fun Int.isLastPage() = this == entries.size - 1
    }
}
