/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Tianyin IME Contributors
 */
package org.fcitx.fcitx5.android.input.voice

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import kotlin.math.sin

/**
 * 鍵盤語音覆蓋列左側之即時音波震動視圖（5 根圓角音柱，隨說話音量 rmsDb 平滑波動）
 */
class VoiceWaveformView(
    context: Context,
    barColor: Int
) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = barColor
        style = Paint.Style.FILL
    }

    private val barRect = RectF()
    private val currentHeights = FloatArray(BAR_COUNT) { MIN_LEVEL }
    private val barWeights = floatArrayOf(0.48f, 0.85f, 1.0f, 0.82f, 0.52f)
    private val barPhaseOffsets = floatArrayOf(0.0f, 1.15f, 2.3f, 3.45f, 4.6f)

    private var targetEnergy: Float = 0f
    private var pulseMode: Boolean = false
    private var animating: Boolean = false

    private val frameRunnable = object : Runnable {
        override fun run() {
            if (!animating || visibility != VISIBLE) return
            stepWave()
            invalidate()
            postOnAnimation(this)
        }
    }

    fun updateVoiceState(state: VoiceState) {
        when (state) {
            is VoiceState.Idle,
            is VoiceState.Error -> {
                targetEnergy = 0f
                pulseMode = false
                stopAnimation()
            }
            is VoiceState.Starting,
            is VoiceState.Processing -> {
                targetEnergy = 0.35f
                pulseMode = true
                startAnimation()
            }
            is VoiceState.Listening -> {
                // 混合實時音量能量，讓說話大聲時立即躍升、靜默時柔和呼吸
                targetEnergy = VoiceWaveformMapper.normalizeRmsDb(state.rmsDb)
                pulseMode = false
                startAnimation()
            }
        }
    }

    private fun startAnimation() {
        if (animating) return
        animating = true
        removeCallbacks(frameRunnable)
        postOnAnimation(frameRunnable)
    }

    private fun stopAnimation() {
        animating = false
        removeCallbacks(frameRunnable)
        for (i in currentHeights.indices) {
            currentHeights[i] = MIN_LEVEL
        }
        invalidate()
    }

    private fun stepWave() {
        val t = SystemClock.uptimeMillis() / 1000f
        for (i in 0 until BAR_COUNT) {
            val wave = if (pulseMode) {
                val osc = (sin(t * 7.5f + barPhaseOffsets[i]) + 1f) * 0.5f
                MIN_LEVEL + (0.25f + 0.55f * osc) * barWeights[i]
            } else {
                // 說話能量越高，振動頻率與高度幅度越大；安靜時保留輕微生命力呼吸波
                val speed = 6.5f + targetEnergy * 9.5f
                val osc = (sin(t * speed + barPhaseOffsets[i]) + 1f) * 0.5f
                val dynamicAmp = (0.14f + targetEnergy * 0.86f) * (0.45f + 0.55f * osc)
                (MIN_LEVEL + dynamicAmp * barWeights[i]).coerceIn(MIN_LEVEL, 1.0f)
            }
            // 上升快（靈敏反應音量）、回落柔和（避免生硬跳動）
            val lerp = if (wave > currentHeights[i]) 0.42f else 0.22f
            currentHeights[i] += (wave - currentHeights[i]) * lerp
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val availW = (width - paddingLeft - paddingRight).toFloat()
        val availH = (height - paddingTop - paddingBottom).toFloat()
        if (availW <= 0f || availH <= 0f) return

        val slotW = availW / BAR_COUNT
        val barW = (slotW * 0.54f).coerceAtLeast(2f)
        val radius = barW * 0.5f
        val centerY = paddingTop + availH * 0.5f

        for (i in 0 until BAR_COUNT) {
            val h = (availH * currentHeights[i]).coerceAtLeast(barW)
            val cx = paddingLeft + slotW * (i + 0.5f)
            barRect.set(cx - barW * 0.5f, centerY - h * 0.5f, cx + barW * 0.5f, centerY + h * 0.5f)
            canvas.drawRoundRect(barRect, radius, radius, paint)
        }
    }

    override fun onDetachedFromWindow() {
        stopAnimation()
        super.onDetachedFromWindow()
    }

    companion object {
        private const val BAR_COUNT = 5
        private const val MIN_LEVEL = 0.18f
    }
}
