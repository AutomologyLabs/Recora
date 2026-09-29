package com.recora.app.security

import android.content.ComponentName
import android.content.pm.PackageManager
import com.recora.app.ShortcutOverlayActivity
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExportedComponentSecurityTest {
    @Test
    fun overlayShortcutActivityIsNotExternallyExported() {
        val context = RuntimeEnvironment.getApplication()
        val info = context.packageManager.getActivityInfo(
            ComponentName(context, ShortcutOverlayActivity::class.java),
            PackageManager.MATCH_DISABLED_COMPONENTS
        )

        assertFalse("Overlay trampoline must only be callable by app components", info.exported)
    }
}
