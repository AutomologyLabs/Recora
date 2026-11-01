package com.recora.app.importer

import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A share with several images must deliver the same image URIs a single
 * share delivers, and must not accept anything but foreign content URIs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SharedImageIntentsTest {

    private val ownAuthority = "com.recora.app.provider"

    private fun shareIntent(vararg uris: String): Intent =
        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/*"
            putParcelableArrayListExtra(
                Intent.EXTRA_STREAM,
                ArrayList(uris.map { Uri.parse(it) })
            )
        }

    @Test
    fun keepsEverySharedImageInOrder() {
        val intent = shareIntent(
            "content://media/external/images/media/1",
            "content://media/external/images/media/2",
            "content://media/external/images/media/3"
        )

        assertEquals(
            listOf(
                "content://media/external/images/media/1",
                "content://media/external/images/media/2",
                "content://media/external/images/media/3"
            ),
            sharedImageUris(intent, ownAuthority)
        )
    }

    @Test
    fun rejectsUrisOfTheAppsOwnProvider() {
        val intent = shareIntent(
            "content://com.recora.app.provider/images/own.jpg",
            "content://media/external/images/media/7"
        )

        assertEquals(listOf("content://media/external/images/media/7"), sharedImageUris(intent, ownAuthority))
    }

    @Test
    fun rejectsUrisThatAreNotContentUris() {
        val intent = shareIntent(
            "file:///data/user/0/com.recora.app/files/images/secret.jpg",
            "content://media/external/images/media/9"
        )

        assertEquals(listOf("content://media/external/images/media/9"), sharedImageUris(intent, ownAuthority))
    }

    @Test
    fun aShareWithoutImagesHasNothingToImport() {
        assertTrue(sharedImageUris(shareIntent(), ownAuthority).isEmpty())
        assertTrue(sharedImageUris(Intent(Intent.ACTION_SEND_MULTIPLE), ownAuthority).isEmpty())
        assertTrue(sharedImageUris(null, ownAuthority).isEmpty())
    }
}
