package com.recora.app.importer

import android.content.Intent
import android.net.Uri
import com.recora.app.utils.InputGuard

/**
 * Reads the image URIs of a share intent.
 *
 * Only content URIs of other apps are accepted; the app's own files are
 * rejected so a share cannot feed the app its own data.
 */
fun sharedImageUris(intent: Intent?, ownFileProviderAuthority: String): List<String> =
    intent?.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
        ?.mapNotNull { InputGuard.sanitizeSharedImageUri(it, ownFileProviderAuthority) }
        ?.map { it.toString() }
        .orEmpty()
