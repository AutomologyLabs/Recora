package com.recora.app.ui.screens

import android.Manifest
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.navigation.NavController
import com.recora.app.R
import com.recora.app.navigation.Screen
import java.io.File
import java.util.Objects

@Composable
fun CameraCaptureScreen(navController: NavController) {
    val context = LocalContext.current
    var hasPermission by remember { mutableStateOf(false) }
    var captureCount by remember { mutableStateOf(0) }
    var batchImages by remember { mutableStateOf(listOf<String>()) }
    var batchVideos by remember { mutableStateOf(listOf<String>()) }
    var pendingPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var pendingVideoUri by remember { mutableStateOf<Uri?>(null) }
    var keepShooting by remember { mutableStateOf(true) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasPermission = grants.entries.all { it.value }
    }

    val photoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
        onResult = { success ->
            if (success) {
                pendingPhotoUri?.let { uri ->
                    batchImages = batchImages + uri.toString()
                    captureCount++
                }
            }
            if (keepShooting) {
                pendingPhotoUri = createImageUri(context)
            } else {
                pendingPhotoUri = null
            }
        }
    )

    val videoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CaptureVideo(),
        onResult = { success ->
            if (success) {
                pendingVideoUri?.let { uri ->
                    batchVideos = batchVideos + uri.toString()
                    captureCount++
                }
            }
        }
    )

    val recordPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingVideoUri = createVideoUri(context)
        }
    }

    LaunchedEffect(Unit) {
        permissionLauncher.launch(
            arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        )
    }

    LaunchedEffect(hasPermission) {
        if (hasPermission && keepShooting && pendingPhotoUri == null) {
            pendingPhotoUri = createImageUri(context)
        }
    }

    LaunchedEffect(pendingPhotoUri) {
        pendingPhotoUri?.let { uri ->
            photoLauncher.launch(uri)
        }
    }

    LaunchedEffect(pendingVideoUri) {
        pendingVideoUri?.let { uri ->
            videoLauncher.launch(uri)
        }
    }

    fun finishBatch() {
        keepShooting = false
        pendingPhotoUri = null
        val joined = (batchImages + batchVideos).joinToString(",")
        navController.navigate(Screen.PostCapture.createRoute(imageUri = joined.ifBlank { null })) {
            popUpTo(Screen.CameraCapture.route) { inclusive = true }
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (!hasPermission) {
            Text(stringResource(R.string.camera_requesting_permission))
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.camera_captured_count, captureCount))
                Button(
                    onClick = { finishBatch() },
                    enabled = captureCount > 0
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null)
                    Text(" " + stringResource(R.string.camera_done))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = { pendingVideoUri = createVideoUri(context) }
                    ) {
                        Icon(Icons.Default.Videocam, contentDescription = null)
                        Text(" " + stringResource(R.string.camera_record_video))
                    }
                    Button(
                        onClick = { pendingPhotoUri = createImageUri(context) }
                    ) {
                        Icon(Icons.Default.Circle, contentDescription = null)
                        Text(" " + stringResource(R.string.camera_take_photo))
                    }
                }
            }
        }
    }
}

private fun createImageUri(context: Context): Uri {
    val imageFileName = "JPEG_${System.currentTimeMillis()}_"
    val image = File.createTempFile(imageFileName, ".jpg", context.filesDir)
    return FileProvider.getUriForFile(
        Objects.requireNonNull(context),
        context.packageName + ".provider",
        image
    )
}

private fun createVideoUri(context: Context): Uri {
    val file = File(context.filesDir, "VID_${System.currentTimeMillis()}.mp4")
    return FileProvider.getUriForFile(
        Objects.requireNonNull(context),
        context.packageName + ".provider",
        file
    )
}
