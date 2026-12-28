/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Tianyin IME Contributors
 */
package org.fcitx.fcitx5.android.input.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.view.View
import androidx.annotation.Keep
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.core.InputMethodEntry
import org.fcitx.fcitx5.android.core.ScancodeMapping
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.data.prefs.ManagedPreference
import org.fcitx.fcitx5.android.data.theme.Theme
import org.fcitx.fcitx5.android.input.keyboard.KeyDef.Appearance.Variant
import splitties.views.imageResource

/**
 * 天音 41 鍵標準大千注音鍵盤（4 排注音＋1 排底列功能控制，共 5 排）
 * 所有注音與聲調鍵均以小寫 ASCII 透過 FcitxKeyAction 送往 RIME bopomofo_tw，
 * 查硬體掃描碼時以大寫查詢以保留非 0 Scancode，且絕不受大寫狀態干擾。
 */
@SuppressLint("ViewConstructor")
class BopomofoDaqianKeyboard(
    context: Context,
    theme: Theme
) : BaseKeyboard(context, theme, Layout) {

    companion object {
        const val Name = "BopomofoDaqian"

        private fun fcitxDaqianAction(asciiCode: String): KeyAction.FcitxKeyAction {
            val scancode = ScancodeMapping.charToScancode(
                BopomofoDaqianLayout.scancodeLookupChar(asciiCode)
            )
            return KeyAction.FcitxKeyAction(act = asciiCode, code = scancode)
        }

        private fun daqianKey(spec: DaqianKeySpec, percentWidth: Float): KeyDef {
            val variant = if (spec.isTone) Variant.Alternative else Variant.Normal
            val textStyle = if (spec.isTone) Typeface.BOLD else Typeface.NORMAL
            val textSize = if (spec.isTone) {
                BopomofoDaqianLayout.TONE_TEXT_SIZE_SP
            } else {
                BopomofoDaqianLayout.BOPOMOFO_TEXT_SIZE_SP
            }
            return KeyDef(
                appearance = KeyDef.Appearance.Text(
                    displayText = spec.label,
                    textSize = textSize,
                    textStyle = textStyle,
                    percentWidth = percentWidth,
                    variant = variant
                ),
                behaviors = setOf(
                    KeyDef.Behavior.Press(fcitxDaqianAction(spec.asciiCode))
                ),
                popup = arrayOf(
                    KeyDef.Popup.Preview(spec.label)
                )
            )
        }

        // 第 2–4 排右側預設半形標點鍵（走安全 CommitAction 直接輸出半形且不丟組字；長按提供對應全形與延伸標點）
        private fun sidePunctKey(symbol: String, percentWidth: Float): KeyDef {
            val popupList = mutableListOf<KeyDef.Popup>(KeyDef.Popup.Preview(symbol))
            BopomofoDaqianLayout.rightSidePunctPopups[symbol]?.let { alternatives ->
                popupList.add(KeyDef.Popup.Keyboard.Explicit(alternatives))
            }
            return KeyDef(
                appearance = KeyDef.Appearance.Text(
                    displayText = symbol,
                    textSize = BopomofoDaqianLayout.RIGHT_PUNCT_TEXT_SIZE_SP,
                    percentWidth = percentWidth,
                    variant = Variant.Alternative
                ),
                behaviors = setOf(
                    KeyDef.Behavior.Press(KeyAction.CommitAction(symbol))
                ),
                popup = popupList.toTypedArray()
            )
        }

        // 底列中文逗號鍵（D3：改純淨 Text 消除笑臉副標重疊，保留長按 Emoji／常用語／Unicode 選單；送 RIME '<' 不丟前文）
        private fun zhCommaKey(): KeyDef = KeyDef(
            appearance = KeyDef.Appearance.Text(
                displayText = "，",
                textSize = BopomofoDaqianLayout.BOTTOM_PUNCT_TEXT_SIZE_SP,
                percentWidth = 0.1f,
                variant = Variant.Alternative
            ),
            behaviors = setOf(
                KeyDef.Behavior.Press(
                    fcitxDaqianAction(BopomofoDaqianLayout.RIME_FULLWIDTH_COMMA_KEY)
                )
            ),
            popup = arrayOf(
                KeyDef.Popup.Preview("，"),
                KeyDef.Popup.Menu(
                    arrayOf(
                        KeyDef.Popup.Menu.Item(
                            "Emoji",
                            R.drawable.ic_baseline_tag_faces_24,
                            KeyAction.PickerSwitchAction()
                        ),
                        KeyDef.Popup.Menu.Item(
                            "QuickPhrase",
                            R.drawable.ic_baseline_format_quote_24,
                            KeyAction.QuickPhraseAction
                        ),
                        KeyDef.Popup.Menu.Item(
                            "Unicode",
                            R.drawable.ic_logo_unicode,
                            KeyAction.UnicodeAction
                        )
                    )
                )
            )
        )

        // 底列中文句號鍵：送 RIME 原生 '>' 鍵碼輸出全形「。」且保留前文；長按提供常用繁體中文標點（含雙字「……」）
        private fun zhPeriodKey(): KeyDef = KeyDef(
            appearance = KeyDef.Appearance.Text(
                displayText = "。",
                textSize = BopomofoDaqianLayout.BOTTOM_PUNCT_TEXT_SIZE_SP,
                percentWidth = 0.1f,
                variant = Variant.Alternative
            ),
            behaviors = setOf(
                KeyDef.Behavior.Press(
                    fcitxDaqianAction(BopomofoDaqianLayout.RIME_FULLWIDTH_PERIOD_KEY)
                )
            ),
            popup = arrayOf(
                KeyDef.Popup.Preview("。"),
                KeyDef.Popup.Keyboard.Explicit(BopomofoDaqianLayout.periodPopupItems)
            )
        )

        val Layout: List<List<KeyDef>> = listOf(
            // 第 1 排（12 鍵：11 注音／聲調各 0.082 ＋ 右上角 Backspace 0.098 ＝ 1.000）
            BopomofoDaqianLayout.rows[0].map { daqianKey(it, BopomofoDaqianLayout.GRID_COL_WIDTH) } +
                listOf(BackspaceKey(percentWidth = BopomofoDaqianLayout.GRID_LAST_COL_WIDTH)),
            // 第 2 排（12 鍵：10 注音各 0.082 嚴格對齊排 1 欄 1–10 ＋ 右側半形標點「/」「?」）
            BopomofoDaqianLayout.rows[1].map { daqianKey(it, BopomofoDaqianLayout.GRID_COL_WIDTH) } +
                listOf(
                    sidePunctKey(BopomofoDaqianLayout.rightSidePunctRows[0].first, BopomofoDaqianLayout.GRID_COL_WIDTH),
                    sidePunctKey(BopomofoDaqianLayout.rightSidePunctRows[0].second, BopomofoDaqianLayout.GRID_LAST_COL_WIDTH)
                ),
            // 第 3 排（12 鍵：10 注音各 0.082 嚴格對齊排 1 欄 1–10 ＋ 右側半形標點「:」「!」）
            BopomofoDaqianLayout.rows[2].map { daqianKey(it, BopomofoDaqianLayout.GRID_COL_WIDTH) } +
                listOf(
                    sidePunctKey(BopomofoDaqianLayout.rightSidePunctRows[1].first, BopomofoDaqianLayout.GRID_COL_WIDTH),
                    sidePunctKey(BopomofoDaqianLayout.rightSidePunctRows[1].second, BopomofoDaqianLayout.GRID_LAST_COL_WIDTH)
                ),
            // 第 4 排（12 鍵：10 注音各 0.082 嚴格對齊排 1 欄 1–10 ＋ 右側半形標點「(」「)」）
            BopomofoDaqianLayout.rows[3].map { daqianKey(it, BopomofoDaqianLayout.GRID_COL_WIDTH) } +
                listOf(
                    sidePunctKey(BopomofoDaqianLayout.rightSidePunctRows[2].first, BopomofoDaqianLayout.GRID_COL_WIDTH),
                    sidePunctKey(BopomofoDaqianLayout.rightSidePunctRows[2].second, BopomofoDaqianLayout.GRID_LAST_COL_WIDTH)
                ),
            // 第 5 排（底列功能控制）
            listOf(
                LayoutSwitchKey("?123", "", percentWidth = 0.15f),
                zhCommaKey(),
                LanguageKey(),
                SpaceKey(),
                zhPeriodKey(),
                ReturnKey(percentWidth = 0.15f)
            )
        )
    }

    val backspace: ImageKeyView by lazy { findViewById(R.id.button_backspace) }
    val lang: ImageKeyView by lazy { findViewById(R.id.button_lang) }
    val space: TextKeyView by lazy { findViewById(R.id.button_space) }
    val `return`: ImageKeyView by lazy { findViewById(R.id.button_return) }

    private val showLangSwitchKey = AppPrefs.getInstance().keyboard.showLangSwitchKey

    @Keep
    private val showLangSwitchKeyListener = ManagedPreference.OnChangeListener<Boolean> { _, v ->
        updateLangSwitchKey(v)
    }

    init {
        updateLangSwitchKey(showLangSwitchKey.getValue())
        showLangSwitchKey.registerOnChangeListener(showLangSwitchKeyListener)
    }

    override fun onAction(action: KeyAction, source: KeyActionListener.Source) {
        // 長按「。」彈出選單送出的標點（含雙字「……」）統一轉為安全 CommitAction，不走單字元 FcitxKeyAction
        val transformed = if (
            source == KeyActionListener.Source.Popup && action is KeyAction.FcitxKeyAction
        ) {
            KeyAction.CommitAction(action.act)
        } else {
            action
        }
        super.onAction(transformed, source)
    }

    override fun onReturnDrawableUpdate(returnDrawable: Int) {
        `return`.img.imageResource = returnDrawable
    }

    override fun onInputMethodUpdate(ime: InputMethodEntry) {
        space.mainText.text = buildString {
            append(ime.displayName)
            ime.subMode.run { label.ifEmpty { name.ifEmpty { null } } }?.let { append(" ($it)") }
        }
    }

    private fun updateLangSwitchKey(visible: Boolean) {
        lang.visibility = if (visible) View.VISIBLE else View.GONE
    }
}
