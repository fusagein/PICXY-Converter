package com.picxy.converter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConverterLogicTest {

    @Test
    fun parseSeconds_convertsAndRejectsGarbage() {
        assertEquals(12_500L, ConverterLogic.parseSecondsToMs("12.5"))
        assertEquals(0L, ConverterLogic.parseSecondsToMs("0"))
        assertEquals(3_000L, ConverterLogic.parseSecondsToMs(" 3 "))
        assertNull(ConverterLogic.parseSecondsToMs("abc"))
        assertNull(ConverterLogic.parseSecondsToMs(""))
    }

    @Test
    fun clampWindow_neverInvertsAndFallsBackToFullDuration() {
        assertEquals(0L to 10_000L, ConverterLogic.clampWindow(-5L, 10_000L, 10_000L))
        // end <= start → full duration
        assertEquals(2_000L to 10_000L, ConverterLogic.clampWindow(2_000L, 2_000L, 10_000L))
        assertEquals(0L to 10_000L, ConverterLogic.clampWindow(0L, 999_999L, 10_000L))
    }

    @Test
    fun progressPercent_staysWithinBounds() {
        assertEquals(0, ConverterLogic.progressPercent(0L, 0L, 10_000L))
        assertEquals(50, ConverterLogic.progressPercent(5_000_000L, 0L, 10_000L))
        assertEquals(100, ConverterLogic.progressPercent(20_000_000L, 0L, 10_000L))
        assertEquals(0, ConverterLogic.progressPercent(0L, 5_000L, 5_000L))
    }

    @Test
    fun progressPercentOfDuration_handlesZeroDuration() {
        assertEquals(0, ConverterLogic.progressPercentOfDuration(1_000L, 0L))
        assertEquals(100, ConverterLogic.progressPercentOfDuration(10_000_000L, 10_000L))
    }

    @Test
    fun outputFileName_usesKindTimestampAndExtension() {
        assertEquals(
            "PICXY_Trim_42.mp4",
            ConverterLogic.outputFileName("Trim", 42L, "mp4")
        )
    }
}
