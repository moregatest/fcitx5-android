/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import androidx.annotation.Keep
import androidx.core.view.allViews
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.core.InputMethodEntry
import org.fcitx.fcitx5.android.core.KeyState
import org.fcitx.fcitx5.android.core.KeyStates
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.data.prefs.ManagedPreference
import org.fcitx.fcitx5.android.data.theme.Theme
import org.fcitx.fcitx5.android.input.popup.PopupAction
import splitties.views.imageResource

@SuppressLint("ViewConstructor")
class TextKeyboard(
    context: Context,
    theme: Theme
) : BaseKeyboard(context, theme, Layout) {

    enum class CapsState { None, Once, Lock }

    companion object {
        const val Name = "Text"

        // 比照中文 41 鍵大千配置：右側 11.0% 形成直向對齊功能欄（右上 ⌫、第 2 排 ?、第 3 排 !）
        const val ROW1_LETTER_WIDTH = 0.089f
        const val ROW2_LETTER_WIDTH = 0.099f
        const val ROW2_CENTER_LETTER_WIDTH = 0.098f
        const val ROW3_CAPS_WIDTH = 0.134f
        const val ROW3_LETTER_WIDTH = 0.108f
        const val RIGHT_COL_WIDTH = 0.110f

        private fun rightSideSymbolKey(
            symbol: String,
            alternatives: Array<String>
        ): KeyDef = KeyDef(
            appearance = KeyDef.Appearance.Text(
                displayText = symbol,
                textSize = 20f,
                percentWidth = RIGHT_COL_WIDTH,
                variant = KeyDef.Appearance.Variant.Alternative
            ),
            behaviors = setOf(
                KeyDef.Behavior.Press(KeyAction.FcitxKeyAction(symbol))
            ),
            popup = arrayOf(
                KeyDef.Popup.Preview(symbol),
                KeyDef.Popup.Keyboard.Explicit(alternatives)
            )
        )

        // 比照中文大千底列（D3）：純淨逗號鍵帽消除笑臉重疊，保留長按 Emoji／常用語／Unicode 選單
        private fun cleanCommaKey(): KeyDef = KeyDef(
            appearance = KeyDef.Appearance.Text(
                displayText = ",",
                textSize = 23f,
                percentWidth = 0.1f,
                variant = KeyDef.Appearance.Variant.Alternative
            ),
            behaviors = setOf(
                KeyDef.Behavior.Press(KeyAction.FcitxKeyAction(","))
            ),
            popup = arrayOf(
                KeyDef.Popup.Preview(","),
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

        val Layout: List<List<KeyDef>> = listOf(
            // 第 1 排（11 鍵：Q–P 各 0.089 ＋ 右上角 Backspace 0.110 ＝ 1.000）
            listOf(
                AlphabetKey("Q", "1", ROW1_LETTER_WIDTH),
                AlphabetKey("W", "2", ROW1_LETTER_WIDTH),
                AlphabetKey("E", "3", ROW1_LETTER_WIDTH),
                AlphabetKey("R", "4", ROW1_LETTER_WIDTH),
                AlphabetKey("T", "5", ROW1_LETTER_WIDTH),
                AlphabetKey("Y", "6", ROW1_LETTER_WIDTH),
                AlphabetKey("U", "7", ROW1_LETTER_WIDTH),
                AlphabetKey("I", "8", ROW1_LETTER_WIDTH),
                AlphabetKey("O", "9", ROW1_LETTER_WIDTH),
                AlphabetKey("P", "0", ROW1_LETTER_WIDTH),
                BackspaceKey(percentWidth = RIGHT_COL_WIDTH)
            ),
            // 第 2 排（10 鍵：A–L 均分 0.890 保持標準 QWERTY 中心對齊 ＋ 右側 ? 0.110 ＝ 1.000）
            listOf(
                AlphabetKey("A", "@", ROW2_LETTER_WIDTH),
                AlphabetKey("S", "*", ROW2_LETTER_WIDTH),
                AlphabetKey("D", "+", ROW2_LETTER_WIDTH),
                AlphabetKey("F", "-", ROW2_LETTER_WIDTH),
                AlphabetKey("G", "=", ROW2_CENTER_LETTER_WIDTH),
                AlphabetKey("H", "/", ROW2_LETTER_WIDTH),
                AlphabetKey("J", "#", ROW2_LETTER_WIDTH),
                AlphabetKey("K", "(", ROW2_LETTER_WIDTH),
                AlphabetKey("L", ")", ROW2_LETTER_WIDTH),
                rightSideSymbolKey("?", arrayOf("'", "\"", ":", ";", "/", "-", "_"))
            ),
            // 第 3 排（9 鍵：Caps 0.134 ＋ Z–M 各 0.108 ＋ 右側 ! 0.110 ＝ 1.000）
            listOf(
                CapsKey(percentWidth = ROW3_CAPS_WIDTH),
                AlphabetKey("Z", "'", ROW3_LETTER_WIDTH),
                AlphabetKey("X", ":", ROW3_LETTER_WIDTH),
                AlphabetKey("C", "\"", ROW3_LETTER_WIDTH),
                AlphabetKey("V", "?", ROW3_LETTER_WIDTH),
                AlphabetKey("B", "!", ROW3_LETTER_WIDTH),
                AlphabetKey("N", "~", ROW3_LETTER_WIDTH),
                AlphabetKey("M", "\\", ROW3_LETTER_WIDTH),
                rightSideSymbolKey("!", arrayOf("(", ")", "@", "#", "&", "*"))
            ),
            // 第 4 排（底列功能控制，與中文大千底列一致）
            listOf(
                LayoutSwitchKey("?123", ""),
                cleanCommaKey(),
                LanguageKey(),
                SpaceKey(),
                SymbolKey(".", 0.1f, KeyDef.Appearance.Variant.Alternative),
                ReturnKey()
            )
        )
    }

    val caps: ImageKeyView by lazy { findViewById(R.id.button_caps) }
    val backspace: ImageKeyView by lazy { findViewById(R.id.button_backspace) }
    val quickphrase: ImageKeyView by lazy { findViewById(R.id.button_quickphrase) }
    val lang: ImageKeyView by lazy { findViewById(R.id.button_lang) }
    val space: TextKeyView by lazy { findViewById(R.id.button_space) }
    val `return`: ImageKeyView by lazy { findViewById(R.id.button_return) }

    private val showLangSwitchKey = AppPrefs.getInstance().keyboard.showLangSwitchKey

    @Keep
    private val showLangSwitchKeyListener = ManagedPreference.OnChangeListener<Boolean> { _, v ->
        updateLangSwitchKey(v)
    }

    private val keepLettersUppercase by AppPrefs.getInstance().keyboard.keepLettersUppercase

    init {
        updateLangSwitchKey(showLangSwitchKey.getValue())
        showLangSwitchKey.registerOnChangeListener(showLangSwitchKeyListener)
    }

    private val textKeys: List<TextKeyView> by lazy {
        allViews.filterIsInstance(TextKeyView::class.java).toList()
    }

    private var capsState: CapsState = CapsState.None

    private fun transformAlphabet(c: String): String {
        return when (capsState) {
            CapsState.None -> c.lowercase()
            else -> c.uppercase()
        }
    }

    private var punctuationMapping: Map<String, String> = mapOf()
    private fun transformPunctuation(p: String) = punctuationMapping.getOrDefault(p, p)

    override fun onAction(action: KeyAction, source: KeyActionListener.Source) {
        var transformed = action
        when (action) {
            is KeyAction.FcitxKeyAction -> when (source) {
                KeyActionListener.Source.Keyboard -> {
                    when (capsState) {
                        CapsState.None -> {
                            transformed = action.copy(act = action.act.lowercase())
                        }
                        CapsState.Once -> {
                            transformed = action.copy(
                                act = action.act.uppercase(),
                                states = KeyStates(KeyState.Virtual, KeyState.Shift)
                            )
                            switchCapsState()
                        }
                        CapsState.Lock -> {
                            transformed = action.copy(
                                act = action.act.uppercase(),
                                states = KeyStates(KeyState.Virtual, KeyState.CapsLock)
                            )
                        }
                    }
                }
                KeyActionListener.Source.Popup -> {
                    if (capsState == CapsState.Once) {
                        switchCapsState()
                    }
                }
            }
            is KeyAction.CapsAction -> switchCapsState(action.lock)
            else -> {}
        }
        super.onAction(transformed, source)
    }

    override fun onAttach() {
        capsState = CapsState.None
        updateCapsButtonIcon()
        updateAlphabetKeys()
    }

    override fun onReturnDrawableUpdate(returnDrawable: Int) {
        `return`.img.imageResource = returnDrawable
    }

    override fun onPunctuationUpdate(mapping: Map<String, String>) {
        punctuationMapping = mapping
        updatePunctuationKeys()
    }

    override fun onInputMethodUpdate(ime: InputMethodEntry) {
        space.mainText.text = buildString {
            append(ime.displayName)
            ime.subMode.run { label.ifEmpty { name.ifEmpty { null } } }?.let { append(" ($it)") }
        }
        if (capsState != CapsState.None) {
            switchCapsState()
        }
    }

    private fun transformPopupPreview(c: String): String {
        if (c.length != 1) return c
        if (c[0].isLetter()) return transformAlphabet(c)
        return transformPunctuation(c)
    }

    override fun onPopupAction(action: PopupAction) {
        val newAction = when (action) {
            is PopupAction.PreviewAction -> action.copy(content = transformPopupPreview(action.content))
            is PopupAction.PreviewUpdateAction -> action.copy(content = transformPopupPreview(action.content))
            is PopupAction.ShowKeyboardAction -> {
                when (action.keyboard) {
                    is KeyDef.Popup.Keyboard.Preset -> {
                        val label = action.keyboard.label
                        if (label.length == 1 && label[0].isLetter())
                            action.copy(
                                keyboard = action.keyboard.copy(label = transformAlphabet(label))
                            )
                        else action
                    }
                    is KeyDef.Popup.Keyboard.Explicit -> action
                }
            }
            else -> action
        }
        super.onPopupAction(newAction)
    }

    private fun switchCapsState(lock: Boolean = false) {
        capsState =
            if (lock) {
                when (capsState) {
                    CapsState.Lock -> CapsState.None
                    else -> CapsState.Lock
                }
            } else {
                when (capsState) {
                    CapsState.None -> CapsState.Once
                    else -> CapsState.None
                }
            }
        updateCapsButtonIcon()
        updateAlphabetKeys()
    }

    private fun updateCapsButtonIcon() {
        caps.img.apply {
            imageResource = when (capsState) {
                CapsState.None -> R.drawable.ic_capslock_none
                CapsState.Once -> R.drawable.ic_capslock_once
                CapsState.Lock -> R.drawable.ic_capslock_lock
            }
        }
    }

    private fun updateLangSwitchKey(visible: Boolean) {
        lang.visibility = if (visible) View.VISIBLE else View.GONE
    }

    private fun updateAlphabetKeys() {
        textKeys.forEach {
            if (it.def !is KeyDef.Appearance.AltText) return@forEach
            it.mainText.text = it.def.displayText.let { str ->
                if (str.length != 1 || !str[0].isLetter()) return@forEach
                if (keepLettersUppercase) str.uppercase() else transformAlphabet(str)
            }
        }
    }

    private fun updatePunctuationKeys() {
        textKeys.forEach {
            if (it is AltTextKeyView) {
                it.def as KeyDef.Appearance.AltText
                it.altText.text = transformPunctuation(it.def.altText)
            } else {
                it.def as KeyDef.Appearance.Text
                it.mainText.text = it.def.displayText.let { str ->
                    if (str.isEmpty() || str[0].run { isLetter() || isWhitespace() }) return@forEach
                    transformPunctuation(str)
                }
            }
        }
    }

}