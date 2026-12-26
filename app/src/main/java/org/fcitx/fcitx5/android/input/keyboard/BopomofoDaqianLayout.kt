/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Tianyin IME Contributors
 */
package org.fcitx.fcitx5.android.input.keyboard

import org.fcitx.fcitx5.android.input.voice.VoiceInputGuard

/**
 * 41 鍵標準台灣大千注音鍵位規格（純 Kotlin、零 Android 依賴，供鍵盤視圖與 JUnit 4 單元測試共用）
 */
data class DaqianKeySpec(
    val label: String,
    val asciiCode: String,
    val isTone: Boolean = false,
    val altDigit: String? = null
)

object BopomofoDaqianLayout {

    // 與 android.text.InputType 定義一致，方便純 JVM 單元測試直接覆蓋所有欄位變體
    const val TYPE_MASK_CLASS = VoiceInputGuard.TYPE_MASK_CLASS
    const val TYPE_MASK_VARIATION = VoiceInputGuard.TYPE_MASK_VARIATION
    const val TYPE_CLASS_TEXT = VoiceInputGuard.TYPE_CLASS_TEXT
    const val TYPE_CLASS_NUMBER = VoiceInputGuard.TYPE_CLASS_NUMBER
    const val TYPE_CLASS_PHONE = 0x00000003
    const val TYPE_CLASS_DATETIME = 0x00000004
    const val TYPE_TEXT_VARIATION_URI = 0x00000010
    const val TYPE_TEXT_VARIATION_EMAIL_ADDRESS = 0x00000020
    const val TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS = 0x000000d0

    /**
     * 標準台灣 41 鍵大千注音（37 注音符號＋4 聲調），4 排鍵數：11 / 10 / 10 / 10
     * 嚴格對齊 rime_config/bopomofo.schema.yaml 的 speller.alphabet 與 xlit 映射
     */
    val rows: List<List<DaqianKeySpec>> = listOf(
        // 第 1 排（11 鍵）
        listOf(
            DaqianKeySpec("ㄅ", "1", altDigit = "1"),
            DaqianKeySpec("ㄉ", "2", altDigit = "2"),
            DaqianKeySpec("ˇ", "3", isTone = true, altDigit = "3"),
            DaqianKeySpec("ˋ", "4", isTone = true, altDigit = "4"),
            DaqianKeySpec("ㄓ", "5", altDigit = "5"),
            DaqianKeySpec("ˊ", "6", isTone = true, altDigit = "6"),
            DaqianKeySpec("˙", "7", isTone = true, altDigit = "7"),
            DaqianKeySpec("ㄚ", "8", altDigit = "8"),
            DaqianKeySpec("ㄞ", "9", altDigit = "9"),
            DaqianKeySpec("ㄢ", "0", altDigit = "0"),
            DaqianKeySpec("ㄦ", "-", altDigit = "-")
        ),
        // 第 2 排（10 鍵）
        listOf(
            DaqianKeySpec("ㄆ", "q"),
            DaqianKeySpec("ㄊ", "w"),
            DaqianKeySpec("ㄍ", "e"),
            DaqianKeySpec("ㄐ", "r"),
            DaqianKeySpec("ㄔ", "t"),
            DaqianKeySpec("ㄗ", "y"),
            DaqianKeySpec("ㄧ", "u"),
            DaqianKeySpec("ㄛ", "i"),
            DaqianKeySpec("ㄟ", "o"),
            DaqianKeySpec("ㄣ", "p")
        ),
        // 第 3 排（10 鍵）
        listOf(
            DaqianKeySpec("ㄇ", "a"),
            DaqianKeySpec("ㄋ", "s"),
            DaqianKeySpec("ㄎ", "d"),
            DaqianKeySpec("ㄑ", "f"),
            DaqianKeySpec("ㄕ", "g"),
            DaqianKeySpec("ㄘ", "h"),
            DaqianKeySpec("ㄨ", "j"),
            DaqianKeySpec("ㄜ", "k"),
            DaqianKeySpec("ㄠ", "l"),
            DaqianKeySpec("ㄤ", ";")
        ),
        // 第 4 排（10 鍵；鍵盤視圖於右側附加 Backspace 成為 11 鍵）
        listOf(
            DaqianKeySpec("ㄈ", "z"),
            DaqianKeySpec("ㄌ", "x"),
            DaqianKeySpec("ㄏ", "c"),
            DaqianKeySpec("ㄒ", "v"),
            DaqianKeySpec("ㄖ", "b"),
            DaqianKeySpec("ㄙ", "n"),
            DaqianKeySpec("ㄩ", "m"),
            DaqianKeySpec("ㄝ", ","),
            DaqianKeySpec("ㄡ", "."),
            DaqianKeySpec("ㄥ", "/")
        )
    )

