package com.recora.app.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseOutExpo
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.navigation.NavController
import com.recora.app.R
import com.recora.app.navigation.Screen
import com.recora.app.ui.viewmodels.SettingsViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OnboardingScreen(
    navController: NavController,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val skipToGallery = {
        viewModel.completeOnboarding()
        navController.navigate(Screen.Gallery.route) {
            popUpTo(Screen.Onboarding.route) { inclusive = true }
        }
    }

    OnboardingPager(onComplete = skipToGallery)
}

/**
 * Stateless onboarding pager. Everything that depends on the page list lives
 * here, so the flow can be exercised without touching stored app data.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OnboardingPager(onComplete: () -> Unit) {
    val pagerState = rememberPagerState(pageCount = { OnboardingPage.count })
    val coroutineScope = rememberCoroutineScope()

    val goToPage: (Int) -> Unit = { target ->
        coroutineScope.launch {
            pagerState.animateScrollToPage(target.coerceIn(0, OnboardingPage.lastIndex))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = false // Force valid selection before moving
        ) { page ->
            when (OnboardingPage.entries[page]) {
                OnboardingPage.WELCOME -> WelcomePage()
                OnboardingPage.RECORAI -> MeetRecoraiPage()
                OnboardingPage.PERMISSIONS -> PermissionsPage()
                OnboardingPage.HOW_IT_WORKS -> HowItWorksPage(
                    onGetStarted = onComplete
                )
            }
        }

        // Back - offered on every page except the first one.
        AnimatedVisibility(
            visible = canGoBack(pagerState.currentPage),
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 8.dp, top = 8.dp)
        ) {
            IconButton(
                onClick = { goToPage(previousPage(pagerState.currentPage)) },
                modifier = Modifier.testTag("onboarding_back")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.common_back)
                )
            }
        }

        // Skip - visible on every page except the final "Get Started" page
        AnimatedVisibility(
            visible = shouldShowSkip(pagerState.currentPage),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(end = 16.dp, top = 8.dp)
        ) {
            TextButton(
                onClick = { onComplete() },
                modifier = Modifier.testTag("onboarding_skip"),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            ) {
                Text(
                    text = stringResource(R.string.common_skip),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        // Page progress + Next FAB
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 48.dp, start = 24.dp, end = 24.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Expanding-pill indicators
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(OnboardingPage.count) { iteration ->
                    val isActive = pagerState.currentPage == iteration
                    val width by animateDpAsState(
                        targetValue = if (isActive) 28.dp else 8.dp,
                        animationSpec = tween(durationMillis = 350, easing = EaseOutExpo),
                        label = "pillWidth"
                    )
                    val color = if (isActive)
                        MaterialTheme.colorScheme.primary
                    else
                        MaterialTheme.colorScheme.outlineVariant
                    Box(
                        modifier = Modifier
                            .size(width = width, height = 8.dp)
                            .clip(CircleShape)
                            .background(color)
                            .testTag("onboarding_indicator_$iteration")
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // Next is only offered while another page exists, so the last page
            // shows a single CTA (Get Started) and never an out-of-range arrow.
            if (canShowNext(pagerState.currentPage)) {
                FloatingActionButton(
                    onClick = { goToPage(nextPage(pagerState.currentPage)) },
                    modifier = Modifier.testTag("onboarding_next"),
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(Icons.Default.ArrowForward, contentDescription = stringResource(R.string.common_next))
                }
            }
        }
    }

    // System Back walks the pager backwards on intermediate pages; on the
    // first page it leaves the app as usual.
    BackHandler(enabled = canGoBack(pagerState.currentPage)) {
        goToPage(previousPage(pagerState.currentPage))
    }
}

@Composable
fun WelcomePage() {
    // Single-shot reveal trigger - animations start as soon as the page composes
    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { revealed = true }

    val heroScale by animateFloatAsState(
        targetValue = if (revealed) 1f else 0.82f,
        animationSpec = tween(durationMillis = 700, easing = EaseOutExpo),
        label = "heroScale"
    )
    val heroAlpha by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(durationMillis = 500, easing = EaseOutExpo),
        label = "heroAlpha"
    )
    val titleAlpha by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(durationMillis = 600, delayMillis = 200, easing = EaseOutExpo),
        label = "titleAlpha"
    )
    val bodyAlpha by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(durationMillis = 600, delayMillis = 400, easing = EaseOutExpo),
        label = "bodyAlpha"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 32.dp, end = 32.dp, bottom = 96.dp)
            .testTag("onboarding_page_welcome"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Hero - icon nested inside two soft circular halos for atmospheric depth
        Box(
            modifier = Modifier
                .size(220.dp)
                .scale(heroScale)
                .alpha(heroAlpha),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(220.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f))
            )
            Box(
                modifier = Modifier
                    .size(160.dp)
                    .clip(CircleShape)
                    .background(com.recora.app.ui.theme.LogoGradient)
                    .border(2.dp, com.recora.app.ui.theme.LogoEdge, CircleShape)
            )
            Image(
                painter = androidx.compose.ui.res.painterResource(id = com.recora.app.R.drawable.ic_launcher_foreground),
                contentDescription = stringResource(R.string.settings_cd_app_icon),
                // 1.5x the circle: the same crop a launcher applies to the foreground.
                modifier = Modifier.requiredSize(240.dp)
            )
        }

        Spacer(modifier = Modifier.height(40.dp))

        Text(
            text = stringResource(R.string.onboarding_brand_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 2.sp,
            modifier = Modifier.alpha(titleAlpha)
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = stringResource(R.string.onboarding_brand_title),
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.alpha(titleAlpha)
        )

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = stringResource(R.string.onboarding_brand_tagline),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.alpha(bodyAlpha)
        )

        Spacer(modifier = Modifier.height(32.dp))

        // Privacy assurance - small, set apart with a tertiary tint to give it weight
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f),
            modifier = Modifier.alpha(bodyAlpha)
        ) {
            Text(
                text = stringResource(R.string.onboarding_privacy_chip),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
fun MeetRecoraiPage() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 32.dp, end = 32.dp, top = 32.dp, bottom = 96.dp)
            .testTag("onboarding_page_recorai"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, shape = CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(44.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }

        Spacer(modifier = Modifier.height(28.dp))

        Text(
            text = stringResource(R.string.onboarding_meet_recorai_title),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = stringResource(R.string.onboarding_meet_recorai_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(24.dp))

        // What Recorai does, with theme-consistent colors so text stays
        // readable in both light and dark themes.
        listOf(
            Triple(Icons.Default.Memory, R.string.onboarding_recorai_point1_title, R.string.onboarding_recorai_point1_body),
            Triple(Icons.Default.Mic, R.string.onboarding_recorai_point2_title, R.string.onboarding_recorai_point2_body),
            Triple(Icons.Default.Security, R.string.onboarding_recorai_point3_title, R.string.onboarding_recorai_point3_body)
        ).forEach { (icon, titleRes, bodyRes) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column {
                    Text(
                        text = stringResource(titleRes),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(bodyRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun PermissionsPage() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Only the two optional permissions Recora can explain at first launch are
    // requested here. Camera and microphone are requested by the capture and
    // recording features when they are actually used.
    val optionalPermissions = remember {
        listOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.READ_MEDIA_IMAGES)
    }

    var hasNotificationPermission by remember { mutableStateOf(false) }
    var hasCameraPermission by remember { mutableStateOf(false) }
    var hasAudioPermission by remember { mutableStateOf(false) }
    var hasMediaPermission by remember { mutableStateOf(false) }
    var hasOverlayPermission by remember { mutableStateOf(false) }

    val checkPermissions = {
        hasNotificationPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        hasMediaPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
        hasCameraPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        hasAudioPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        hasOverlayPermission = Settings.canDrawOverlays(context)
    }

    // Read the real permission state on first composition, not only after a
    // lifecycle event, so the page never shows a stale "not granted" state.
    LaunchedEffect(Unit) { checkPermissions() }

    // Refresh when returning from Android Settings.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                checkPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
        onResult = { checkPermissions() }
    )

    val openOverlaySettings = {
        val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
        context.startActivity(intent)
    }

    // The button state tracks exactly the permissions this button requests.
    val allOptionalGranted = hasNotificationPermission && hasMediaPermission

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 24.dp, end = 24.dp, bottom = 96.dp)
            .testTag("onboarding_page_permissions"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.onboarding_powers_title),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = stringResource(R.string.onboarding_powers_body),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = stringResource(R.string.onboarding_media_access_explainer),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
        )

        Spacer(modifier = Modifier.height(8.dp))

        PermissionItem(
            icon = Icons.Default.Notifications,
            title = stringResource(R.string.onboarding_perm_notifications_title),
            desc = stringResource(R.string.onboarding_perm_notifications_desc),
            isGranted = hasNotificationPermission,
            actionable = true,
            onClick = { launcher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) }
        )

        Spacer(modifier = Modifier.height(12.dp))

        PermissionItem(
            icon = Icons.Default.CameraAlt,
            title = stringResource(R.string.onboarding_perm_camera_title),
            desc = stringResource(R.string.onboarding_perm_camera_desc),
            isGranted = hasCameraPermission,
            actionable = false
        )

        Spacer(modifier = Modifier.height(12.dp))

        PermissionItem(
            icon = Icons.Default.Mic,
            title = stringResource(R.string.onboarding_perm_mic_title),
            desc = stringResource(R.string.onboarding_perm_mic_desc),
            isGranted = hasAudioPermission,
            actionable = false
        )

        Spacer(modifier = Modifier.height(12.dp))

        PermissionItem(
            icon = Icons.Default.PhotoLibrary,
            title = stringResource(R.string.onboarding_perm_media_title),
            desc = stringResource(R.string.onboarding_perm_media_desc),
            isGranted = hasMediaPermission,
            actionable = true,
            onClick = { launcher.launch(arrayOf(Manifest.permission.READ_MEDIA_IMAGES)) }
        )

        Spacer(modifier = Modifier.height(12.dp))

        PermissionItem(
            icon = Icons.Default.Layers,
            title = stringResource(R.string.onboarding_perm_overlay_title),
            desc = stringResource(R.string.onboarding_perm_overlay_desc),
            isGranted = hasOverlayPermission,
            actionable = true,
            onClick = { if (!hasOverlayPermission) openOverlaySettings() }
        )

        Spacer(modifier = Modifier.height(24.dp))

        Button(
            onClick = { launcher.launch(optionalPermissions.toTypedArray()) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            enabled = !allOptionalGranted
        ) {
            Text(
                if (allOptionalGranted) stringResource(R.string.onboarding_standard_granted)
                else stringResource(R.string.onboarding_grant_standard)
            )
        }

        if (!hasOverlayPermission) {
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(
                onClick = { openOverlaySettings() },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(stringResource(R.string.onboarding_enable_overlay))
            }
        }
    }
}

@Composable
fun PermissionItem(
    icon: ImageVector,
    title: String,
    desc: String,
    isGranted: Boolean,
    actionable: Boolean = false,
    onClick: () -> Unit = {}
) {
    val interactive = actionable && !isGranted
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (interactive) {
                    Modifier
                        .clickable(onClick = onClick)
                        .semantics { role = Role.Button }
                } else {
                    Modifier
                }
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        }
        
        Spacer(modifier = Modifier.width(16.dp))
        
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(text = desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        if (isGranted) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = stringResource(R.string.onboarding_cd_granted),
                tint = MaterialTheme.colorScheme.primary
            )
        } else if (actionable) {
             Icon(
                imageVector = Icons.Default.ArrowForward,
                contentDescription = stringResource(R.string.onboarding_cd_enable),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
fun HowItWorksPage(onGetStarted: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 32.dp)
            .testTag("onboarding_page_how_it_works"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.onboarding_how_it_works_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )

            Spacer(modifier = Modifier.height(48.dp))

            StepItem(number = "1", title = stringResource(R.string.onboarding_step_capture_title), desc = stringResource(R.string.onboarding_step_capture_desc))
            Spacer(modifier = Modifier.height(24.dp))
            StepItem(number = "2", title = stringResource(R.string.onboarding_step_process_title), desc = stringResource(R.string.onboarding_step_process_desc))
            Spacer(modifier = Modifier.height(24.dp))
            StepItem(number = "3", title = stringResource(R.string.onboarding_step_recall_title), desc = stringResource(R.string.onboarding_step_recall_desc))

            Spacer(modifier = Modifier.height(24.dp))
        }

        // The final CTA stays pinned so it can never be pushed off-screen by
        // long copy or a large font scale.
        Button(
            onClick = onGetStarted,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 72.dp)
                .height(56.dp)
                .testTag("onboarding_get_started"),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary
            )
        ) {
            Text(
                text = stringResource(R.string.onboarding_get_started),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun StepItem(number: String, title: String, desc: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.width(20.dp))

        Column(modifier = Modifier.padding(top = 4.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = desc,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
