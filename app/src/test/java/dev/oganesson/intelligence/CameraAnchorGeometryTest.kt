package dev.oganesson.intelligence

import org.junit.Assert.*
import org.junit.Test

class CameraAnchorGeometryTest {
    @Test fun bodyStartsAboveCameraNotBelowStatusBar() {
        val g=CameraAnchorGeometry.place(1080,3f,0f,0f,CameraBox(514f,30f,566f,82f),0f,0f)
        assertTrue(g.detected)
        assertEquals(15f,g.body.top,0.01f)
        assertEquals(540f,g.body.centerX,0.01f)
        assertEquals(56f,g.anchorY,0.01f)
    }
    @Test fun subtractActualWindowOrigin() {
        val g=CameraAnchorGeometry.place(1080,3f,20f,8f,CameraBox(514f,30f,566f,82f),0f,0f)
        assertEquals(7f,g.body.top,0.01f)
        assertEquals(520f,g.body.centerX,0.01f)
    }
    @Test fun oemConstrainedWindowDoesNotInventNegativeDrawableArea() {
        val g=CameraAnchorGeometry.place(1080,3f,0f,90f,CameraBox(514f,30f,566f,82f),0f,0f)
        assertTrue(g.clipped)
        assertEquals(0f,g.body.top,0.01f)
    }
    @Test fun noCutoutUsesTopCenterFallbackAndNotStatusBarHeight() {
        val g=CameraAnchorGeometry.place(1080,3f,0f,0f,null,0f,0f)
        assertFalse(g.detected)
        assertEquals(6f,g.body.top,0.01f)
        assertEquals(540f,g.body.centerX,0.01f)
    }
    @Test fun sideCutoutAndManualAdjustmentRespectViewport() {
        val g=CameraAnchorGeometry.place(1080,3f,0f,0f,CameraBox(70f,30f,122f,82f),0f,0f,4f,-2f)
        assertTrue(g.body.left>=0f)
        assertEquals(108f,g.anchorX,.01f)
        assertEquals(9f,g.body.top,.01f)
    }
}
