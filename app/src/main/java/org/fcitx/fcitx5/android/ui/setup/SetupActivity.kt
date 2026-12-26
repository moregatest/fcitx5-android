/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.setup

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fcitx.fcitx5.android.BuildConfig
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.core.data.TianyinRimeBootstrapper
import org.fcitx.fcitx5.android.daemon.FcitxConnection
import org.fcitx.fcitx5.android.daemon.FcitxDaemon
import org.fcitx.fcitx5.android.databinding.ActivitySetupBinding
import org.fcitx.fcitx5.android.ui.setup.SetupPage.Companion.isLastPage
import org.fcitx.fcitx5.android.utils.InputMethodUtil
import org.fcitx.fcitx5.android.utils.notificationManager

class SetupActivity : FragmentActivity() {

    private lateinit var viewPager: ViewPager2
    private lateinit var skipButton: Button
    private lateinit var prevButton: Button
    private lateinit var nextButton: Button
    private lateinit var fcitx: FcitxConnection

    @Volatile
    var currentSnapshot: SetupSnapshot = SetupSnapshot(
        imeEnabled = false,
        imeSelected = false,
        rimePluginInstalled = false,
        rimeConfigReady = false,
        rimeEnabledInFcitx = false,
        recordAudioGranted = false
    )
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        fcitx = FcitxDaemon.connect(javaClass.name)
        val binding = ActivitySetupBinding.inflate(layoutInflater)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, windowInsets ->
            val sysBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime())
            binding.root.setPadding(
                sysBars.left,
                sysBars.top,
                sysBars.right,
                maxOf(sysBars.bottom, ime.bottom)
            )
            windowInsets
        }
        setContentView(binding.root)
        skipButton = binding.skipButton.apply {
            text = getString(R.string.skip)
            setOnClickListener {
                skippedThisSession = true
                finish()
            }
        }
        prevButton = binding.prevButton.apply {
            text = getString(R.string.prev)
            setOnClickListener { viewPager.currentItem -= 1 }
        }
        nextButton = binding.nextButton.apply {
            setOnClickListener {
                if (!viewPager.currentItem.isLastPage()) {
                    viewPager.currentItem += 1
                } else {
                    finish()
                }
            }
        }
        viewPager = binding.viewpager.apply {
            adapter = Adapter()
            registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
                override fun onPageSelected(position: Int) = updateButtons()
            })
        }

        val forceShow = intent.getBooleanExtra(EXTRA_FORCE_SHOW, false)
        currentSnapshot = readSyncSnapshot(this, rimeEnabledInFcitx = false)
        if (!forceShow) {
            SetupStatusEvaluator.firstIncompleteStep(currentSnapshot)?.let { step ->
                viewPager.setCurrentItem(SetupPage.fromStep(step).ordinal, false)
            }
        }
        updateButtons()
        refreshSnapshotAsync(autoJumpToIncomplete = !forceShow)
        createNotificationChannel()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::fcitx.isInitialized) {
            FcitxDaemon.disconnect(javaClass.name)
        }
    }

    private fun refreshSnapshotAsync(autoJumpToIncomplete: Boolean = false) {
        lifecycleScope.launch {
            val rimeEnabled = runCatching {
                fcitx.runOnReady { TianyinRimeBootstrapper.isRimeEnabledInFcitx(this) }
            }.getOrDefault(false)
            currentSnapshot = readSyncSnapshot(this@SetupActivity, rimeEnabledInFcitx = rimeEnabled)
            if (autoJumpToIncomplete) {
                SetupStatusEvaluator.firstIncompleteStep(currentSnapshot)?.let { step ->
                    val targetIdx = SetupPage.fromStep(step).ordinal
                    if (viewPager.currentItem < targetIdx) {
                        viewPager.setCurrentItem(targetIdx, true)
                    }
                }
            }
            syncVisibleFragments()
            updateButtons()
        }
    }

    fun runRimeOneClickBootstrap() {
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                TianyinRimeBootstrapper.ensureRimeConfigInstalled(
                    this@SetupActivity,
                    forceUpdateConfigs = false
                )
            }
            val pluginInstalled = TianyinRimeBootstrapper.isRimePluginInstalled(this@SetupActivity)
            if (!pluginInstalled) {
                Toast.makeText(
                    this@SetupActivity,
                    "尚未偵測到官方 RIME 外掛，請先安裝 fcitx5-android-rime 外掛",
                    Toast.LENGTH_LONG
                ).show()
                refreshSnapshotAsync()
                return@launch
            }
            val activated = runCatching {
                fcitx.runOnReady {
                    TianyinRimeBootstrapper.enableRimeAsDefaultInputMethod(this)
                }
            }.getOrDefault(false)
            val msg = if (activated) {
                "已就緒！詞庫落地 ${result.copiedCount}/${result.totalBundledCount} 檔，已啟用台灣注音"
            } else {
                "詞庫已寫入，請稍候重試或於輸入法清單加入中州韻"
            }
            Toast.makeText(this@SetupActivity, msg, Toast.LENGTH_SHORT).show()
            refreshSnapshotAsync()
        }
    }

    fun requestRecordAudioPermissionFromSetup() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            refreshSnapshotAsync()
            return
        }
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_CODE_RECORD_AUDIO)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CODE_RECORD_AUDIO) {
            val granted = grantResults.getOrNull(0) == PackageManager.PERMISSION_GRANTED
            Toast.makeText(
                this,
                if (granted) "麥克風權限已授權，可在下方試打或按 🎤 語音輸入" else "未授權麥克風權限，可稍後於主頁再次授權",
                Toast.LENGTH_SHORT
            ).show()
            refreshSnapshotAsync()
        }
    }

    private fun syncVisibleFragments() {
        supportFragmentManager.fragments.forEach {
            if (it is SetupFragment && it.isAdded) {
                it.sync()
            }
        }
    }

    private fun updateButtons() {
        val coreAllDone = SetupStatusEvaluator.firstIncompleteStep(currentSnapshot) == null
        val isFirstPage = viewPager.currentItem == 0
        val isLastPage = viewPager.currentItem.isLastPage()

        prevButton.visibility = if (isFirstPage) View.GONE else View.VISIBLE
        skipButton.visibility = if (coreAllDone && isLastPage) View.GONE else View.VISIBLE
        nextButton.text = if (isLastPage) "完成並進入設定" else getString(R.string.next)
        nextButton.visibility = View.VISIBLE
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        refreshSnapshotAsync(autoJumpToIncomplete = false)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getText(R.string.setup_channel),
                NotificationManager.IMPORTANCE_HIGH
            ).apply { description = CHANNEL_ID }
            notificationManager.createNotificationChannel(channel)
        }
    }

    override fun onPause() {
        if (SetupStatusEvaluator.firstIncompleteStep(currentSnapshot) != null && !skippedThisSession) {
            NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_baseline_keyboard_24)
                .setContentTitle(getText(R.string.app_name))
                .setContentText(getText(R.string.setup_keyboard))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(
                    PendingIntent.getActivity(
                        this,
                        0,
                        Intent(this, javaClass),
                        PendingIntent.FLAG_IMMUTABLE
                    )
                )
                .setAutoCancel(true)
                .build()
                .let { notificationManager.notify(NOTIFY_ID, it) }
        }
        super.onPause()
    }

    override fun onResume() {
        notificationManager.cancel(NOTIFY_ID)
        super.onResume()
        refreshSnapshotAsync(autoJumpToIncomplete = false)
    }

    private inner class Adapter : FragmentStateAdapter(this) {
        override fun getItemCount(): Int = SetupPage.entries.size

        override fun createFragment(position: Int): Fragment =
            SetupFragment().apply {
                arguments = Bundle().apply {
                    putSerializable(SetupFragment.PAGE, SetupPage.valueOf(position))
                }
            }
    }

    companion object {
        const val EXTRA_FORCE_SHOW = "${BuildConfig.APPLICATION_ID}.EXTRA_FORCE_SHOW"
        private const val REQUEST_CODE_RECORD_AUDIO = 101
        private const val CHANNEL_ID = "setup"
        private const val NOTIFY_ID = 233

        @Volatile
        private var skippedThisSession = false

        fun readSyncSnapshot(
            context: Context,
            rimeEnabledInFcitx: Boolean = false
        ): SetupSnapshot = SetupSnapshot(
            imeEnabled = InputMethodUtil.isEnabled(),
            imeSelected = InputMethodUtil.isSelected(),
            rimePluginInstalled = TianyinRimeBootstrapper.isRimePluginInstalled(context),
            rimeConfigReady = TianyinRimeBootstrapper.isRimeConfigReady(context),
            rimeEnabledInFcitx = rimeEnabledInFcitx,
            recordAudioGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        )

        fun shouldShowUp(context: Context): Boolean {
            // 同步檢查快速路徑：未啟用、未設為預設、或已裝外掛但詞庫尚未就緒時立即導引
            val quickSnapshot = readSyncSnapshot(context, rimeEnabledInFcitx = true)
            return SetupStatusEvaluator.shouldAutoLaunchSetup(quickSnapshot, skippedThisSession)
        }
    }
}
