package dev.oganesson.intelligence

import org.junit.Assert.*
import org.junit.Test

class HomeAppOrderTest {
    @Test fun firstLaunchSeedsOnlyAvailableApps(){
        assertEquals(listOf("a","b","c"),HomeAppOrder.resolve(null,listOf("a","b","c")))
        assertEquals(8,HomeAppOrder.resolve(null,(1..20).map{it.toString()}).size)
    }
    @Test fun emptyUserLayoutRemainsEmpty(){
        assertEquals(emptyList<String>(),HomeAppOrder.resolve(emptyList(),listOf("a","b")))
    }
    @Test fun preservesOrderAndRemovesUninstalled(){
        assertEquals(listOf("c","a"),HomeAppOrder.resolve(listOf("c","gone","a","c"),listOf("a","b","c")))
    }
    @Test fun togglesAndLimitsPins(){
        assertEquals(listOf("b"),HomeAppOrder.toggle(listOf("a","b"),"a"))
        assertEquals(listOf("a","b"),HomeAppOrder.toggle(listOf("a"),"b"))
        val full=(1..12).map{it.toString()}
        assertEquals(full,HomeAppOrder.toggle(full,"13"))
    }
    @Test fun searchUsesLabelAndPackage(){
        assertTrue(HomeAppOrder.matches("カメラ","com.camera","カメラ"))
        assertTrue(HomeAppOrder.matches("Camera","com.camera","CAMERA"))
        assertTrue(HomeAppOrder.matches("写真","com.camera","com.cam"))
        assertFalse(HomeAppOrder.matches("写真","com.camera","music"))
    }
}
