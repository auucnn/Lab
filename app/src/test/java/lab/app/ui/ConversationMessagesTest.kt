package lab.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationMessagesTest {
    @Test
    fun streamingRevealSliceRevealsSingleShortCharacter() {
        val (slice, remainder) = takeStreamingRevealSlice("hello")

        assertEquals("h", slice)
        assertEquals("ello", remainder)
    }

    @Test
    fun streamingRevealSliceKeepsEmojiSurrogatePairTogether() {
        val (slice, remainder) = takeStreamingRevealSlice("🙂ok")

        assertEquals("🙂", slice)
        assertEquals("ok", remainder)
    }

    @Test
    fun streamingRevealSliceAcceleratesLargeBacklog() {
        val buffer = "a".repeat(180)
        val (slice, remainder) = takeStreamingRevealSlice(buffer)

        assertEquals(4, slice.length)
        assertEquals(176, remainder.length)
        assertTrue(streamingRevealDelayMillis(remainder.length) < streamingRevealDelayMillis(0))
    }

    @Test
    fun streamingRevealSliceCarriesTrailingInlineSpaces() {
        val (slice, remainder) = takeStreamingRevealSlice("a  b")

        assertEquals("a  ", slice)
        assertEquals("b", remainder)
    }

    @Test
    fun streamingCursorShowsWhileRevealIsPending() {
        assertEquals(
            true,
            shouldShowStreamingCursor(
                visibleMarkdown = "hel",
                targetMarkdown = "hello",
                pendingRevealBuffer = "lo",
            ),
        )
    }

    @Test
    fun streamingCursorHidesAfterRevealCompletes() {
        assertEquals(
            false,
            shouldShowStreamingCursor(
                visibleMarkdown = "hello",
                targetMarkdown = "hello",
                pendingRevealBuffer = "",
            ),
        )
    }

    @Test
    fun streamingCursorHidesForBlankTarget() {
        assertEquals(
            false,
            shouldShowStreamingCursor(
                visibleMarkdown = "",
                targetMarkdown = "",
                pendingRevealBuffer = "",
            ),
        )
    }
}
