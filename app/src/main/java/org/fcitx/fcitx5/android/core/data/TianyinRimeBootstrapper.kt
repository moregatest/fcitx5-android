/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Tianyin IME Contributors
 */
package org.fcitx.fcitx5.android.core.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import org.fcitx.fcitx5.android.core.FcitxAPI
import timber.log.Timber
import java.io.File

/**
 * 天音輸入法開箱 RIME 詞庫與台灣注音自動初始化器
 * 將 APK 內建 assets/tianyin_rime/ 的 YAML 設定與詞庫安全落地至 App 專屬外部資料目錄（絕不觸碰 userdb 目錄）
 */
object TianyinRimeBootstrapper {

    const val ASSETS_RIME_DIR = "tianyin_rime"
    const val RIME_IM_ID = "rime"
    const val ENGLISH_IM_ID = "keyboard-us"

    val REQUIRED_CONFIG_FILES = listOf(
        "bopomofo_tw.custom.yaml",
        "taiwan_idioms.dict.yaml",
        "taiwan_moedict_chars.dict.yaml"
    )

    data class BootstrapResult(
        val copiedCount: Int,
        val totalBundledCount: Int,
        val targetDir: File
    )

    fun rimeDataDir(context: Context): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        return File(base, "data/rime")
    }

    /**
     * 將 APK 內建的天音 RIME 設定與詞庫安全複製至 App 專屬目錄；
     * 預設僅補齊缺少的檔案，forceUpdateConfigs=true 時更新靜態 .yaml 檔，永遠保留 userdb 目錄。
     */
    fun ensureRimeConfigInstalled(
        context: Context,
        forceUpdateConfigs: Boolean = false
    ): BootstrapResult {
        val targetDir = rimeDataDir(context)
        if (!targetDir.exists()) {
            targetDir.mkdirs()
        }
        val bundled = runCatching {
            context.assets.list(ASSETS_RIME_DIR)?.filter { it.endsWith(".yaml") }.orEmpty()
        }.getOrDefault(emptyList())

        var copied = 0
        for (name in bundled) {
            val dest = File(targetDir, name)
            if (!forceUpdateConfigs && dest.exists() && dest.length() > 0L) {
                continue
            }
            runCatching {
                context.assets.open("$ASSETS_RIME_DIR/$name").use { input ->
                    dest.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                copied++
            }.onFailure {
                Timber.w(it, "Failed to copy bundled RIME config: $name")
            }
        }
        if (copied > 0) {
            Timber.i("TianyinRimeBootstrapper copied $copied/${bundled.size} YAML files to ${targetDir.absolutePath}")
        }
        return BootstrapResult(copied, bundled.size, targetDir)
    }

    /**
     * 檢查是否已安裝 RIME 外掛（含除錯版白名單支援之官方 RIME 插件）
     */
    fun isRimePluginInstalled(context: Context): Boolean {
        val detected = runCatching {
            DataManager.detectPlugins().loaded.any { it.name == RIME_IM_ID }
        }.getOrDefault(false)
        if (detected) return true
        return runCatching {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    DataManager.OFFICIAL_RIME_PLUGIN_PACKAGE,
                    PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(DataManager.OFFICIAL_RIME_PLUGIN_PACKAGE, 0)
            }
            true
        }.getOrDefault(false)
    }

    /**
     * 檢查天音核心 RIME 設定與詞庫是否均已落地
     */
    fun isRimeConfigReady(context: Context): Boolean {
        val dir = rimeDataDir(context)
        return REQUIRED_CONFIG_FILES.all { name ->
            val f = File(dir, name)
            f.exists() && f.length() > 0L
        }
    }

    /**
     * 檢查 Fcitx5 啟用輸入法清單是否已包含中州韻（rime）
     */
    suspend fun isRimeEnabledInFcitx(fcitx: FcitxAPI): Boolean {
        return runCatching {
            fcitx.enabledIme().any { it.uniqueName == RIME_IM_ID }
        }.getOrDefault(false)
    }

    /**
     * 一鍵將中州韻（rime）加入 Fcitx5 輸入法清單首位（保留 keyboard-us 方便中英切換）並切換啟用
     */
    suspend fun enableRimeAsDefaultInputMethod(fcitx: FcitxAPI): Boolean {
        return runCatching {
            val available = fcitx.availableIme().map { it.uniqueName }.toSet()
            val current = fcitx.enabledIme().map { it.uniqueName }
            if (RIME_IM_ID !in available && RIME_IM_ID !in current) {
                Timber.w("RIME input method not available yet in Fcitx5")
                return false
            }
            val ordered = linkedSetOf(RIME_IM_ID)
            current.forEach { ordered.add(it) }
            if (ENGLISH_IM_ID in available || ENGLISH_IM_ID in current) {
                ordered.add(ENGLISH_IM_ID)
            }
            fcitx.setEnabledIme(ordered.toTypedArray())
            fcitx.activateIme(RIME_IM_ID)
            true
        }.onFailure {
            Timber.w(it, "Failed to enable RIME as default input method")
        }.getOrDefault(false)
    }
}
