/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2023 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input.keyboard

import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import androidx.transition.Slide
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.core.Action
import org.fcitx.fcitx5.android.core.CapabilityFlag
import org.fcitx.fcitx5.android.core.CapabilityFlags
import org.fcitx.fcitx5.android.core.InputMethodEntry
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.input.bar.KawaiiBarComponent
import org.fcitx.fcitx5.android.input.broadcast.InputBroadcastReceiver
import org.fcitx.fcitx5.android.input.broadcast.ReturnKeyDrawableComponent
import org.fcitx.fcitx5.android.input.dependency.fcitx
import org.fcitx.fcitx5.android.input.dependency.inputMethodService
import org.fcitx.fcitx5.android.input.dependency.theme
import org.fcitx.fcitx5.android.input.picker.PickerWindow
import org.fcitx.fcitx5.android.input.popup.PopupActionListener
import org.fcitx.fcitx5.android.input.popup.PopupComponent
import org.fcitx.fcitx5.android.input.wm.EssentialWindow
import org.fcitx.fcitx5.android.input.wm.InputWindow
import org.fcitx.fcitx5.android.input.wm.InputWindowManager
import org.mechdancer.dependency.manager.must
import splitties.views.dsl.core.add
import splitties.views.dsl.core.frameLayout
import splitties.views.dsl.core.lParams
import splitties.views.dsl.core.matchParent

