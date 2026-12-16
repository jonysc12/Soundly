package com.soundly.feature.library.components

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaContextMenuTest {

    private class FakeImageBitmap(
        override val width: Int = 100,
        override val height: Int = 100,
    ) : ImageBitmap {
        override val colorSpace: ColorSpace = ColorSpaces.Srgb
        override val config: ImageBitmapConfig = ImageBitmapConfig.Argb8888
        override val hasAlpha: Boolean = true
        override fun readPixels(
            buffer: IntArray,
            startX: Int,
            startY: Int,
            width: Int,
            height: Int,
            bufferOffset: Int,
            stride: Int,
        ) = Unit
        override fun prepareToDraw() = Unit
    }

    @After
    fun tearDown() {
        MediaMenuCaptureController.clearAll()
    }

    @Test
    fun itemLiftPlacement_leftColumnCard_alignsMenuLeftAndPreservesShape() {
        val safe = Rect(32f, 80f, 1048f, 2200f)
        val origin = Rect(48f, 300f, 480f, 800f)

        val placement = computeItemLiftPlacement(
            safeRect = safe,
            origin = origin,
            menuWidth = 720f,
            menuNaturalHeight = 820f,
            gapPx = 24f,
            minMenuHeightPx = 360f,
        )

        assertEquals(placement.previewRect.left, placement.menuLeft, 0.5f)
        assertTrue(placement.menuTop >= placement.previewRect.bottom)
        assertTrue(placement.menuPivotX < 0.5f)
        assertEquals(origin.width / origin.height, placement.previewRect.width / placement.previewRect.height, 0.01f)
    }

    @Test
    fun itemLiftPlacement_rightColumnCard_alignsMenuRight() {
        val safe = Rect(32f, 80f, 1048f, 2200f)
        val origin = Rect(600f, 300f, 1032f, 800f)

        val placement = computeItemLiftPlacement(
            safeRect = safe,
            origin = origin,
            menuWidth = 720f,
            menuNaturalHeight = 820f,
            gapPx = 24f,
            minMenuHeightPx = 360f,
        )

        assertEquals(placement.previewRect.right, placement.menuLeft + 720f, 0.5f)
        assertTrue(placement.menuPivotX > 0.5f)
    }

    @Test
    fun itemLiftPlacement_bottomRow_liftsUpwardSoMenuFitsBelow() {
        val safe = Rect(32f, 80f, 1048f, 2200f)
        val origin = Rect(0f, 2000f, 1080f, 2180f)

        val placement = computeItemLiftPlacement(
            safeRect = safe,
            origin = origin,
            menuWidth = 820f,
            menuNaturalHeight = 900f,
            gapPx = 24f,
            minMenuHeightPx = 360f,
        )

        assertTrue("Expected row to lift upward from bottom", placement.previewRect.top < origin.top)
        assertTrue("Expected row width clamped inside safe area", placement.previewRect.width <= safe.width + 0.5f)
        assertTrue("Expected menu to stay within safe bottom", placement.menuTop + 900f <= safe.bottom + 1f)
    }

    @Test
    fun itemLiftPlacement_tallCard_scalesProportionallyToLeaveRoomForMenu() {
        val safe = Rect(32f, 80f, 1048f, 1600f)
        val origin = Rect(48f, 200f, 1000f, 1400f)

        val placement = computeItemLiftPlacement(
            safeRect = safe,
            origin = origin,
            menuWidth = 760f,
            menuNaturalHeight = 700f,
            gapPx = 24f,
            minMenuHeightPx = 360f,
        )

        assertTrue(placement.previewRect.height <= safe.height * 0.45f)
        assertEquals(origin.width / origin.height, placement.previewRect.width / placement.previewRect.height, 0.02f)
        assertTrue(placement.menuMaxHeight >= 360f)
    }

    @Test
    fun playerPopoverPlacement_adaptsToTopRightAndBottomLeftButtons() {
        val safe = Rect(32f, 80f, 1048f, 2200f)

        val topRightButton = Rect(920f, 100f, 1020f, 200f)
        val topRight = computePlayerPopoverPlacement(
            safeRect = safe,
            anchorRect = topRightButton,
            menuWidth = 700f,
            menuNaturalHeight = 900f,
            gapPx = 20f,
        )
        assertEquals(0f, topRight.pivotY, 0.001f)
        assertTrue(topRight.pivotX > 0.7f)
        assertEquals(topRightButton.bottom + 20f, topRight.top, 0.5f)
        assertEquals(topRightButton.right - 700f, topRight.left, 0.5f)

        val bottomLeftButton = Rect(48f, 1980f, 148f, 2080f)
        val bottomLeft = computePlayerPopoverPlacement(
            safeRect = safe,
            anchorRect = bottomLeftButton,
            menuWidth = 700f,
            menuNaturalHeight = 900f,
            gapPx = 20f,
        )
        assertEquals(1f, bottomLeft.pivotY, 0.001f)
        assertTrue(bottomLeft.pivotX < 0.3f)
        assertTrue(bottomLeft.top + 900f <= bottomLeftButton.top)
        assertEquals(bottomLeftButton.left, bottomLeft.left, 0.5f)
    }

    @Test
    fun captureController_claimsMatchingPreviewOnceAndTracksHiddenAnchor() {
        val anchor = MediaMenuAnchor(MediaPreviewBacking.Surface())
        val origin = Rect(20f, 40f, 420f, 160f)
        MediaMenuCaptureController.recordPreview(
            CapturedMediaPreview(
                origin = origin,
                bitmap = FakeImageBitmap(),
                anchor = anchor,
                backing = anchor.backing,
                capturedAtMs = 1_000L,
            )
        )

        // Mismatched origin does not claim or consume
        assertNull(MediaMenuCaptureController.claimPreviewFor(Rect(500f, 500f, 600f, 600f), nowMs = 1_100L))
        // Expired TTL does not claim
        assertNull(MediaMenuCaptureController.claimPreviewFor(origin, nowMs = 5_000L))

        MediaMenuCaptureController.recordPreview(
            CapturedMediaPreview(
                origin = origin,
                bitmap = FakeImageBitmap(),
                anchor = anchor,
                backing = anchor.backing,
                capturedAtMs = 1_000L,
            )
        )
        val claimed = MediaMenuCaptureController.claimPreviewFor(origin, nowMs = 1_200L)
        assertNotNull(claimed)
        // Second claim is null because preview was consumed
        assertNull(MediaMenuCaptureController.claimPreviewFor(origin, nowMs = 1_250L))

        assertFalse(MediaMenuCaptureController.isHidden(anchor))
        MediaMenuCaptureController.hideAnchor(anchor)
        assertTrue(MediaMenuCaptureController.isHidden(anchor))
        MediaMenuCaptureController.unhideAnchor(anchor)
        assertFalse(MediaMenuCaptureController.isHidden(anchor))
    }
}
