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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Text
import androidx.compose.material3.ExperimentalMaterial3Api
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
import com.recora.app.ui.components.rememberTapHaptics
import java.io.File
import java.util.Objects

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraCaptureScreen(navController: NavController) {
    val context = LocalContext.current
    val tapHaptics = rememberTapHaptics()
    var hasPermission by remember { mutableStateOf(false) }
    var captureCount by remember { mutableStateOf(0) }
    var batchImages by remember { mutableStateOf(listOf<String>()) }
    var batchVideos by remember { mutableStateOf(listOf<String>()) }
    var pendingPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var pendingVideoUri by remember { mutableStateOf<Uri?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasPermission = grants[Manifest.permission.CAMERA] == true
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
            pendingPhotoUri = null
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
            pendingVideoUri = null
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
        permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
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
        pendingPhotoUri = null
        pendingVideoUri = null
        navController.navigate(
            Screen.PostCapture.createRoute(
                imageUri = batchImages.joinToString(",").ifBlank { null },
                videoUris = batchVideos.joinToString(",").ifBlank { null }
            )
        ) {
            popUpTo(Screen.CameraCapture.route) { inclusive = true }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.camera_title)) },
                navigationIcon = {
                    IconButton(onClick = {
                        tapHaptics()
                        navController.popBackStack()
                    }) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close))
                    }
                }
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            if (!hasPermission) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.camera_requesting_permission))
                    TextButton(onClick = { permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA)) }) {
                        Text(stringResource(R.string.common_grant_permission))
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(stringResource(R.string.camera_captured_count, captureCount))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = {
                            tapHaptics()
                            pendingPhotoUri = createImageUri(context)
                        }) {
                            Icon(Icons.Default.Circle, contentDescription = null)
                            Text(" " + stringResource(R.string.camera_take_photo))
                        }
                        Button(onClick = {
                            tapHaptics()
                            if (androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                                pendingVideoUri = createVideoUri(context)
                            } else {
                                recordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }) {
                            Icon(Icons.Default.Videocam, contentDescription = null)
                            Text(" " + stringResource(R.string.camera_record_video))
                        }
                    }
                    Button(onClick = {
                        tapHaptics()
                        finishBatch()
                    }, enabled = captureCount > 0) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null)
                        Text(" " + stringResource(R.string.camera_done))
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
