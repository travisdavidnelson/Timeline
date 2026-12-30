package com.tdn.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class TimelineConfigTest {

    private fun config() = TimelineConfig().apply {
        importanceHeights = mutableMapOf("major" to 30)
        importanceYOffsets = mutableMapOf("major" to 20)
        importanceXOffsets = mutableMapOf("major" to 5)
    }

    @Test
    fun looksUpConfiguredImportanceValues() {
        val c = config()
        val output = captureOutput {
            assertEquals(30, c.getHeight("major"))
            assertEquals(20, c.getYOffset("major"))
            assertEquals(5, c.getXOffset("major"))
        }
        assertEquals("", output.err)
    }

    @Test
    fun missingImportanceIsReportedAndReturnsNull() {
        val c = config()
        val output = captureOutput {
            assertNull(c.getHeight("petty"))
            assertNull(c.getYOffset("petty"))
            assertNull(c.getXOffset("petty"))
            assertNull(c.getHeight(null))
        }
        assertEquals(
            "No height for importance petty\nNo y offset for importance petty\n" +
                "No x offset for importance petty\nNo height for importance null\n",
            output.err,
        )
    }

    @Test
    fun storesAllSettings() {
        val c = TimelineConfig()
        c.defaultPersonStyle = "human"
        c.pixelsPerYear = 10
        c.heightInPixels = 100
        c.horizontalStart = 5
        c.yTimelineStart = 6
        c.majorTickHalfLength = 7
        c.minorTickHalfLength = 8
        c.tickHalfLength = 9
        c.dynastyStart = 10
        c.dynastyBackgroundTitleOffset = 11
        c.dynastyDiff = 12
        c.lifetimeYDiff = 13
        c.fontSize = 14
        c.fateWidth = 15
        c.channelXOffset = 16
        c.channelYOffset = 17
        c.approximateYearBackgroundAdjustment = 18
        c.approximateYearPersonAdjustment = 19
        c.approximateYearTitleAdjustment = 20
        c.majorTickYears = 21
        c.minorTickYears = 22
        c.topYearOffset = 23
        c.bottomYearOffset = 24
        val heights = mutableMapOf("minor" to 1)
        c.importanceHeights = heights
        c.importanceYOffsets = heights
        c.importanceXOffsets = heights
        assertEquals("human", c.defaultPersonStyle)
        assertEquals(10, c.pixelsPerYear)
        assertEquals(100, c.heightInPixels)
        assertEquals(5, c.horizontalStart)
        assertEquals(6, c.yTimelineStart)
        assertEquals(7, c.majorTickHalfLength)
        assertEquals(8, c.minorTickHalfLength)
        assertEquals(9, c.tickHalfLength)
        assertEquals(10, c.dynastyStart)
        assertEquals(11, c.dynastyBackgroundTitleOffset)
        assertEquals(12, c.dynastyDiff)
        assertEquals(13, c.lifetimeYDiff)
        assertEquals(14, c.fontSize)
        assertEquals(15, c.fateWidth)
        assertEquals(16, c.channelXOffset)
        assertEquals(17, c.channelYOffset)
        assertEquals(18, c.approximateYearBackgroundAdjustment)
        assertEquals(19, c.approximateYearPersonAdjustment)
        assertEquals(20, c.approximateYearTitleAdjustment)
        assertEquals(21, c.majorTickYears)
        assertEquals(22, c.minorTickYears)
        assertEquals(23, c.topYearOffset)
        assertEquals(24, c.bottomYearOffset)
        assertSame(heights, c.importanceHeights)
        assertSame(heights, c.importanceYOffsets)
        assertSame(heights, c.importanceXOffsets)
    }
}