    val allKeys: List<DaqianKeySpec> = rows.flatten()

    val labelToAscii: Map<String, String> = allKeys.associate { it.label to it.asciiCode }

    /**
     * 將注音／聲調序列轉為標準大千 ASCII 鍵碼序列（不含空格等非大千字元時拋出例外）
     */
    fun encodeSequence(bopomofoSequence: String): String = buildString {
        for (ch in bopomofoSequence) {
            val key = ch.toString()
            val code = labelToAscii[key]
                ?: throw IllegalArgumentException("未知的注音符號：$key")
            append(code)
        }
    }

    /**
     * 判斷目前輸入法與欄位是否應自動啟用 41 鍵大千注音佈局
     */
    fun shouldUseDaqianLayout(
        imeUniqueName: String,
        subModeName: String,
        subModeLabel: String,
        inputType: Int,
        isCapabilityPassword: Boolean = false,
        isAsciiModeFromStatus: Boolean = false
    ): Boolean {
        if (imeUniqueName != "rime") return false
        if (isAsciiModeFromStatus) return false
        if (!isBopomofoChineseSubMode(subModeName, subModeLabel)) return false
        if (isRestrictedInputType(inputType, isCapabilityPassword)) return false
        return true
    }

    /**
     * 判斷 RIME 子模式是否為中文注音模式（排除英文／西文／羅馬拼音模式）
     */
    fun isBopomofoChineseSubMode(subModeName: String, subModeLabel: String): Boolean {
        val name = subModeName.trim()
        val label = subModeLabel.trim()
        val combinedLower = "$name $label".lowercase()

        // 明確的英文／西文／羅馬拼音模式一律回退至 QWERTY
        val asciiLabels = setOf("a", "ａ", "en", "eng", "英", "西", "西文", "ascii", "latin")
        if (label.lowercase() in asciiLabels || name.lowercase() in asciiLabels) {
            return false
        }
        if (combinedLower.contains("西文") ||
            combinedLower.contains("羅馬拼音") ||
            combinedLower.contains("ascii")
        ) {
            return false
        }

        // 必須符合注音／台灣注音特徵（實機 RIME 回報：name="注音·臺灣正體", label="注"）
        return combinedLower.contains("注音") ||
            combinedLower.contains("bopomofo") ||
            label == "注" ||
            label == "ㄓ"
    }

    /**
     * 密碼、Email、網址、純數字、電話與日期時間欄位一律不啟用大千注音佈局
     */
    fun isRestrictedInputType(
        inputType: Int,
        isCapabilityPassword: Boolean = false
    ): Boolean {
        if (VoiceInputGuard.isPasswordInputType(inputType, isCapabilityPassword)) {
            return true
        }
        val inputClass = inputType and TYPE_MASK_CLASS
        val variation = inputType and TYPE_MASK_VARIATION
        return when (inputClass) {
            TYPE_CLASS_NUMBER,
            TYPE_CLASS_PHONE,
            TYPE_CLASS_DATETIME -> true
            TYPE_CLASS_TEXT -> variation == TYPE_TEXT_VARIATION_URI ||
                variation == TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                variation == TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
            else -> false
        }
    }
}