class KeyboardWindow : InputWindow.SimpleInputWindow<KeyboardWindow>(), EssentialWindow,
    InputBroadcastReceiver {

    private val service by manager.inputMethodService()
    private val fcitx by manager.fcitx()
    private val theme by manager.theme()
    private val commonKeyActionListener: CommonKeyActionListener by manager.must()
    private val windowManager: InputWindowManager by manager.must()
    private val popup: PopupComponent by manager.must()
    private val bar: KawaiiBarComponent by manager.must()
    private val returnKeyDrawable: ReturnKeyDrawableComponent by manager.must()

    companion object : EssentialWindow.Key

    override val key: EssentialWindow.Key
        get() = KeyboardWindow

    override fun enterAnimation(lastWindow: InputWindow) = Slide().apply {
        slideEdge = Gravity.BOTTOM
    }.takeIf {
        // disable animation switching between picker
        lastWindow !is PickerWindow
    }

    override fun exitAnimation(nextWindow: InputWindow) =
        super.exitAnimation(nextWindow).takeIf {
            // disable animation switching between picker
            nextWindow !is PickerWindow
        }

    private lateinit var keyboardView: FrameLayout

    private val keyboards: HashMap<String, BaseKeyboard> by lazy {
        hashMapOf(
            TextKeyboard.Name to TextKeyboard(context, theme),
            BopomofoDaqianKeyboard.Name to BopomofoDaqianKeyboard(context, theme),
            NumberKeyboard.Name to NumberKeyboard(context, theme)
        )
    }
    private var currentKeyboardName = ""
    private var lastSymbolType: String by AppPrefs.getInstance().internal.lastSymbolLayout
    private var currentEditorInfo: EditorInfo? = null
    private var currentCapFlags: CapabilityFlags = CapabilityFlags.DefaultFlags
    private var currentIme: InputMethodEntry? = null
    private var isRimeAsciiMode: Boolean = false
    private val switchCoordinator = KeyboardLayoutSwitchCoordinator(
        primaryTextName = TextKeyboard.Name,
        daqianName = BopomofoDaqianKeyboard.Name
    )

    private val currentKeyboard: BaseKeyboard? get() = keyboards[currentKeyboardName]

    private fun resolvePrimaryTextLayout(): String {
        val ime = currentIme ?: fcitx.runImmediately { inputMethodEntryCached }
        val info = currentEditorInfo
        val useDaqian = info != null && BopomofoDaqianLayout.shouldUseDaqianLayout(
            imeUniqueName = ime.uniqueName,
            subModeName = ime.subMode.name,
            subModeLabel = ime.subMode.label,
            inputType = info.inputType,
            imeOptions = info.imeOptions,
            isCapabilityPassword = currentCapFlags.has(CapabilityFlag.Password),
            isCapabilityAlpha = currentCapFlags.has(CapabilityFlag.Alpha),
            isAsciiModeFromStatus = isRimeAsciiMode
        )
        return if (useDaqian) BopomofoDaqianKeyboard.Name else TextKeyboard.Name
    }

    private val keyActionListener = KeyActionListener { it, source ->
        if (it is KeyAction.LayoutSwitchAction) {
            switchLayout(it.act)
        } else {
            commonKeyActionListener.listener.onKeyAction(it, source)
        }
    }

    private val popupActionListener: PopupActionListener by lazy {
        popup.listener
    }

    // This will be called EXACTLY ONCE
    override fun onCreateView(): View {
        keyboardView = context.frameLayout(R.id.keyboard_view)
        attachLayout(TextKeyboard.Name)
        return keyboardView
    }

    private fun detachCurrentLayout() {
        currentKeyboard?.also {
            it.onDetach()
            keyboardView.removeView(it)
            it.keyActionListener = null
            it.popupActionListener = null
        }
    }

    private fun attachLayout(target: String) {
        currentKeyboardName = target
        currentKeyboard?.let {
            it.keyActionListener = keyActionListener
            it.popupActionListener = popupActionListener
            keyboardView.apply { add(it, lParams(matchParent, matchParent)) }
            it.onAttach()
            it.onReturnDrawableUpdate(returnKeyDrawable.resourceId)
            it.onInputMethodUpdate(fcitx.runImmediately { inputMethodEntryCached })
        }
    }

    fun switchLayout(to: String, remember: Boolean = true) {
        val rawTarget = to.ifEmpty { lastSymbolType }
        val requestGen = switchCoordinator.requestSwitch(rawTarget)
        scheduleLayoutCommit(requestGen, remember)
    }

    private fun scheduleLayoutCommit(requestGen: Long, remember: Boolean) {
        ContextCompat.getMainExecutor(service).execute {
            // 執行當下才依最新欄位與輸入法重新解析，丟棄已過期的排隊切換請求
            val target = switchCoordinator.resolveOnExecute(requestGen, ::resolvePrimaryTextLayout)
                ?: return@execute
            if (keyboards.containsKey(target)) {
                if (remember && !switchCoordinator.isPrimaryText(target)) {
                    lastSymbolType = target
                }
                if (target == currentKeyboardName) return@execute
                detachCurrentLayout()
                attachLayout(target)
                if (windowManager.isAttached(this)) {
                    notifyBarLayoutChanged()
                }
            } else {
                if (remember) {
                    lastSymbolType = PickerWindow.Key.Symbol.name
                }
                windowManager.attachWindow(PickerWindow.Key.Symbol)
            }
        }
    }

    override fun onStartInput(info: EditorInfo, capFlags: CapabilityFlags) {
        currentEditorInfo = info
        currentCapFlags = capFlags
        val targetLayout = when (info.inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_NUMBER -> NumberKeyboard.Name
            InputType.TYPE_CLASS_PHONE -> NumberKeyboard.Name
            else -> TextKeyboard.Name
        }
        switchLayout(targetLayout, remember = false)
    }

    override fun onImeUpdate(ime: InputMethodEntry) {
        currentIme = ime
        if (ime.uniqueName != "rime") {
            isRimeAsciiMode = false
        }
        val reevalGen = switchCoordinator.requestPrimaryReevaluateIfApplicable()
        if (reevalGen != null) {
            scheduleLayoutCommit(reevalGen, remember = false)
        }
        currentKeyboard?.onInputMethodUpdate(ime)
    }

    override fun onStatusAreaUpdate(actions: Array<Action>) {
        val ime = currentIme ?: fcitx.runImmediately { inputMethodEntryCached }
        if (ime.uniqueName != "rime") return
        // RIME 外掛實際註冊之精確動作名為 fcitx-rime-im；缺項時不覆蓋既有判斷
        val rimeImAction = actions.firstOrNull { it.name == "fcitx-rime-im" } ?: return
        val label = rimeImAction.shortText.trim().lowercase()
        val asciiActive = label == "a" || label == "ａ" || label == "西文" || label == "en"
        if (asciiActive != isRimeAsciiMode) {
            isRimeAsciiMode = asciiActive
            switchCoordinator.requestPrimaryReevaluateIfApplicable()?.let { gen ->
                scheduleLayoutCommit(gen, remember = false)
            }
        }
    }

    override fun onPunctuationUpdate(mapping: Map<String, String>) {
        currentKeyboard?.onPunctuationUpdate(mapping)
    }

    override fun onReturnKeyDrawableUpdate(resourceId: Int) {
        currentKeyboard?.onReturnDrawableUpdate(resourceId)
    }

    override fun onAttached() {
        currentKeyboard?.let {
            it.keyActionListener = keyActionListener
            it.popupActionListener = popupActionListener
            it.onAttach()
        }
        notifyBarLayoutChanged()
    }

    override fun onDetached() {
        currentKeyboard?.let {
            it.onDetach()
            it.keyActionListener = null
            it.popupActionListener = null
        }
        popup.dismissAll()
    }

    // Call this when
    // 1) the keyboard window was newly attached
    // 2) currently keyboard window is attached and switchLayout was used
    private fun notifyBarLayoutChanged() {
        bar.onKeyboardLayoutSwitched(currentKeyboardName == NumberKeyboard.Name)
    }
}