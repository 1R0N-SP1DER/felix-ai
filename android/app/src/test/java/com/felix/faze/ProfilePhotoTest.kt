package com.felix.faze

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class ProfilePhotoTest {
    @Test fun aWidePictureIsCroppedToItsCentreSquare() {
        assertArrayEquals(intArrayOf(500, 0, 1000), ProfilePhoto.cropSquare(2000, 1000))
        assertArrayEquals(intArrayOf(0, 250, 500), ProfilePhoto.cropSquare(500, 1000))
        assertArrayEquals(intArrayOf(0, 0, 300), ProfilePhoto.cropSquare(300, 300))
    }

    @Test fun bigPhotosAreShrunkWhileLoadingButNeverBelowTheTarget() {
        assertEquals(1, ProfilePhoto.sampleSize(600, 800))
        assertEquals(4, ProfilePhoto.sampleSize(4000, 3000))
        assertEquals(8, ProfilePhoto.sampleSize(4096, 4096))
        assertEquals(1, ProfilePhoto.sampleSize(100, 100))
    }
}
