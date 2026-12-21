package com.padcontrol.app.engine

import com.padcontrol.app.model.CursorConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CursorPhysicsTest {

    @Test
    fun deadzoneAndZeroInputReturnZeroSpeed() {
        val cfg = CursorConfig(deadzone = 0.12f, maxSpeedPxPerSec = 1800f, gamma = 1.6f)
        val out = CursorPhysics.StepResult()

        CursorPhysics.computeStep(500f, 500f, 0f, 0f, 0.016f, cfg, 1f, 1080f, 2400f, out)
        assertEquals(0f, out.speedPxPerSec, 1e-5f)
        assertFalse(out.moved)

        CursorPhysics.computeStep(500f, 500f, 0.08f, 0.08f, 0.016f, cfg, 1f, 1080f, 2400f, out)
        assertEquals(0f, out.speedPxPerSec, 1e-5f)
        assertFalse(out.moved)
    }

    @Test
    fun fullDeflectionMovesAtMaxSpeedAndClampsToBounds() {
        val cfg = CursorConfig(deadzone = 0.12f, maxSpeedPxPerSec = 1800f, gamma = 1.6f)
        val out = CursorPhysics.StepResult()

        CursorPhysics.computeStep(100f, 100f, 1f, 0f, 0.01f, cfg, 1f, 1080f, 2400f, out)
        assertTrue(out.moved)
        assertEquals(1800f, out.speedPxPerSec, 1e-3f)
        assertEquals(118f, out.newX, 1e-2f)
        assertEquals(100f, out.newY, 1e-2f)

        // Fine multiplier
        CursorPhysics.computeStep(100f, 100f, 1f, 0f, 0.01f, cfg, 0.25f, 1080f, 2400f, out)
        assertEquals(450f, out.speedPxPerSec, 1e-3f)
        assertEquals(104.5f, out.newX, 1e-2f)
    }
}
