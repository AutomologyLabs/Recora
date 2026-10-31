package com.recora.app.navigation

import android.net.Uri
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.recora.app.ui.screens.*

sealed class Screen(val route: String) {
    object Onboarding : Screen("onboarding")
    object Gallery : Screen("gallery")
    object Settings : Screen("settings")

    object CameraCapture : Screen("camera_capture")

    object TextInput : Screen("text_input?imageUri={imageUri}&audioUri={audioUri}&userText={userText}&bookmarkUrl={bookmarkUrl}&memoryId={memoryId}") {
        fun createRoute(imageUri: String? = null, audioUri: String? = null, userText: String? = null, bookmarkUrl: String? = null, memoryId: Int? = null): String {
            return "text_input?imageUri=${imageUri ?: ""}&audioUri=${audioUri ?: ""}&userText=${userText ?: ""}&bookmarkUrl=${bookmarkUrl ?: ""}&memoryId=${memoryId ?: ""}"
        }
    }

    object AudioCapture : Screen("audio_capture?imageUri={imageUri}&audioUri={audioUri}&userText={userText}&bookmarkUrl={bookmarkUrl}&memoryId={memoryId}") {
        fun createRoute(imageUri: String? = null, audioUri: String? = null, userText: String? = null, bookmarkUrl: String? = null, memoryId: Int? = null): String {
            return "audio_capture?imageUri=${imageUri ?: ""}&audioUri=${audioUri ?: ""}&userText=${userText ?: ""}&bookmarkUrl=${bookmarkUrl ?: ""}&memoryId=${memoryId ?: ""}"
        }
    }

    object PostCapture : Screen("post_capture?imageUri={imageUri}&videoUris={videoUris}&audioUri={audioUri}&userText={userText}&bookmarkUrl={bookmarkUrl}&memoryId={memoryId}&pendingImages={pendingImages}&importMode={importMode}") {
        fun createRoute(imageUri: String? = null, videoUris: String? = null, audioUri: String? = null, userText: String? = null, bookmarkUrl: String? = null, memoryId: Int? = null, pendingImages: Int = 0, importMode: String? = null): String {
            return "post_capture?imageUri=${imageUri ?: ""}&videoUris=${videoUris ?: ""}&audioUri=${audioUri ?: ""}&userText=${userText ?: ""}&bookmarkUrl=${bookmarkUrl ?: ""}&memoryId=${memoryId ?: ""}&pendingImages=${pendingImages}&importMode=${importMode ?: ""}"
        }
    }

    object PostCaptureEdit : Screen("post_capture_edit/{memoryId}") {
        fun createRoute(memoryId: Int) = "post_capture_edit/$memoryId"
        const val URI_PATTERN = "recora://post-capture-edit/{memoryId}"
    }

    object Detail : Screen("detail/{memoryId}?context={context}") {
        /**
         * The route carries the browsing context of the viewer, not the list
         * of memories: a context is a kind of list, an identifier and the
         * selected memory, so it stays small for any library size.
         */
        fun createRoute(
            memoryId: Int,
            context: com.recora.app.domain.ViewerContext? = null
        ): String =
            if (context == null) "detail/$memoryId"
            else "detail/$memoryId?context=${com.recora.app.domain.ViewerContext.encode(context)}"
    }

    object CollectionDetail : Screen("collection/{collectionId}") {
        fun createRoute(collectionId: Int) = "collection/$collectionId"
    }

    object BookmarkInput : Screen("bookmark_input") {
        fun createRoute() = "bookmark_input"
    }

    object AdvancedSettings : Screen("advanced_settings")

    // Add Task with Sheet trigger
    object TaskManager : Screen("task_manager?openAddSheet={openAddSheet}") {
        fun createRoute(openAddSheet: Boolean = false) = "task_manager?openAddSheet=$openAddSheet"
    }
    
    // Post Capture with URL Sheet trigger
    object PostCaptureUrl : Screen("post_capture_url?openUrlSheet={openUrlSheet}") {
        fun createRoute(openUrlSheet: Boolean = false) = "post_capture_url?openUrlSheet=$openUrlSheet"
    }
}

