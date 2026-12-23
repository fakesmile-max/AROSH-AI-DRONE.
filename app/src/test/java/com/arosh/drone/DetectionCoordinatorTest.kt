package com.arosh.drone

import android.graphics.Bitmap
import org.junit.Assert.*
import org.junit.Test

class DetectionCoordinatorTest {
    @Test fun throttlesAndAllowsOneInFlightFrame() {
        val pending = mutableListOf<() -> Unit>()
        val c = DetectionCoordinator(100) { _, done, _ -> pending += { done(emptyList()) } }
        val frame = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        assertTrue(c.submit(frame, 0)); assertFalse(c.submit(frame, 50)); assertEquals(1, pending.size)
        pending.removeAt(0).invoke(); assertTrue(c.submit(frame, 100))
        c.close(); frame.recycle()
    }
    @Test fun closedCoordinatorRejectsFrames() {
        val c = DetectionCoordinator { _, _, _ -> fail("must not process") }
        c.close(); val frame = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        assertFalse(c.submit(frame, 0)); frame.recycle()
    }
}
