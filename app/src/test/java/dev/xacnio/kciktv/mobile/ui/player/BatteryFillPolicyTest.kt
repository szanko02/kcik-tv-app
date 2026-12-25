package dev.xacnio.kciktv.mobile.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class BatteryFillPolicyTest {

    @Test
    fun computeFillFraction_returnsProportionalValues() {
        assertEquals(0f, BatteryFillPolicy.computeFillFraction(0), 0.0001f)
        assertEquals(0.15f, BatteryFillPolicy.computeFillFraction(15), 0.0001f)
        assertEquals(0.50f, BatteryFillPolicy.computeFillFraction(50), 0.0001f)
        assertEquals(0.87f, BatteryFillPolicy.computeFillFraction(87), 0.0001f)
        assertEquals(1.0f, BatteryFillPolicy.computeFillFraction(100), 0.0001f)
    }

    @Test
    fun computeFillFraction_clampsOutOfRangeLevels() {
        assertEquals(0f, BatteryFillPolicy.computeFillFraction(-25), 0.0001f)
        assertEquals(1.0f, BatteryFillPolicy.computeFillFraction(150), 0.0001f)
        assertEquals(0, BatteryFillPolicy.clampLevel(-1))
        assertEquals(100, BatteryFillPolicy.clampLevel(101))
    }

    @Test
    fun resolveColorState_respectsLowThresholdAndChargingPriority() {
        assertEquals(BatteryColorState.LOW, BatteryFillPolicy.resolveColorState(0, isCharging = false))
        assertEquals(BatteryColorState.LOW, BatteryFillPolicy.resolveColorState(15, isCharging = false))
        assertEquals(BatteryColorState.NORMAL, BatteryFillPolicy.resolveColorState(16, isCharging = false))
        assertEquals(BatteryColorState.NORMAL, BatteryFillPolicy.resolveColorState(100, isCharging = false))

        // Charging takes priority even when battery is <= 15%
        assertEquals(BatteryColorState.CHARGING, BatteryFillPolicy.resolveColorState(5, isCharging = true))
        assertEquals(BatteryColorState.CHARGING, BatteryFillPolicy.resolveColorState(15, isCharging = true))
        assertEquals(BatteryColorState.CHARGING, BatteryFillPolicy.resolveColorState(87, isCharging = true))
        assertEquals(BatteryColorState.CHARGING, BatteryFillPolicy.resolveColorState(100, isCharging = true))
    }

    @Test
    fun resolveFillColor_mapsColorStatesCorrectly() {
        assertEquals(BatteryFillPolicy.COLOR_NORMAL, BatteryFillPolicy.resolveFillColor(50, isCharging = false))
        assertEquals(BatteryFillPolicy.COLOR_LOW, BatteryFillPolicy.resolveFillColor(10, isCharging = false))
        assertEquals(BatteryFillPolicy.COLOR_CHARGING, BatteryFillPolicy.resolveFillColor(10, isCharging = true))
    }

    @Test
    fun formatPercentText_formatsClampedPercentageWithoutEmojiPrefix() {
        assertEquals("0%", BatteryFillPolicy.formatPercentText(-10))
        assertEquals("15%", BatteryFillPolicy.formatPercentText(15))
        assertEquals("87%", BatteryFillPolicy.formatPercentText(87))
        assertEquals("100%", BatteryFillPolicy.formatPercentText(120))
    }
}