@Composable
fun AppNavigation(
    isOnboardingCompleted: Boolean = true,
    sharedImageUri: String? = null,
    sharedText: String? = null,
    sharedPendingImages: Int = 0,
    shortcutAction: String? = null,
    navigateToRoute: String? = null
) {
    val navController = rememberNavController()
    val startDestination = if (isOnboardingCompleted) Screen.Gallery.route else Screen.Onboarding.route

    // Handle direct navigation. The route comes from intent extras that any app
    // can set on the exported MainActivity, so it is validated against known routes.
    LaunchedEffect(navigateToRoute) {
        val allowedRoutes = setOf(
            Screen.Gallery.route, Screen.Settings.route,
            Screen.CameraCapture.route, Screen.BookmarkInput.route,
            Screen.PostCaptureUrl.route
        )
        if (navigateToRoute != null && navigateToRoute.split("?").first() in allowedRoutes) {
            navController.navigate(navigateToRoute) {
            }
        }
    }

    // Handle share intents - navigate to PostCaptureScreen
    LaunchedEffect(sharedImageUri, sharedText) {
        if (sharedImageUri != null || sharedText != null) {
            // URL encode the text to handle special characters
            val encodedText = sharedText?.let { 
                java.net.URLEncoder.encode(it, "UTF-8") 
            }
            
            // Extract URL from text if present
            val urlRegex = "(https?://\\S+)".toRegex()
            val bookmarkUrl = sharedText?.let { urlRegex.find(it)?.value }?.let { com.recora.app.utils.InputGuard.sanitizeUrl(it) }
            
            navController.navigate(
                Screen.PostCapture.createRoute(
                    imageUri = sharedImageUri,
                    audioUri = null,
                    userText = encodedText,
                    bookmarkUrl = bookmarkUrl
                )
            ) {
                popUpTo(Screen.Gallery.route) { inclusive = false }
            }
        }
    }

    // Several shared images arrive through the pending import store and get
    // the same organization choice as images picked inside the app.
    LaunchedEffect(sharedPendingImages) {
        if (sharedPendingImages > 0) {
            navController.navigate(
                Screen.PostCapture.createRoute(pendingImages = sharedPendingImages)
            ) {
                popUpTo(Screen.Gallery.route) { inclusive = false }
            }
        }
    }

    // Handle shortcuts
    LaunchedEffect(shortcutAction) {
        when (shortcutAction) {
            "record_audio" -> {
                navController.navigate(Screen.AudioCapture.createRoute(null, null, null, null))
            }
            "text_note" -> {
                navController.navigate(Screen.TextInput.createRoute(null, null, null, null))
            }
            "camera_capture" -> {
                navController.navigate(Screen.CameraCapture.route)
            }
            // "add_memory" will need to trigger bottom sheet in GalleryScreen
            // This is handled differently as it's not a separate screen
        }
    }

    NavHost(navController = navController, startDestination = startDestination) {
        composable(Screen.Onboarding.route) {
            OnboardingScreen(navController = navController)
        }
        composable(Screen.Gallery.route) {
            GalleryScreen(navController = navController, openAddSheet = shortcutAction == "add_memory")
        }
        composable(
            route = Screen.Settings.route,
            enterTransition = {
                slideInHorizontally(initialOffsetX = { it }) + fadeIn()
            },
            exitTransition = {
                slideOutHorizontally(targetOffsetX = { -it }) + fadeOut()
            },
            popEnterTransition = {
                slideInHorizontally(initialOffsetX = { -it }) + fadeIn()
            },
            popExitTransition = {
                slideOutHorizontally(targetOffsetX = { it }) + fadeOut()
            }
        ) {
            SettingsScreen(navController = navController)
        }
        composable(
            route = Screen.AdvancedSettings.route,
            enterTransition = { slideInHorizontally(initialOffsetX = { it }) + fadeIn() },
            exitTransition = { slideOutHorizontally(targetOffsetX = { -it }) + fadeOut() },
            popEnterTransition = { slideInHorizontally(initialOffsetX = { -it }) + fadeIn() },
            popExitTransition = { slideOutHorizontally(targetOffsetX = { it }) + fadeOut() }
        ) {
            AdvancedSettingsScreen(navController = navController)
        }
        composable(
            route = Screen.TextInput.route,
            arguments = listOf(
                navArgument("imageUri") { type = NavType.StringType; nullable = true },
                navArgument("audioUri") { type = NavType.StringType; nullable = true },
                navArgument("userText") { type = NavType.StringType; nullable = true },
                navArgument("bookmarkUrl") { type = NavType.StringType; nullable = true },
                navArgument("memoryId") { type = NavType.StringType; nullable = true } // StringType because IntType nullable is tricky in nav, we'll parse
            )
        ) { backStackEntry ->
            val imageUri = backStackEntry.arguments?.getString("imageUri")?.takeIf { it.isNotEmpty() }
            val audioUri = backStackEntry.arguments?.getString("audioUri")?.takeIf { it.isNotEmpty() }
            val userText = backStackEntry.arguments?.getString("userText")?.takeIf { it.isNotEmpty() }
            val bookmarkUrl = backStackEntry.arguments?.getString("bookmarkUrl")?.takeIf { it.isNotEmpty() }
            val memoryIdStr = backStackEntry.arguments?.getString("memoryId")
            val memoryId = if (memoryIdStr.isNullOrEmpty()) null else memoryIdStr.toIntOrNull()

            TextInputScreen(
                navController = navController,
                existingImageUri = imageUri,
                existingAudioUri = audioUri,
                existingUserText = userText,
                existingBookmarkUrl = bookmarkUrl,
                memoryId = memoryId
            )
        }

        composable(Screen.CameraCapture.route) {
            CameraCaptureScreen(navController = navController)
        }
        composable(
            route = Screen.AudioCapture.route,
            arguments = listOf(
                navArgument("imageUri") { type = NavType.StringType; nullable = true },
                navArgument("audioUri") { type = NavType.StringType; nullable = true },
                navArgument("userText") { type = NavType.StringType; nullable = true },
                navArgument("bookmarkUrl") { type = NavType.StringType; nullable = true },
                navArgument("memoryId") { type = NavType.StringType; nullable = true }
            )
        ) { backStackEntry ->
            val imageUri = backStackEntry.arguments?.getString("imageUri")?.takeIf { it.isNotEmpty() }
            val audioUri = backStackEntry.arguments?.getString("audioUri")?.takeIf { it.isNotEmpty() }
            val userText = backStackEntry.arguments?.getString("userText")?.takeIf { it.isNotEmpty() }
            val bookmarkUrl = backStackEntry.arguments?.getString("bookmarkUrl")?.takeIf { it.isNotEmpty() }
            val memoryIdStr = backStackEntry.arguments?.getString("memoryId")
            val memoryId = if (memoryIdStr.isNullOrEmpty()) null else memoryIdStr.toIntOrNull()

            AudioCaptureScreen(
                navController = navController,
                existingImageUri = imageUri,
                existingAudioUri = audioUri,
                existingUserText = userText,
                existingBookmarkUrl = bookmarkUrl,
                memoryId = memoryId
            )
        }
        composable(
            route = Screen.PostCapture.route,
            arguments = listOf(
                navArgument("imageUri") { type = NavType.StringType; nullable = true },
                navArgument("videoUris") { type = NavType.StringType; nullable = true },
                navArgument("audioUri") { type = NavType.StringType; nullable = true },
                navArgument("userText") { type = NavType.StringType; nullable = true },
                navArgument("bookmarkUrl") { type = NavType.StringType; nullable = true },
                navArgument("memoryId") { type = NavType.StringType; nullable = true },
                navArgument("pendingImages") { type = NavType.IntType; defaultValue = 0 },
                navArgument("importMode") { type = NavType.StringType; nullable = true }
            )
        ) { backStackEntry ->
            val imageUri = backStackEntry.arguments?.getString("imageUri")?.takeIf { it.isNotEmpty() }
            val videoUris = backStackEntry.arguments?.getString("videoUris")?.takeIf { it.isNotEmpty() }
            val audioUri = backStackEntry.arguments?.getString("audioUri")?.takeIf { it.isNotEmpty() }
            val userText = backStackEntry.arguments?.getString("userText")?.takeIf { it.isNotEmpty() }
            val bookmarkUrl = backStackEntry.arguments?.getString("bookmarkUrl")?.takeIf { it.isNotEmpty() }
            val memoryIdStr = backStackEntry.arguments?.getString("memoryId")
            val memoryId = if (memoryIdStr.isNullOrEmpty()) null else memoryIdStr.toIntOrNull()
            val pendingImages = backStackEntry.arguments?.getInt("pendingImages") ?: 0
            val importMode = backStackEntry.arguments?.getString("importMode")?.takeIf { it.isNotEmpty() }

            PostCaptureScreen(
                navController = navController,
                initialImageUri = imageUri,
                initialVideoUris = videoUris?.split(","),
                initialAudioUri = audioUri,
                initialUserText = userText,
                initialBookmarkUrl = bookmarkUrl,
                memoryId = memoryId,
                pendingImages = pendingImages,
                importMode = importMode
            )
        }
        // New route for opening URL sheet directly
        composable(
            route = Screen.PostCaptureUrl.route,
            arguments = listOf(navArgument("openUrlSheet") { type = NavType.BoolType; defaultValue = false })
        ) { backStackEntry ->
            val openUrlSheet = backStackEntry.arguments?.getBoolean("openUrlSheet") ?: false
            PostCaptureScreen(
                navController = navController,
                openUrlSheet = openUrlSheet
            )
        }

        composable(
            route = Screen.PostCaptureEdit.route,
            arguments = listOf(navArgument("memoryId") { type = NavType.IntType }),
            deepLinks = listOf(androidx.navigation.navDeepLink { uriPattern = Screen.PostCaptureEdit.URI_PATTERN })
        ) { backStackEntry ->
            val memoryId = backStackEntry.arguments?.getInt("memoryId") ?: 0
            PostCaptureScreen(
                navController = navController,
                memoryId = memoryId
            )
        }
        composable(
            route = Screen.Detail.route,
            arguments = listOf(
                navArgument("memoryId") { type = NavType.IntType },
                navArgument("context") { type = NavType.StringType; defaultValue = "" }
            ),
            deepLinks = listOf(androidx.navigation.navDeepLink { uriPattern = "recora://detail/{memoryId}" })
        ) { backStackEntry ->
            val memoryId = backStackEntry.arguments?.getInt("memoryId") ?: 0
            // A broken or missing context falls back to the single memory, so
            // a stale route can never crash the app.
            val viewerContext = com.recora.app.domain.ViewerContext.decode(
                backStackEntry.arguments?.getString("context")
            ) ?: com.recora.app.domain.ViewerContext.single(memoryId)
            MemoryDetailScreen(
                navController = navController,
                memoryId = memoryId,
                viewerContext = viewerContext
            )
        }
        composable(
            route = Screen.CollectionDetail.route,
            arguments = listOf(navArgument("collectionId") { type = NavType.IntType })
        ) { backStackEntry ->
            val collectionId = backStackEntry.arguments?.getInt("collectionId") ?: 0
            CollectionDetailScreen(navController = navController, collectionId = collectionId)
        }
        composable(Screen.BookmarkInput.route) {
            BookmarkInputScreen(navController = navController)
        }
        
        // Task Manager specific route for direct access
        composable(
            route = Screen.TaskManager.route,
            arguments = listOf(navArgument("openAddSheet") { type = NavType.BoolType; defaultValue = false })
        ) { backStackEntry ->
             val openAddSheet = backStackEntry.arguments?.getBoolean("openAddSheet") ?: false
             TaskScreen(
                 openAddSheet = openAddSheet,
                 onNavigateToMemory = { memoryId ->
                     navController.navigate(Screen.Detail.createRoute(memoryId))
                 },
                 onNavigateUp = { navController.navigateUp() }
             )
        }
    }
}
