/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Tianyin IME Contributors
 */
package org.fcitx.fcitx5.android.input.voice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.ui.main.MainActivity
import org.fcitx.fcitx5.android.utils.notificationManager

/**
 * 天音語音輸入前景服務與 Android 16 即時更新通知（Live Updates / Promoted Ongoing Notification）。
 * 三層協作：
 * 1. 底層保活：以 microphone 類型 Foreground Service 綁定常駐通知，避免語音辨識期間被系統回收。
 * 2. 關鍵 API：宣告 POST_PROMOTED_NOTIFICATIONS 並透過 setOngoing(true)、
 *    setRequestPromotedOngoing(true) 與 setShortCriticalText(...) 申請提升至狀態列膠囊。
 * 3. 系統層接管渲染：由 Android 16 狀態列膠囊／OriginOS 原子島等系統 UI 繪製黑色膠囊與互動卡片。
 */
class VoiceLiveUpdateService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }
            ACTION_USER_STOP -> {
                actionCallback?.onStopRequested()
                return START_NOT_STICKY
            }
            ACTION_USER_CANCEL -> {
                actionCallback?.onCancelRequested()
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }
            ACTION_UPDATE -> {
                val spec = VoiceLiveUpdateSpec(
                    shortCriticalText = intent.getStringExtra(EXTRA_SHORT_TEXT)
                        ?: VoiceLiveUpdateMapper.SHORT_TEXT_LISTENING,
                    title = intent.getStringExtra(EXTRA_TITLE) ?: "天音語音輸入",
                    contentText = intent.getStringExtra(EXTRA_CONTENT_TEXT).orEmpty(),
                    showStopAction = intent.getBooleanExtra(EXTRA_SHOW_STOP_ACTION, true),
                    waveFrame = intent.getIntExtra(EXTRA_WAVE_FRAME, 0)
                )
                promoteForegroundNotification(spec)
                return START_NOT_STICKY
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        isForegroundRunning = false
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
        }
        notificationManager.cancel(NOTIFICATION_ID)
        super.onDestroy()
    }

    private fun promoteForegroundNotification(spec: VoiceLiveUpdateSpec) {
        val notification = buildNotification(this, spec)
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
            isForegroundRunning = true
        } catch (e: Exception) {
            isForegroundRunning = false
            Log.w(TAG, "startForeground failed (${e.javaClass.simpleName}): ${e.message}; fallback to notify()")
            try {
                notificationManager.notify(NOTIFICATION_ID, notification)
            } catch (notifyErr: Exception) {
                Log.w(TAG, "fallback notify failed: ${notifyErr.javaClass.simpleName}: ${notifyErr.message}")
            }
        }
    }

    private fun stopForegroundAndSelf() {
        isForegroundRunning = false
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (e: Exception) {
            Log.w(TAG, "stopForeground failed: ${e.javaClass.simpleName}")
        }
        notificationManager.cancel(NOTIFICATION_ID)
        stopSelf()
    }

    interface ActionCallback {
        fun onStopRequested()
        fun onCancelRequested()
    }

    companion object {
        private const val TAG = "VoiceLiveUpdate"
        const val CHANNEL_ID = "tianyin_voice_live_update"
        const val NOTIFICATION_ID = 0x545901

        private const val ACTION_UPDATE = "org.fcitx.fcitx5.android.voice.LIVE_UPDATE"
        private const val ACTION_STOP_SERVICE = "org.fcitx.fcitx5.android.voice.LIVE_STOP_SERVICE"
        private const val ACTION_USER_STOP = "org.fcitx.fcitx5.android.voice.LIVE_USER_STOP"
        private const val ACTION_USER_CANCEL = "org.fcitx.fcitx5.android.voice.LIVE_USER_CANCEL"

        private const val EXTRA_SHORT_TEXT = "short_text"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_CONTENT_TEXT = "content_text"
        private const val EXTRA_SHOW_STOP_ACTION = "show_stop_action"
        private const val EXTRA_WAVE_FRAME = "wave_frame"

        private val WAVE_ICON_RES = intArrayOf(
            R.drawable.ic_voice_wave_0,
            R.drawable.ic_voice_wave_1,
            R.drawable.ic_voice_wave_2,
            R.drawable.ic_voice_wave_3,
            R.drawable.ic_voice_wave_4,
            R.drawable.ic_voice_wave_5
        )

        fun waveIconForFrame(waveFrame: Int): Int {
            val idx = waveFrame.coerceIn(0, WAVE_ICON_RES.lastIndex)
            return WAVE_ICON_RES[idx]
        }

        @Volatile
        var actionCallback: ActionCallback? = null

        @Volatile
        private var isForegroundRunning: Boolean = false

        private fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.notificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) != null) return
            // Android 16 Promoted Ongoing Notification 要求頻道重要度不得為 IMPORTANCE_MIN，
            // 故採 IMPORTANCE_DEFAULT 並關閉聲音、震動與角標，確保靜音且可提升為膠囊。
            val channel = NotificationChannel(
                CHANNEL_ID,
                "天音語音輸入（即時狀態）",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "於語音輸入進行中顯示狀態列即時膠囊與進度卡片"
                setSound(null, null)
                enableVibration(false)
                enableLights(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(channel)
        }

        fun buildNotification(context: Context, spec: VoiceLiveUpdateSpec): Notification {
            ensureNotificationChannel(context)
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val contentPendingIntent = PendingIntent.getActivity(
                context,
                100,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                // 嚴格符合 Android 16 Live Updates（Promoted Ongoing）全部結構規範：
                // 單色向量動態音波圖示、必填標題、ongoing=true、requestPromotedOngoing=true、shortCriticalText、無自訂版面／無著色／非群組摘要
                .setSmallIcon(waveIconForFrame(spec.waveFrame))
                .setContentTitle(spec.title)
                .setContentText(spec.contentText)
                .setOngoing(true)
                .setRequestPromotedOngoing(true)
                .setShortCriticalText(spec.shortCriticalText)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setAutoCancel(false)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setContentIntent(contentPendingIntent)

            if (spec.showStopAction) {
                val stopPendingIntent = PendingIntent.getService(
                    context,
                    101,
                    Intent(context, VoiceLiveUpdateService::class.java).setAction(ACTION_USER_STOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.addAction(0, "停止並上屏", stopPendingIntent)
            }

            val cancelPendingIntent = PendingIntent.getService(
                context,
                102,
                Intent(context, VoiceLiveUpdateService::class.java).setAction(ACTION_USER_CANCEL),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "取消", cancelPendingIntent)

            val notification = builder.build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                val promotable = notification.hasPromotableCharacteristics()
                val canPostPromoted = context.notificationManager.canPostPromotedNotifications()
                Log.i(
                    TAG,
                    "LiveUpdate built: short='${notification.shortCriticalText}' wave=${spec.waveFrame} promotable=$promotable canPostPromoted=$canPostPromoted"
                )
            }
            return notification
        }

        fun showOrUpdate(context: Context, spec: VoiceLiveUpdateSpec) {
            val appCtx = context.applicationContext
            ensureNotificationChannel(appCtx)
            // 前景服務已在運作時直接更新同 ID 通知，零排隊延遲即時刷新膠囊文字
            if (isForegroundRunning) {
                try {
                    appCtx.notificationManager.notify(NOTIFICATION_ID, buildNotification(appCtx, spec))
                    return
                } catch (e: Exception) {
                    Log.w(TAG, "in-place notify failed: ${e.javaClass.simpleName}")
                }
            }
            val intent = Intent(appCtx, VoiceLiveUpdateService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_SHORT_TEXT, spec.shortCriticalText)
                putExtra(EXTRA_TITLE, spec.title)
                putExtra(EXTRA_CONTENT_TEXT, spec.contentText)
                putExtra(EXTRA_SHOW_STOP_ACTION, spec.showStopAction)
                putExtra(EXTRA_WAVE_FRAME, spec.waveFrame)
            }
            try {
                ContextCompat.startForegroundService(appCtx, intent)
            } catch (e: Exception) {
                Log.w(TAG, "startForegroundService rejected (${e.javaClass.simpleName}): ${e.message}; fallback to notify()")
                try {
                    appCtx.notificationManager.notify(NOTIFICATION_ID, buildNotification(appCtx, spec))
                } catch (notifyErr: Exception) {
                    Log.w(TAG, "fallback notify failed: ${notifyErr.javaClass.simpleName}: ${notifyErr.message}")
                }
            }
        }

        fun dismiss(context: Context) {
            val appCtx = context.applicationContext
            isForegroundRunning = false
            try {
                appCtx.stopService(Intent(appCtx, VoiceLiveUpdateService::class.java))
            } catch (e: Exception) {
                Log.w(TAG, "stopService failed: ${e.javaClass.simpleName}")
            }
            try {
                appCtx.notificationManager.cancel(NOTIFICATION_ID)
            } catch (e: Exception) {
                Log.w(TAG, "cancel notification failed: ${e.javaClass.simpleName}")
            }
        }
    }
}
