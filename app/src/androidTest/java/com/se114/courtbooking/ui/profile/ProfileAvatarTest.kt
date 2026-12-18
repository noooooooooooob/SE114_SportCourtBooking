package com.se114.courtbooking.ui.profile

import android.graphics.BitmapFactory
import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.se114.courtbooking.R
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ProfileAvatarTest {
    @Test
    fun savesSquarePhotoForOneAccountAndPreservesItWhenTheNextImageIsUnreadable() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val uid = UUID.randomUUID().toString()
        val avatar = context.avatarFile(uid)
        val photo = "android.resource://${context.packageName}/${R.drawable.court_photo_placeholder}".toUri()
        try {
            context.saveProfileAvatar(uid, photo)
            val saved = avatar.readBytes()
            val bitmap = BitmapFactory.decodeByteArray(saved, 0, saved.size)
            assertEquals(512, bitmap.width)
            assertEquals(512, bitmap.height)
            assertFalse(context.avatarFile("${uid}_other").exists())

            val missing = "android.resource://${context.packageName}/0".toUri()
            assertTrue(runCatching { context.saveProfileAvatar(uid, missing) }.isFailure)
            assertArrayEquals(saved, avatar.readBytes())
        } finally {
            avatar.delete()
        }
    }
}
