/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.setup

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import org.fcitx.fcitx5.android.databinding.FragmentSetupBinding
import org.fcitx.fcitx5.android.utils.InputMethodUtil
import org.fcitx.fcitx5.android.utils.serializable

class SetupFragment : Fragment() {

    private var _binding: FragmentSetupBinding? = null
    private val binding get() = _binding!!

    private val page: SetupPage by lazy { requireArguments().serializable(PAGE)!! }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSetupBinding.inflate(inflater, container, false)
        sync()
        return binding.root
    }

    override fun onResume() {
        super.onResume()
        sync()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    fun sync() {
        val b = _binding ?: return
        val host = activity as? SetupActivity ?: return
        val ctx = requireContext()
        val snapshot = host.currentSnapshot

        b.stepIndicator.text = page.getStepLabel()
        b.titleText.text = page.getTitleText(ctx)
        b.hintText.text = page.getHintText(ctx)

        // 步驟 4 縮小圖示騰出空間給試打輸入框
        b.appIcon.visibility = if (page == SetupPage.VoiceAndTry) View.GONE else View.VISIBLE
        b.tryInput.visibility = if (page == SetupPage.VoiceAndTry) View.VISIBLE else View.GONE

        when (page) {
            SetupPage.Enable -> {
                b.statusText.visibility = View.GONE
                val done = snapshot.imeEnabled
                b.actionButton.visibility = if (done) View.GONE else View.VISIBLE
                b.actionButton.text = page.getButtonText()
                b.actionButton.setOnClickListener { InputMethodUtil.startSettingsActivity(ctx) }
                b.doneContainer.visibility = if (done) View.VISIBLE else View.GONE
                b.doneText.text = "已完成：已於系統啟用天音輸入法"
            }

            SetupPage.Select -> {
                b.statusText.visibility = View.GONE
                val done = snapshot.imeSelected
                b.actionButton.visibility = if (done) View.GONE else View.VISIBLE
                b.actionButton.text = page.getButtonText()
                b.actionButton.setOnClickListener { InputMethodUtil.showPicker() }
                b.doneContainer.visibility = if (done) View.VISIBLE else View.GONE
                b.doneText.text = "已完成：已設為預設輸入法"
            }

            SetupPage.RimeSetup -> {
                val pluginMark = if (snapshot.rimePluginInstalled) "✓" else "✗"
                val configMark = if (snapshot.rimeConfigReady) "✓" else "○"
                val imMark = if (snapshot.rimeEnabledInFcitx) "✓" else "○"
                b.statusText.visibility = View.VISIBLE
                b.statusText.text = buildString {
                    append("$pluginMark 官方 RIME 外掛：")
                    append(if (snapshot.rimePluginInstalled) "已安裝\n" else "未安裝（請先安裝官方 fcitx5-android-rime 外掛）\n")
                    append("$configMark 天音台灣詞庫：")
                    append(if (snapshot.rimeConfigReady) "已就緒（萌典成語＋台灣雙讀音）\n" else "待寫入內建詞庫\n")
                    append("$imMark 中州韻台灣注音：")
                    append(if (snapshot.rimeEnabledInFcitx) "已加入啟用清單" else "尚未加入啟用清單")
                }

                val done = snapshot.isRimeReady
                b.actionButton.visibility = if (done) View.GONE else View.VISIBLE
                b.actionButton.text = if (snapshot.rimePluginInstalled) {
                    page.getButtonText()
                } else {
                    "重新檢查 RIME 外掛狀態"
                }
                b.actionButton.setOnClickListener {
                    host.runRimeOneClickBootstrap()
                }
                b.doneContainer.visibility = if (done) View.VISIBLE else View.GONE
                b.doneText.text = "已完成：台灣注音與雙讀音詞庫已就緒"
            }

            SetupPage.VoiceAndTry -> {
                b.statusText.visibility = View.GONE
                val granted = snapshot.recordAudioGranted
                b.actionButton.visibility = if (granted) View.GONE else View.VISIBLE
                b.actionButton.text = page.getButtonText()
                b.actionButton.setOnClickListener { host.requestRecordAudioPermissionFromSetup() }
                b.doneContainer.visibility = if (granted) View.VISIBLE else View.GONE
                b.doneText.text = "已完成：麥克風語音權限已授權"
            }
        }
    }

    companion object {
        const val PAGE = "page"
    }
}
