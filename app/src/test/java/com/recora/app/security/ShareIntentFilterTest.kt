package com.recora.app.security

import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.app.Application
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The app must offer itself in the share sheet for several images, and that
 * entry point has to stay exported for other apps to reach it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class ShareIntentFilterTest {

    private fun handlers(action: String): List<ResolveInfo> {
        val context = RuntimeEnvironment.getApplication()
        return context.packageManager.queryIntentActivities(
            Intent(action).setType("image/*"),
            PackageManager.MATCH_DEFAULT_ONLY
        )
    }

    @Test
    fun theShareSheetOffersTheAppForSeveralImages() {
        val names = handlers(Intent.ACTION_SEND_MULTIPLE).map { it.activityInfo.name }

        assertTrue(
            "ACTION_SEND_MULTIPLE must reach Recora, got $names",
            names.any { it.contains("ShareOpenInApp") }
        )
    }

    @Test
    fun theShareSheetStillOffersTheAppForASingleImage() {
        val names = handlers(Intent.ACTION_SEND).map { it.activityInfo.name }

        assertTrue(
            "ACTION_SEND must reach Recora, got $names",
            names.any { it.contains("ShareOpenInApp") }
        )
    }
}
