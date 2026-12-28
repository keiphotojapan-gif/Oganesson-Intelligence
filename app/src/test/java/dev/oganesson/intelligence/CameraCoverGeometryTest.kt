package dev.oganesson.intelligence

import org.junit.Assert.*
import org.junit.Test

class CameraCoverGeometryTest {
    private val camera=CameraBox(514f,30f,566f,82f)
    @Test fun compactCapContainsEntireCutout(){
        val cap=CameraCoverGeometry.calculate(CameraBox(324f,15f,756f,351f),camera,540f,56f,3f,1080f,2400f)!!
        assertTrue(cap.detected)
        assertTrue(cap.left<camera.left&&cap.right>camera.right)
        assertTrue(cap.top<=camera.top&&cap.solidBottom>=camera.bottom)
    }
    @Test fun expandedCapJoinsPanelWithoutMovingText(){
        val body=CameraBox(20f,120f,1060f,780f)
        val cap=CameraCoverGeometry.calculate(body,camera,540f,56f,3f,1080f,2400f)!!
        assertTrue(cap.top<=camera.top)
        assertTrue(cap.bottom>body.top)
        assertTrue(cap.solidBottom>=camera.bottom)
        assertTrue(cap.joinLeft>=body.left&&cap.joinRight<=body.right)
    }
    @Test fun sideCameraAndFallbackStayInViewport(){
        val body=CameraBox(18f,120f,1062f,780f)
        val side=CameraCoverGeometry.calculate(body,CameraBox(0f,15f,54f,63f),27f,39f,3f,1080f,2400f)!!
        assertTrue(side.left>=0f&&side.right<=1080f)
        val fallback=CameraCoverGeometry.calculate(body,null,540f,48f,3f,1080f,2400f)!!
        assertFalse(fallback.detected)
        assertTrue(fallback.bottom>body.top)
    }
}
