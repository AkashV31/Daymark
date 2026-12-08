package com.daymark.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayGeometryTest {
    @Test
    fun windowSizeCapsToScreenMargins() {
        val (w, h) = OverlayGeometry.windowSize(
            screenWidth = 360,
            screenHeight = 640,
            maxWidthPx = 800,
            maxHeightPx = 1200,
            horizontalMarginPx = 24,
            verticalMarginPx = 96
        )
        assertEquals(336, w)
        assertEquals(544, h)
    }

    @Test
    fun clampPositionKeepsHeaderAndEdgeReachable() {
        val (leftClampedX, topClampedY) = OverlayGeometry.clampPosition(
            x = -500,
            y = -80,
            windowWidth = 380,
            screenWidth = 1080,
            screenHeight = 2400,
            minVisibleWidthPx = 96,
            minVisibleHeightPx = 72
        )
        assertEquals(-284, leftClampedX)
        assertEquals(0, topClampedY)

        val (rightClampedX, bottomClampedY) = OverlayGeometry.clampPosition(
            x = 2000,
            y = 3000,
            windowWidth = 380,
            screenWidth = 1080,
            screenHeight = 2400,
            minVisibleWidthPx = 96,
            minVisibleHeightPx = 72
        )
        assertEquals(984, rightClampedX)
        assertEquals(2328, bottomClampedY)
    }

    @Test
    fun fitAboveImeShrinksAndShiftsOverlayAboveKeyboard() {
        val (unchangedY, unchangedH) = OverlayGeometry.fitAboveIme(
            desiredY = 210,
            normalHeight = 1600,
            screenHeight = 2400,
            topInsetPx = 128,
            imeBottomInsetPx = 0,
            marginPx = 20,
            minHeightPx = 600
        )
        assertEquals(210, unchangedY)
        assertEquals(1600, unchangedH)

        val (shiftedY, shrunkH) = OverlayGeometry.fitAboveIme(
            desiredY = 210,
            normalHeight = 1600,
            screenHeight = 2400,
            topInsetPx = 128,
            imeBottomInsetPx = 900,
            marginPx = 20,
            minHeightPx = 600
        )
        assertEquals(148, shiftedY)
        assertEquals(1332, shrunkH)
        assertEquals(1480, shiftedY + shrunkH)
    }

    @Test
    fun snapToEdgePicksNearestSide() {
        assertEquals(EdgeSide.LEFT to 12, OverlayGeometry.snapToEdge(x = 300, bubbleWidth = 160, screenWidth = 1080, marginPx = 12))
        assertEquals(EdgeSide.RIGHT to 908, OverlayGeometry.snapToEdge(x = 500, bubbleWidth = 160, screenWidth = 1080, marginPx = 12))
        // Narrow screen never returns an x left of the margin.
        assertEquals(EdgeSide.RIGHT to 12, OverlayGeometry.snapToEdge(x = 50, bubbleWidth = 100, screenWidth = 100, marginPx = 12))
    }

    @Test
    fun tuckOnlyWhenPushedWellPastEdge() {
        assertNull(OverlayGeometry.isTuckedPastEdge(x = -50, bubbleWidth = 160, screenWidth = 1080))
        assertEquals(EdgeSide.LEFT, OverlayGeometry.isTuckedPastEdge(x = -80, bubbleWidth = 160, screenWidth = 1080))
        assertNull(OverlayGeometry.isTuckedPastEdge(x = 980, bubbleWidth = 160, screenWidth = 1080))
        assertEquals(EdgeSide.RIGHT, OverlayGeometry.isTuckedPastEdge(x = 1000, bubbleWidth = 160, screenWidth = 1080))
    }

    @Test
    fun edgeHandleSitsOnSideAndStaysOnScreen() {
        assertEquals(
            0 to 730,
            OverlayGeometry.edgeHandlePosition(EdgeSide.LEFT, 0.35f, handleWidth = 60, handleHeight = 220, screenWidth = 1080, screenHeight = 2400, topInsetPx = 100)
        )
        assertEquals(
            1020 to 100,
            OverlayGeometry.edgeHandlePosition(EdgeSide.RIGHT, 0f, handleWidth = 60, handleHeight = 220, screenWidth = 1080, screenHeight = 2400, topInsetPx = 100)
        )
        assertEquals(
            1020 to 2180,
            OverlayGeometry.edgeHandlePosition(EdgeSide.RIGHT, 1f, handleWidth = 60, handleHeight = 220, screenWidth = 1080, screenHeight = 2400, topInsetPx = 100)
        )
    }

    @Test
    fun dismissZoneIsCircleAroundBottomCentreTarget() {
        assertTrue(OverlayGeometry.isInDismissZone(540, 2150, 1080, 2400, targetCentreFromBottomPx = 250, radiusPx = 160))
        assertTrue(OverlayGeometry.isInDismissZone(640, 2250, 1080, 2400, targetCentreFromBottomPx = 250, radiusPx = 160))
        assertFalse(OverlayGeometry.isInDismissZone(700, 2300, 1080, 2400, targetCentreFromBottomPx = 250, radiusPx = 160))
        assertFalse(OverlayGeometry.isInDismissZone(540, 1200, 1080, 2400, targetCentreFromBottomPx = 250, radiusPx = 160))
    }

    @Test
    fun verticalFractionIsClamped() {
        assertEquals(0.5f, OverlayGeometry.verticalFraction(1200, 2400), 0.0001f)
        assertEquals(0.05f, OverlayGeometry.verticalFraction(-10, 2400), 0.0001f)
        assertEquals(0.95f, OverlayGeometry.verticalFraction(2400, 2400), 0.0001f)
        assertEquals(0.35f, OverlayGeometry.verticalFraction(100, 0), 0.0001f)
    }
}
