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
    val isTone: Boolean = false
)

object BopomofoDaqianLayout {

    /**
     * 方案 C2 — 4×12 嚴格直向對齊鍵寬配置（每排 12 鍵，每一欄垂直對齊一條直線）：
     * 欄 1–11（0.082f × 11 = 0.902f）＋ 欄 12（0.098f）＝ 1.000f
     * - 第 1 排：11 個注音／聲調鍵（欄 1–11）＋ 右上角刪除鍵（欄 12）
     * - 第 2–4 排：10 個注音鍵（欄 1–10，與第 1 排嚴格垂直對齊）＋ 2 個常用繁體中文標點（欄 11–12）
     */
    const val GRID_COL_WIDTH = 0.082f
    const val GRID_LAST_COL_WIDTH = 0.098f
    const val ROW1_KEY_WIDTH = GRID_COL_WIDTH
    const val ROW1_BACKSPACE_WIDTH = GRID_LAST_COL_WIDTH

    /**
     * V1 緊湊行距與放大字級規格（sp）
     */
    const val BOPOMOFO_TEXT_SIZE_SP = 21f
    const val TONE_TEXT_SIZE_SP = 22f
    const val RIGHT_PUNCT_TEXT_SIZE_SP = 19f
    const val BOTTOM_PUNCT_TEXT_SIZE_SP = 21f

    /**
     * 第 2–4 排右側（欄 11、欄 12）預設半形常用標點（直向與排 1 ㄦ、⌫ 嚴格對齊，並視覺居中）
     */
    val rightSidePunctRows: List<Pair<String, String>> = listOf(
        "/" to "?",
        ":" to "!",
        "(" to ")"
    )

    /**
     * 右側半形標點之長按對應全形／延伸符號選單
     */
    val rightSidePunctPopups: Map<String, Array<String>> = mapOf(
        "/" to arrayOf("、", "／", "\\", ","),
        "?" to arrayOf("？"),
        ":" to arrayOf("：", ";", "；"),
        "!" to arrayOf("！"),
        "(" to arrayOf("「", "（", "[", "{"),
        ")" to arrayOf("」", "）", "]", "}")
    )

    // 與 android.text.InputType / EditorInfo 定義一致，方便純 JVM 單元測試直接覆蓋所有欄位變體
    const val TYPE_MASK_CLASS = VoiceInputGuard.TYPE_MASK_CLASS
    const val TYPE_MASK_VARIATION = VoiceInputGuard.TYPE_MASK_VARIATION
    const val TYPE_CLASS_TEXT = VoiceInputGuard.TYPE_CLASS_TEXT
    const val TYPE_CLASS_NUMBER = VoiceInputGuard.TYPE_CLASS_NUMBER
    const val TYPE_CLASS_PHONE = 0x00000003
    const val TYPE_CLASS_DATETIME = 0x00000004
    const val TYPE_TEXT_VARIATION_URI = 0x00000010
    const val TYPE_TEXT_VARIATION_EMAIL_ADDRESS = 0x00000020
    const val TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS = 0x000000d0
    const val IME_FLAG_FORCE_ASCII = -0x80000000 // 0x80000000

    /**
     * RIME bopomofo.schema.yaml 原生底列標點鍵碼（不干擾第 4 排 ',' ㄝ 與 '.' ㄡ）
     */
    const val RIME_FULLWIDTH_COMMA_KEY = "<"
    const val RIME_FULLWIDTH_PERIOD_KEY = ">"

    /**
     * 長按「。」提供的繁體中文常用標點（含雙字刪節號「……」）
     */
    val periodPopupItems: Array<String> = arrayOf("。", "，", "、", "？", "！", "：", "；", "……")

