package com.recora.app.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.recora.app.navigation.Screen
import com.recora.app.R
import com.recora.app.ui.viewmodels.SettingsViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    navController: NavController,
    openAddSheet: Boolean = false,
    openAddTaskSheet: Boolean = false,
    forceTaskPage: Boolean = false,
    settingsViewModel: SettingsViewModel = hiltViewModel()
) {
    val taskScreenEnabled by settingsViewModel.taskScreenEnabled.collectAsState()
    // Page 0: Chat, Page 1: Gallery, Page 2: Task (if enabled)
    val pageCount = if (taskScreenEnabled) 3 else 2
    val pagerState = rememberPagerState(initialPage = 1, pageCount = { pageCount })
    val coroutineScope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(forceTaskPage) {
        if (forceTaskPage && taskScreenEnabled) {
            pagerState.scrollToPage(2)
        }
    }

    Column(Modifier.fillMaxSize()) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f)
        ) { page ->
            when (page) {
                0 -> com.recora.app.ui.screens.ChatScreen(navController = navController)
                1 -> GalleryScreen(navController = navController, openAddSheet = openAddSheet)
                2 -> if (taskScreenEnabled) {
                    TaskScreen(
                        openAddSheet = openAddTaskSheet,
                        onNavigateToMemory = { memoryId ->
                            navController.navigate(Screen.Detail.createRoute(memoryId))
                        }
                    )
                }
            }
        }

        NavigationBar(modifier = Modifier.imePadding()) {
            val selectedPage = pagerState.currentPage
            NavigationBarItem(
                selected = selectedPage == 0,
                onClick = {
                    keyboardController?.hide()
                    coroutineScope.launch { pagerState.animateScrollToPage(0) }
                },
                icon = { Icon(Icons.Default.Forum, contentDescription = null) },
                label = { Text(stringResource(R.string.nav_chat)) },
                alwaysShowLabel = false
            )
            NavigationBarItem(
                selected = selectedPage == 1,
                onClick = {
                    keyboardController?.hide()
                    coroutineScope.launch { pagerState.animateScrollToPage(1) }
                },
                icon = { Icon(Icons.Default.Collections, contentDescription = null) },
                label = { Text(stringResource(R.string.nav_memories)) },
                alwaysShowLabel = false
            )
            if (taskScreenEnabled) {
                NavigationBarItem(
                    selected = selectedPage == 2,
                    onClick = {
                        keyboardController?.hide()
                        coroutineScope.launch { pagerState.animateScrollToPage(2) }
                    },
                    icon = { Icon(Icons.Default.Checklist, contentDescription = null) },
                    label = { Text(stringResource(R.string.nav_tasks)) },
                    alwaysShowLabel = false
                )
            }
        }
    }
}
