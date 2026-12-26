/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Tianyin IME Contributors
 */
package org.fcitx.fcitx5.android.input.keyboard

import org.fcitx.fcitx5.android.input.voice.VoiceInputGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BopomofoDaqianLayoutTest {

    @Test
    fun `鍵位總數精準為 41 鍵且 4 排鍵數為 11 10 10 10`() {
        assertEquals(4, BopomofoDaqianLayout.rows.size)
        assertEquals(listOf(11, 10, 10, 10), BopomofoDaqianLayout.rows.map { it.size })
        assertEquals(41, BopomofoDaqianLayout.allKeys.size)

        val tones = BopomofoDaqianLayout.allKeys.filter { it.isTone }
        val symbols = BopomofoDaqianLayout.allKeys.filter { !it.isTone }
        assertEquals(4, tones.size)
        assertEquals(37, symbols.size)

        // 確認 41 個注音／聲調標籤與 41 個 ASCII 鍵碼均無重複
        assertEquals(41, BopomofoDaqianLayout.allKeys.map { it.label }.toSet().size)
        assertEquals(41, BopomofoDaqianLayout.allKeys.map { it.asciiCode }.toSet().size)
    }

    @Test
    fun `全部 41 個注音與聲調鍵碼應與 RIME bopomofo schema 完全一致`() {
        // 對應 rime_config/bopomofo.schema.yaml 第 90 行 xlit 正本（不含空格一聲與分隔符）
        val expected = mapOf(
            "ㄅ" to "1", "ㄆ" to "q", "ㄇ" to "a", "ㄈ" to "z",
            "ㄉ" to "2", "ㄊ" to "w", "ㄋ" to "s", "ㄌ" to "x",
            "ㄍ" to "e", "ㄎ" to "d", "ㄏ" to "c",
            "ㄐ" to "r", "ㄑ" to "f", "ㄒ" to "v",
            "ㄓ" to "5", "ㄔ" to "t", "ㄕ" to "g", "ㄖ" to "b",
            "ㄗ" to "y", "ㄘ" to "h", "ㄙ" to "n",
            "ㄧ" to "u", "ㄨ" to "j", "ㄩ" to "m",
            "ㄚ" to "8", "ㄛ" to "i", "ㄜ" to "k", "ㄝ" to ",",
            "ㄞ" to "9", "ㄟ" to "o", "ㄠ" to "l", "ㄡ" to ".",
            "ㄢ" to "0", "ㄣ" to "p", "ㄤ" to ";", "ㄥ" to "/",
            "ㄦ" to "-",
            "ˊ" to "6", "ˇ" to "3", "ˋ" to "4", "˙" to "7"
        )
        assertEquals(41, expected.size)
        assertEquals(expected, BopomofoDaqianLayout.labelToAscii)
    }

    @Test
    fun `關鍵台灣成語與特殊鍵位序列應正確映射為大千鍵碼`() {
        assertEquals("151r", BopomofoDaqianLayout.encodeSequence("ㄅㄓㄅㄐ")) // 不知不覺
        assertEquals("uaxb", BopomofoDaqianLayout.encodeSequence("ㄧㄇㄌㄖ")) // 一目了然
        assertEquals("vvrr", BopomofoDaqianLayout.encodeSequence("ㄒㄒㄐㄐ")) // 循序漸進
        assertEquals("g1e1", BopomofoDaqianLayout.encodeSequence("ㄕㄅㄍㄅ")) // 事半功倍
        assertEquals("w96", BopomofoDaqianLayout.encodeSequence("ㄊㄞˊ"))   // 台
        assertEquals("j0", BopomofoDaqianLayout.encodeSequence("ㄨㄢ"))     // 灣
        assertEquals("-6", BopomofoDaqianLayout.encodeSequence("ㄦˊ"))      // 兒
        assertEquals(";6", BopomofoDaqianLayout.encodeSequence("ㄤˊ"))      // 昂
        assertEquals("p", BopomofoDaqianLayout.encodeSequence("ㄣ"))        // 嗯
        assertEquals(",", BopomofoDaqianLayout.encodeSequence("ㄝ"))        // 欸
        assertEquals(".", BopomofoDaqianLayout.encodeSequence("ㄡ"))        // 歐
        assertEquals("/", BopomofoDaqianLayout.encodeSequence("ㄥ"))        // 鞥
    }

    @Test
    fun `shouldUseDaqianLayout 應在 RIME 注音一般文字欄啟用並於其他情境安全回退`() {
        val textNormal = BopomofoDaqianLayout.TYPE_CLASS_TEXT

        // 1. RIME + 注音·臺灣正體 + 一般文字欄 -> true
        assertTrue(
            BopomofoDaqianLayout.shouldUseDaqianLayout(
                imeUniqueName = "rime",
                subModeName = "注音·臺灣正體",
                subModeLabel = "注",
                inputType = textNormal
            )
        )

        // 2. RIME + 英文／西文子模式 -> false
        assertFalse(
            BopomofoDaqianLayout.shouldUseDaqianLayout(
                imeUniqueName = "rime",
                subModeName = "注音·臺灣正體",
                subModeLabel = "A",
                inputType = textNormal
            )
        )
        assertFalse(
            BopomofoDaqianLayout.shouldUseDaqianLayout(
                imeUniqueName = "rime",
                subModeName = "西文",
                subModeLabel = "英",
                inputType = textNormal
            )
        )
        assertFalse(
            BopomofoDaqianLayout.shouldUseDaqianLayout(
                imeUniqueName = "rime",
                subModeName = "羅馬拼音模式",
                subModeLabel = "拼",
                inputType = textNormal
            )
        )
        assertFalse(
            BopomofoDaqianLayout.shouldUseDaqianLayout(
                imeUniqueName = "rime",
                subModeName = "注音·臺灣正體",
                subModeLabel = "注",
                inputType = textNormal,
                isAsciiModeFromStatus = true
            )
        )

        // 3. 英文鍵盤 keyboard-us -> false
        assertFalse(
            BopomofoDaqianLayout.shouldUseDaqianLayout(
                imeUniqueName = "keyboard-us",
                subModeName = "",
                subModeLabel = "",
                inputType = textNormal
            )
        )

        // 4. 密碼欄（一般／網頁／可見／數字密碼）、Email 欄、URI 欄、純數字與電話欄 -> false
        val restrictedTypes = listOf(
            VoiceInputGuard.TYPE_CLASS_TEXT or VoiceInputGuard.TYPE_TEXT_VARIATION_PASSWORD,
            VoiceInputGuard.TYPE_CLASS_TEXT or VoiceInputGuard.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            VoiceInputGuard.TYPE_CLASS_TEXT or VoiceInputGuard.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            VoiceInputGuard.TYPE_CLASS_NUMBER or VoiceInputGuard.TYPE_NUMBER_VARIATION_PASSWORD,
            BopomofoDaqianLayout.TYPE_CLASS_TEXT or BopomofoDaqianLayout.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            BopomofoDaqianLayout.TYPE_CLASS_TEXT or BopomofoDaqianLayout.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            BopomofoDaqianLayout.TYPE_CLASS_TEXT or BopomofoDaqianLayout.TYPE_TEXT_VARIATION_URI,
            BopomofoDaqianLayout.TYPE_CLASS_NUMBER,
            BopomofoDaqianLayout.TYPE_CLASS_PHONE
        )
        restrictedTypes.forEach { restrictedType ->
            assertFalse(
                "欄位型別 0x${restrictedType.toString(16)} 不可啟用大千注音佈局",
                BopomofoDaqianLayout.shouldUseDaqianLayout(
                    imeUniqueName = "rime",
                    subModeName = "注音·臺灣正體",
                    subModeLabel = "注",
                    inputType = restrictedType
                )
            )
        }
        assertFalse(
            BopomofoDaqianLayout.shouldUseDaqianLayout(
                imeUniqueName = "rime",
                subModeName = "注音·臺灣正體",
                subModeLabel = "注",
                inputType = textNormal,
                isCapabilityPassword = true
            )
        )
    }
}
