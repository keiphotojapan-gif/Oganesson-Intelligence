package dev.oganesson.intelligence

import org.junit.Assert.*
import org.junit.Test

class CameraCoverGeometryTest {
    @Test fun reportedCutoutUsesOnlyHorizontalCapsule(){
        val cap=CameraCoverGeometry.calculate(CameraBox(514f,30f,566f,82f),540f,56f,3f,1080f,2400f)!!
        assertTrue(cap.detected)
        assertTrue(cap.left<=514f&&cap.right>=566f)
        assertTrue(cap.top<=30f&&cap.bottom>=82f)
        assertTrue(cap.right-cap.left>=2f*(cap.bottom-cap.top))
        assertTrue(cap.bottom-cap.top<=108f)
    }
    @Test fun topEdgeCutoutCannotBecomeTallConnector(){
        val cap=CameraCoverGeometry.calculate(CameraBox(514f,0f,566f,130f),540f,65f,3f,1080f,2400f)!!
        assertTrue(cap.bottom-cap.top<=108f)
        assertTrue(cap.right-cap.left>=2f*(cap.bottom-cap.top))
    }
    @Test fun sideAndMissingCutoutsAreBounded(){
        val cap=CameraCoverGeometry.calculate(CameraBox(0f,15f,54f,63f),27f,39f,3f,1080f,2400f)!!
        assertTrue(cap.left>=0f&&cap.right<=1080f)
        val fallback=CameraCoverGeometry.calculate(null,540f,48f,3f,1080f,2400f)!!
        assertFalse(fallback.detected)
        assertTrue(fallback.bottom-fallback.top<=108f)
    }
}
