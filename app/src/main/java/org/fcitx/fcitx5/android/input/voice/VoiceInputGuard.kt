/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Tianyin IME Contributors
 */
package org.fcitx.fcitx5.android.input.voice

/**
 * 語音輸入欄位安全守門員（純 Kotlin 常數實作，方便於 JVM 單元測試直接驗證所有密碼型別）
 */
object VoiceInputGuard {
    // 與 android.text.InputType 定義完全一致
    const val TYPE_MASK_CLASS = 0x0000000f
    const val TYPE_MASK_VARIATION = 0x00000ff0
    const val TYPE_CLASS_TEXT = 0x00000001
    const val TYPE_CLASS_NUMBER = 0x00000002
    const val TYPE_TEXT_VARIATION_PASSWORD = 0x00000080
    const val TYPE_TEXT_VARIATION_VISIBLE_PASSWORD = 0x00000090
    const val TYPE_TEXT_VARIATION_WEB_PASSWORD = 0x000000e0
    const val TYPE_NUMBER_VARIATION_PASSWORD = 0x00000010

    /**
     * 同時辨識一般密碼、網頁密碼、可見密碼、數字密碼與 CapabilityFlag.Password
     */
    fun isPasswordInputType(
        inputType: Int,
        isCapabilityPassword: Boolean = false
    ): Boolean {
        if (isCapabilityPassword) return true
        val inputClass = inputType and TYPE_MASK_CLASS
        val variation = inputType and TYPE_MASK_VARIATION
        return when (inputClass) {
            TYPE_CLASS_TEXT -> variation == TYPE_TEXT_VARIATION_PASSWORD ||
                variation == TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == TYPE_TEXT_VARIATION_WEB_PASSWORD
            TYPE_CLASS_NUMBER -> variation == TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    /**
     * 辨識可見密碼欄位（Fcitx 核心預設僅將一般/網頁密碼視為 Password，需額外防注音攔截）
     */
    fun isVisiblePasswordInputType(inputType: Int): Boolean {
        val inputClass = inputType and TYPE_MASK_CLASS
        val variation = inputType and TYPE_MASK_VARIATION
        return inputClass == TYPE_CLASS_TEXT && variation == TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
    }
}
