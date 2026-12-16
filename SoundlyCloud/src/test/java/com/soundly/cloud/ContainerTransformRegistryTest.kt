package com.soundly.cloud

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContainerTransformRegistryTest {

    @After
    fun tearDown() {
        ContainerTransformRegistry.clearActiveTappedKey()
        repeat(4) {
            ContainerTransformRegistry.unregisterActiveTarget("test-key-a")
            ContainerTransformRegistry.unregisterActiveTarget("test-key-b")
        }
    }

    @Test
    fun activeTargetRefCounting_keepsSourceActiveUntilLastTargetUnmounts() {
        val key = "test-key-a"
        assertFalse(ContainerTransformRegistry.isTargetActive(key))

        ContainerTransformRegistry.markTapped(key)
        assertEquals(key, ContainerTransformRegistry.activeTappedKey)

        ContainerTransformRegistry.registerActiveTarget(key)
        assertTrue(ContainerTransformRegistry.isTargetActive(key))
        assertNull(ContainerTransformRegistry.activeTappedKey)

        // Nested / duplicate mount keeps key active until all targets unmount
        ContainerTransformRegistry.registerActiveTarget(key)
        ContainerTransformRegistry.unregisterActiveTarget(key)
        assertTrue(ContainerTransformRegistry.isTargetActive(key))

        ContainerTransformRegistry.unregisterActiveTarget(key)
        assertFalse(ContainerTransformRegistry.isTargetActive(key))

        // Extra unregister calls stay safe and non-negative
        ContainerTransformRegistry.unregisterActiveTarget(key)
        assertFalse(ContainerTransformRegistry.isTargetActive(key))
    }

    @Test
    fun clearActiveTappedKey_clearsPendingTapWithoutAffectingOtherTargets() {
        ContainerTransformRegistry.registerActiveTarget("test-key-b")
        ContainerTransformRegistry.markTapped("test-key-a")

        ContainerTransformRegistry.clearActiveTappedKey()

        assertNull(ContainerTransformRegistry.activeTappedKey)
        assertTrue(ContainerTransformRegistry.isTargetActive("test-key-b"))
    }
}