    /**
     * 標準台灣 41 鍵大千注音（37 注音符號＋4 聲調），4 排鍵數：11 / 10 / 10 / 10
     * 嚴格對齊 rime_config/bopomofo.schema.yaml 的 speller.alphabet 與 xlit 映射
     * 第 1 排不設數字副標，鍵盤視圖於第 1 排最右側（右上角）配置 Backspace 成為 12 鍵
     */
    val rows: List<List<DaqianKeySpec>> = listOf(
        // 第 1 排（11 個注音／聲調鍵；鍵盤視圖於右側附加 Backspace 成為 12 鍵）
        listOf(
            DaqianKeySpec("ㄅ", "1"),
            DaqianKeySpec("ㄉ", "2"),
            DaqianKeySpec("ˇ", "3", isTone = true),
            DaqianKeySpec("ˋ", "4", isTone = true),
            DaqianKeySpec("ㄓ", "5"),
            DaqianKeySpec("ˊ", "6", isTone = true),
            DaqianKeySpec("˙", "7", isTone = true),
            DaqianKeySpec("ㄚ", "8"),
            DaqianKeySpec("ㄞ", "9"),
            DaqianKeySpec("ㄢ", "0"),
            DaqianKeySpec("ㄦ", "-")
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
        // 第 4 排（10 鍵，與第 2、3 排垂直對齊）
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
     * 將注音／聲調序列轉為標準大千 ASCII 鍵碼序列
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
     * 查硬體掃描碼時 26 個小寫字母須轉為大寫（ScancodeMapping 僅收錄大寫字母），act 仍保持小寫
     */
    fun scancodeLookupChar(asciiKey: String): Char = asciiKey[0].uppercaseChar()

    /**
     * 判斷目前輸入法與欄位是否應自動啟用 41 鍵大千注音佈局
     */
    fun shouldUseDaqianLayout(
        imeUniqueName: String,
        subModeName: String,
        subModeLabel: String,
        inputType: Int,
        imeOptions: Int = 0,
        isCapabilityPassword: Boolean = false,
        isCapabilityAlpha: Boolean = false,
        isAsciiModeFromStatus: Boolean = false
    ): Boolean {
        if (imeUniqueName != "rime") return false
        if (isAsciiModeFromStatus) return false
        if ((imeOptions and IME_FLAG_FORCE_ASCII) != 0 || isCapabilityAlpha) return false
        if (!isBopomofoChineseSubMode(subModeName, subModeLabel)) return false
        if (isRestrictedInputType(inputType, isCapabilityPassword)) return false
        return true
    }

    /**
     * 判斷該欄位是否必須在引擎層強制停用中文組字（可見密碼或明確要求 ASCII 英文）
     */
    fun shouldDisableChineseEngine(
        inputType: Int,
        imeOptions: Int,
        isCapabilityAlpha: Boolean
    ): Boolean {
        return VoiceInputGuard.isVisiblePasswordInputType(inputType) ||
            (imeOptions and IME_FLAG_FORCE_ASCII) != 0 ||
            isCapabilityAlpha
    }

    /**
     * 判斷 RIME 子模式是否為中文注音模式（排除英文／西文／羅馬拼音／abc 模式）
     */
    fun isBopomofoChineseSubMode(subModeName: String, subModeLabel: String): Boolean {
        val name = subModeName.trim()
        val label = subModeLabel.trim()
        if (name.isEmpty() && label.isEmpty()) return false
        val combinedLower = "$name $label".lowercase()

        val asciiLabels = setOf("a", "ａ", "abc", "en", "eng", "英", "西", "西文", "ascii", "latin")
        if (label.lowercase() in asciiLabels || name.lowercase() in asciiLabels) {
            return false
        }
        if (combinedLower.contains("西文") ||
            combinedLower.contains("羅馬拼音") ||
            combinedLower.contains("ascii")
        ) {
            return false
        }

        // 符合注音／台灣注音特徵（實機 RIME 回報：name="注音·臺灣正體", label="注"）
        return combinedLower.contains("注音") ||
            combinedLower.contains("bopomofo") ||
            label == "注" ||
            label == "ㄓ"
    }

    /**
     * 密碼、Email、純數字、電話與日期時間欄位一律不啟用大千注音佈局；
     * TYPE_TEXT_VARIATION_URI 在行動瀏覽器（如 Chrome Omnibox）同時作為中文搜尋列使用，
     * 故不列為受限欄位，允許依當前輸入法自由切換 41 鍵大千注音與英文 QWERTY。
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
            TYPE_CLASS_TEXT -> variation == TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                variation == TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
            else -> false
        }
    }
}

/**
 * 鍵盤佈局切換收斂控制器（純 Kotlin，杜絕非同步排隊中舊切換覆蓋最新狀態，並供單元測試驗證）
 */
class KeyboardLayoutSwitchCoordinator(
    private val primaryTextName: String,
    private val daqianName: String
) {
    sealed class Category {
        data object PrimaryText : Category()
        data class Explicit(val layoutName: String) : Category()
    }

    var requestedCategory: Category = Category.PrimaryText
        private set

    var generation: Long = 0L
        private set

    fun isPrimaryText(name: String): Boolean = name == primaryTextName || name == daqianName

    /**
     * 登記一次切換意圖，回傳本次單調遞增世代號供主執行緒執行前校驗
     */
    fun requestSwitch(rawTarget: String): Long {
        requestedCategory = if (isPrimaryText(rawTarget)) {
            Category.PrimaryText
        } else {
            Category.Explicit(rawTarget)
        }
        return ++generation
    }

    /**
     * 若目前邏輯目標為主文字鍵盤（即使先前仍在佇列中），登記重新解析並回傳新世代號；否則回傳 null
     */
    fun requestPrimaryReevaluateIfApplicable(): Long? {
        if (requestedCategory !is Category.PrimaryText) return null
        return ++generation
    }

    /**
     * 於主執行緒實際執行切換當下，檢查世代號並依最新狀態解析最終目標佈局；若已過期回傳 null
     */
    fun resolveOnExecute(requestGen: Long, resolveLatestPrimary: () -> String): String? {
        if (requestGen != generation) return null
        return when (val cat = requestedCategory) {
            is Category.PrimaryText -> resolveLatestPrimary()
            is Category.Explicit -> cat.layoutName
        }
    }
}
