/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Tianyin IME Contributors
 */
package org.fcitx.fcitx5.android.input.keyboard

import org.fcitx.fcitx5.android.core.ScancodeMapping
import org.fcitx.fcitx5.android.input.voice.VoiceInputGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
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

        assertEquals(41, BopomofoDaqianLayout.allKeys.map { it.label }.toSet().size)
        assertEquals(41, BopomofoDaqianLayout.allKeys.map { it.asciiCode }.toSet().size)
    }

    @Test
    fun `方案 C2 四排 12 欄嚴格直向對齊、字級 V1 與底列純淨逗號應全數吻合`() {
        val layout = BopomofoDaqianKeyboard.Layout
        assertEquals(5, layout.size)

        val expectedWidths = List(11) { BopomofoDaqianLayout.GRID_COL_WIDTH } +
            listOf(BopomofoDaqianLayout.GRID_LAST_COL_WIDTH)

        // 第 1 至 4 排：全部為 12 鍵，且每一欄寬度與第 1 排完全一致（0 誤差垂直對齊）
        for (rowIdx in 0..3) {
            val row = layout[rowIdx]
            assertEquals("第 ${rowIdx + 1} 排應為 12 鍵", 12, row.size)
            assertEquals(
                "第 ${rowIdx + 1} 排每欄寬度應與第 1 排完全一致",
                expectedWidths,
                row.map { it.appearance.percentWidth }
            )
            assertEquals(
                "第 ${rowIdx + 1} 排寬度總和應為 1.0f",
                1.0f,
                row.sumOf { it.appearance.percentWidth.toDouble() }.toFloat(),
                0.0001f
            )
        }

        // 第 1 排：11 個純淨 Text 注音／聲調鍵（無數字副標與滑動）＋ 右上 BackspaceKey
        val row1 = layout[0]
        row1.dropLast(1).forEach { keyDef ->
            val app = keyDef.appearance
            assertTrue(
                "第 1 排注音鍵不得使用 AltText 數字副標",
                app is KeyDef.Appearance.Text && app !is KeyDef.Appearance.AltText
            )
            val textApp = app as KeyDef.Appearance.Text
            assertTrue("V1 字級應為 21sp 或 22sp", textApp.textSize == 21f || textApp.textSize == 22f)
            assertFalse(
                "第 1 排注音鍵不得綁定滑動數字動作",
                keyDef.behaviors.any { it is KeyDef.Behavior.Swipe }
            )
        }
        assertTrue("第 1 排最右側應為 BackspaceKey", row1.last() is BackspaceKey)

        // 第 2 至 4 排：前 10 鍵為 21sp 注音鍵，欄 11–12 為預設半形標點（CommitAction）且附長按全形選單
        val expectedRightPuncts = listOf("/" to "?", ":" to "!", "(" to ")")
        for (rowIdx in 1..3) {
            val row = layout[rowIdx]
            assertFalse("第 ${rowIdx + 1} 排不應包含 BackspaceKey", row.any { it is BackspaceKey })
            row.take(10).forEach { keyDef ->
                val textApp = keyDef.appearance as KeyDef.Appearance.Text
                assertEquals(21f, textApp.textSize, 0.01f)
            }
            val (p1, p2) = expectedRightPuncts[rowIdx - 1]
            assertEquals(p1, (row[10].appearance as KeyDef.Appearance.Text).displayText)
            assertEquals(p2, (row[11].appearance as KeyDef.Appearance.Text).displayText)
            assertTrue(row[10].behaviors.any { it is KeyDef.Behavior.Press && it.action == KeyAction.CommitAction(p1) })
            assertTrue(row[11].behaviors.any { it is KeyDef.Behavior.Press && it.action == KeyAction.CommitAction(p2) })
            assertTrue(row[10].popup?.any { it is KeyDef.Popup.Keyboard.Explicit } == true)
            assertTrue(row[11].popup?.any { it is KeyDef.Popup.Keyboard.Explicit } == true)
        }

        // D3：底列「，」改為純淨 Text（非 ImageText，消除笑臉重疊），同時保留長按 Menu
        val commaKey = layout[4][1]
        assertTrue(
            "底列逗號鍵應改為純淨 Text 鍵帽",
            commaKey.appearance is KeyDef.Appearance.Text && commaKey.appearance !is KeyDef.Appearance.ImageText
        )
        assertEquals("，", (commaKey.appearance as KeyDef.Appearance.Text).displayText)
        assertTrue(
            "底列逗號鍵應保留長按 Emoji／常用語／Unicode 選單",
            commaKey.popup?.any { it is KeyDef.Popup.Menu } == true
        )
    }

    @Test
    fun `全部 41 個注音與聲調鍵碼應與 RIME bopomofo schema 完全一致`() {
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
    fun `26 個小寫英文字母查 ScancodeMapping 均應回傳非 0 硬體掃描碼`() {
        val letters = BopomofoDaqianLayout.allKeys
            .map { it.asciiCode }
            .filter { it.length == 1 && it[0] in 'a'..'z' }
        assertEquals(26, letters.size)
        letters.forEach { ascii ->
            val lookupChar = BopomofoDaqianLayout.scancodeLookupChar(ascii)
            val scancode = ScancodeMapping.charToScancode(lookupChar)
            assertNotEquals("字母 $ascii 的硬體掃描碼不應為 0", 0, scancode)
        }
    }

    @Test
    fun `底列標點鍵碼與長按選單雙字刪節號應符合 RIME 原生規則`() {
        assertEquals("<", BopomofoDaqianLayout.RIME_FULLWIDTH_COMMA_KEY)
        assertEquals(">", BopomofoDaqianLayout.RIME_FULLWIDTH_PERIOD_KEY)
        assertTrue(BopomofoDaqianLayout.periodPopupItems.contains("……"))
        assertEquals(2, BopomofoDaqianLayout.periodPopupItems.first { it == "……" }.length)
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
    fun `shouldUseDaqianLayout 應涵蓋空字串、英文子模式、強制英文與受限欄位`() {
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

        // 2. 空字串、A／Ａ／abc／西文／羅馬拼音子模式 -> false
        listOf(
            "" to "",
            "注音·臺灣正體" to "A",
            "注音·臺灣正體" to "Ａ",
            "注音·臺灣正體" to "abc",
            "西文" to "英",
            "羅馬拼音模式" to "拼"
        ).forEach { (name, label) ->
            assertFalse(
                "子模式 ($name / $label) 不應啟用大千佈局",
                BopomofoDaqianLayout.shouldUseDaqianLayout(
                    imeUniqueName = "rime",
                    subModeName = name,
                    subModeLabel = label,
                    inputType = textNormal
                )
            )
        }

        // 3. IME_FLAG_FORCE_ASCII 與 CapabilityFlag.Alpha -> false 且須在引擎層停用中文組字
        assertFalse(
            BopomofoDaqianLayout.shouldUseDaqianLayout(
                imeUniqueName = "rime",
                subModeName = "注音·臺灣正體",
                subModeLabel = "注",
                inputType = textNormal,
                imeOptions = BopomofoDaqianLayout.IME_FLAG_FORCE_ASCII
            )
        )
        assertTrue(
            BopomofoDaqianLayout.shouldDisableChineseEngine(
                inputType = textNormal,
                imeOptions = BopomofoDaqianLayout.IME_FLAG_FORCE_ASCII,
                isCapabilityAlpha = false
            )
        )
        assertTrue(
            BopomofoDaqianLayout.shouldDisableChineseEngine(
                inputType = VoiceInputGuard.TYPE_CLASS_TEXT or VoiceInputGuard.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                imeOptions = 0,
                isCapabilityAlpha = false
            )
        )

        // 4. 行動瀏覽器網址列（TYPE_TEXT_VARIATION_URI）兼作中文搜尋列：中州韻顯示大千注音、切英文回退 QWERTY
        val uriInputType = BopomofoDaqianLayout.TYPE_CLASS_TEXT or BopomofoDaqianLayout.TYPE_TEXT_VARIATION_URI
        assertTrue(
            "Chrome 等瀏覽器網址列於中州韻注音模式下應啟用大千注音佈局",
            BopomofoDaqianLayout.shouldUseDaqianLayout(
                imeUniqueName = "rime",
                subModeName = "注音·臺灣正體",
                subModeLabel = "注",
                inputType = uriInputType
            )
        )
        assertFalse(
            "瀏覽器網址列切換至英文鍵盤時應回退 QWERTY",
            BopomofoDaqianLayout.shouldUseDaqianLayout(
                imeUniqueName = "keyboard-us",
                subModeName = "",
                subModeLabel = "",
                inputType = uriInputType
            )
        )

        // 5. 四類密碼欄、Email、純數字、電話與日期時間欄 -> false
        val restrictedTypes = listOf(
            VoiceInputGuard.TYPE_CLASS_TEXT or VoiceInputGuard.TYPE_TEXT_VARIATION_PASSWORD,
            VoiceInputGuard.TYPE_CLASS_TEXT or VoiceInputGuard.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            VoiceInputGuard.TYPE_CLASS_TEXT or VoiceInputGuard.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            VoiceInputGuard.TYPE_CLASS_NUMBER or VoiceInputGuard.TYPE_NUMBER_VARIATION_PASSWORD,
            BopomofoDaqianLayout.TYPE_CLASS_TEXT or BopomofoDaqianLayout.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            BopomofoDaqianLayout.TYPE_CLASS_TEXT or BopomofoDaqianLayout.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            BopomofoDaqianLayout.TYPE_CLASS_NUMBER,
            BopomofoDaqianLayout.TYPE_CLASS_PHONE,
            BopomofoDaqianLayout.TYPE_CLASS_DATETIME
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
    }

    @Test
    fun `排隊交錯切換事件應丟棄過期請求並永遠收斂至最新佈局`() {
        val coordinator = KeyboardLayoutSwitchCoordinator(
            primaryTextName = TextKeyboard.Name,
            daqianName = BopomofoDaqianKeyboard.Name
        )

        // 情境 A：原為英文 -> 切注音排隊 gen1 -> 尚未執行前又切回英文排隊 gen2
        var latestResolved = BopomofoDaqianKeyboard.Name
        val gen1 = coordinator.requestSwitch(TextKeyboard.Name)
        latestResolved = TextKeyboard.Name
        val gen2 = coordinator.requestPrimaryReevaluateIfApplicable()!!

        // gen1 必須失效，不可蓋過最新英文狀態
        assertNull(coordinator.resolveOnExecute(gen1) { latestResolved })
        assertEquals(TextKeyboard.Name, coordinator.resolveOnExecute(gen2) { latestResolved })

        // 情境 B：原為數字欄 -> 回一般欄（當下仍為舊英文狀態）排隊 gen3 -> 執行前收到中文更新排隊 gen4
        coordinator.requestSwitch(NumberKeyboard.Name)
        latestResolved = TextKeyboard.Name
        val gen3 = coordinator.requestSwitch(TextKeyboard.Name)
        latestResolved = BopomofoDaqianKeyboard.Name
        val gen4 = coordinator.requestPrimaryReevaluateIfApplicable()!!

        assertNull(coordinator.resolveOnExecute(gen3) { latestResolved })
        assertEquals(BopomofoDaqianKeyboard.Name, coordinator.resolveOnExecute(gen4) { latestResolved })
    }

    @Test
    fun `英文鍵盤排版應比照中文將刪除鍵置於右上角並維持右側垂直對齊與滿寬`() {
        val layout = TextKeyboard.Layout
        assertEquals(4, layout.size)

        // 第 1 至 3 排：總寬皆精準為 1.0f，且最右欄統一為 0.110f 嚴格直向對齊
        for (rowIdx in 0..2) {
            val row = layout[rowIdx]
            assertEquals(
                "英文第 ${rowIdx + 1} 排總寬應為 1.0f",
                1.0f,
                row.sumOf { it.appearance.percentWidth.toDouble() }.toFloat(),
                0.0001f
            )
            assertEquals(
                "英文第 ${rowIdx + 1} 排最右欄寬度應對齊 0.110f",
                TextKeyboard.RIGHT_COL_WIDTH,
                row.last().appearance.percentWidth,
                0.0001f
            )
        }

        // 第 1 排：10 鍵 Q..P ＋ 右上角 BackspaceKey
        val row1 = layout[0]
        assertEquals(11, row1.size)
        assertEquals("QWERTYUIOP", row1.dropLast(1).joinToString("") { (it as AlphabetKey).character })
        assertTrue("英文第 1 排最右側應為 BackspaceKey", row1.last() is BackspaceKey)

        // 第 2 排：9 鍵 A..L ＋ 右側半形「?」，不含刪除鍵
        val row2 = layout[1]
        assertEquals(10, row2.size)
        assertEquals("ASDFGHJKL", row2.dropLast(1).joinToString("") { (it as AlphabetKey).character })
        assertFalse(row2.any { it is BackspaceKey })
        assertEquals("?", (row2.last().appearance as KeyDef.Appearance.Text).displayText)

        // 第 3 排：CapsKey ＋ 7 鍵 Z..M ＋ 右側半形「!」，不含刪除鍵
        val row3 = layout[2]
        assertEquals(9, row3.size)
        assertTrue(row3.first() is CapsKey)
        assertEquals("ZXCVBNM", row3.subList(1, 8).joinToString("") { (it as AlphabetKey).character })
        assertFalse(row3.any { it is BackspaceKey })
        assertEquals("!", (row3.last().appearance as KeyDef.Appearance.Text).displayText)

        // 底列逗號比照中文 D3 改純淨 Text，保留長按選單
        val commaKey = layout[3][1]
        assertTrue(
            commaKey.appearance is KeyDef.Appearance.Text &&
                commaKey.appearance !is KeyDef.Appearance.ImageText
        )
        assertEquals(",", (commaKey.appearance as KeyDef.Appearance.Text).displayText)
        assertTrue(commaKey.popup?.any { it is KeyDef.Popup.Menu } == true)
    }
}
