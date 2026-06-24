package lab.app

import android.app.Activity
import android.os.Build
import android.view.Display

internal data class LabRefreshMode(
    val modeId: Int,
    val refreshRate: Float,
    val widthPixels: Int = 0,
    val heightPixels: Int = 0,
) {
    val pixelCount: Long
        get() = widthPixels.coerceAtLeast(0).toLong() * heightPixels.coerceAtLeast(0).toLong()
}

internal object LabFrameRate {
    private const val MinimumValidRefreshRate = 1f
    private const val DefaultRefreshRate = 60f
    private const val Android15Sdk = 35

    fun bestRefreshMode(
        modes: List<LabRefreshMode>,
        fallbackRefreshRate: Float,
    ): LabRefreshMode {
        val fallback = fallbackRefreshRate.takeIf { it.isFinite() && it >= MinimumValidRefreshRate } ?: DefaultRefreshRate
        return modes
            .filter { mode -> mode.refreshRate.isFinite() && mode.refreshRate >= MinimumValidRefreshRate }
            .maxWithOrNull(
                compareBy<LabRefreshMode> { it.refreshRate }
                    .thenBy { it.pixelCount }
                    .thenBy { it.modeId }
            )
            ?: LabRefreshMode(modeId = 0, refreshRate = fallback)
    }

    fun applyMaxRefreshRate(activity: Activity) {
        val display = activity.currentDisplayCompat() ?: return
        val selected = bestRefreshMode(
            modes = display.supportedRefreshModesCompat(),
            fallbackRefreshRate = display.refreshRate,
        )
        val attributes = activity.window.attributes
        var changed = false
        if (attributes.preferredRefreshRate != selected.refreshRate) {
            attributes.preferredRefreshRate = selected.refreshRate
            changed = true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && selected.modeId > 0) {
            if (attributes.preferredDisplayModeId != selected.modeId) {
                attributes.preferredDisplayModeId = selected.modeId
                changed = true
            }
        }
        if (changed) {
            activity.window.attributes = attributes
        }
        applyMaxViewFrameRate(activity, selected.refreshRate)
    }

    private fun applyMaxViewFrameRate(
        activity: Activity,
        refreshRate: Float,
    ) {
        if (Build.VERSION.SDK_INT < Android15Sdk) return
        val requestedRefreshRate = refreshRate.takeIf { it.isFinite() && it >= MinimumValidRefreshRate }
            ?: DefaultRefreshRate
        val window = activity.window
        runCatching {
            window.javaClass
                .getMethod("setFrameRateBoostOnTouchEnabled", java.lang.Boolean.TYPE)
                .invoke(window, true)
        }
        runCatching {
            window.javaClass
                .getMethod("setFrameRatePowerSavingsBalanced", java.lang.Boolean.TYPE)
                .invoke(window, false)
        }
        runCatching {
            window.decorView.javaClass
                .getMethod("setRequestedFrameRate", java.lang.Float.TYPE)
                .invoke(window.decorView, requestedRefreshRate)
        }
    }

    private fun Activity.currentDisplayCompat(): Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        display
    } else {
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay
    }

    private fun Display.supportedRefreshModesCompat(): List<LabRefreshMode> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return emptyList()
        return supportedModes.map { mode ->
            LabRefreshMode(
                modeId = mode.modeId,
                refreshRate = mode.refreshRate,
                widthPixels = mode.physicalWidth,
                heightPixels = mode.physicalHeight,
            )
        }
    }
}
