package com.aleix.tvfornas.player

import android.app.Activity
import android.os.Build
import android.view.Display
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Matches the Android TV HDMI display refresh rate to the video's native frame rate
 * (e.g. 23.976 fps, 24.000 fps, 25/50 fps, 29.97/59.94 fps) to eliminate 3:2 pulldown judder.
 */
object AutoFrameRateHelper {

    fun applyMatchingDisplayMode(activity: Activity, videoFrameRate: Float) {
        if (videoFrameRate <= 0f) return
        val window = activity.window ?: return
        val display: Display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            activity.display
        } else {
            @Suppress("DEPRECATION")
            window.windowManager.defaultDisplay
        } ?: return

        val currentMode = display.mode
        val sameResolutionModes = display.supportedModes.filter {
            it.physicalWidth == currentMode.physicalWidth &&
                it.physicalHeight == currentMode.physicalHeight
        }
        if (sameResolutionModes.size <= 1) return

        // Prefer an exact or integer-multiple refresh rate (e.g. 23.976Hz or 47.952Hz or 119.88Hz)
        val bestMode = sameResolutionModes.minByOrNull { mode ->
            val refresh = mode.refreshRate
            val multiplier = (refresh / videoFrameRate).roundToInt().coerceAtLeast(1)
            val fractionalError = abs(refresh - videoFrameRate * multiplier)
            // Slightly prefer exact 1x 24p over higher multiples when fractional error is tied
            fractionalError * 100f + (multiplier - 1) * 0.05f
        } ?: return

        if (bestMode.modeId != currentMode.modeId) {
            val params = window.attributes
            params.preferredDisplayModeId = bestMode.modeId
            window.attributes = params
        }
    }

    fun restoreDefaultDisplayMode(activity: Activity) {
        val window = activity.window ?: return
        val params = window.attributes
        if (params.preferredDisplayModeId != 0) {
            params.preferredDisplayModeId = 0
            window.attributes = params
        }
    }
}
