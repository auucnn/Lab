package lab.app

import org.junit.Assert.assertEquals
import org.junit.Test

class LabFrameRateTest {
    @Test
    fun bestRefreshModeSelectsHighestRefreshRate() {
        val selected = LabFrameRate.bestRefreshMode(
            modes = listOf(
                LabRefreshMode(modeId = 1, refreshRate = 60f),
                LabRefreshMode(modeId = 2, refreshRate = 90f),
                LabRefreshMode(modeId = 3, refreshRate = 120f),
            ),
            fallbackRefreshRate = 60f,
        )

        assertEquals(3, selected.modeId)
        assertEquals(120f, selected.refreshRate, 0f)
    }

    @Test
    fun bestRefreshModeIgnoresInvalidRatesAndFallsBack() {
        val selected = LabFrameRate.bestRefreshMode(
            modes = listOf(
                LabRefreshMode(modeId = 1, refreshRate = 0f),
                LabRefreshMode(modeId = 2, refreshRate = Float.NaN),
            ),
            fallbackRefreshRate = 90f,
        )

        assertEquals(0, selected.modeId)
        assertEquals(90f, selected.refreshRate, 0f)
    }

    @Test
    fun bestRefreshModeUsesSafeDefaultWhenEverythingIsInvalid() {
        val selected = LabFrameRate.bestRefreshMode(
            modes = emptyList(),
            fallbackRefreshRate = Float.NaN,
        )

        assertEquals(0, selected.modeId)
        assertEquals(60f, selected.refreshRate, 0f)
    }

    @Test
    fun bestRefreshModeUsesLastHighestModeForSameRefreshRate() {
        val selected = LabFrameRate.bestRefreshMode(
            modes = listOf(
                LabRefreshMode(modeId = 4, refreshRate = 120f),
                LabRefreshMode(modeId = 8, refreshRate = 120f),
            ),
            fallbackRefreshRate = 60f,
        )

        assertEquals(8, selected.modeId)
        assertEquals(120f, selected.refreshRate, 0f)
    }

    @Test
    fun bestRefreshModeKeepsHighestResolutionWhenRefreshRateMatches() {
        val selected = LabFrameRate.bestRefreshMode(
            modes = listOf(
                LabRefreshMode(modeId = 10, refreshRate = 120f, widthPixels = 1080, heightPixels = 2400),
                LabRefreshMode(modeId = 11, refreshRate = 120f, widthPixels = 1440, heightPixels = 3200),
                LabRefreshMode(modeId = 12, refreshRate = 90f, widthPixels = 2160, heightPixels = 3840),
            ),
            fallbackRefreshRate = 60f,
        )

        assertEquals(11, selected.modeId)
        assertEquals(120f, selected.refreshRate, 0f)
        assertEquals(4_608_000L, selected.pixelCount)
    }
}
