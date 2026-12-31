package com.example.presentation.navigation

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.R
import com.example.di.AppContainer
import com.example.presentation.chat.ChatScreen
import com.example.presentation.chat.ChatViewModel
import com.example.presentation.files.FileBrowserScreen
import com.example.presentation.files.FileBrowserViewModel
import com.example.presentation.preview.PreviewScreen
import com.example.presentation.preview.PreviewViewModel
import com.example.presentation.settings.SettingsScreen
import com.example.presentation.settings.SettingsViewModel
import kotlinx.serialization.Serializable

@Serializable
data object RouteChat

@Serializable
data object RouteFiles

@Serializable
data object RouteSettings

@Serializable
data class RoutePreview(
    val editId: Long = -1L,
    val filePath: String = ""
)

private data class TopTab(
    val route: Any,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

@Composable
fun CodeEditorNavHost(
    container: AppContainer,
    modifier: Modifier = Modifier
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val dest = backStack?.destination

    val tabs = listOf(
        TopTab(RouteChat, R.string.nav_chat, Icons.Filled.ChatBubble, Icons.Outlined.ChatBubbleOutline, "nav_chat"),
        TopTab(RouteFiles, R.string.nav_files, Icons.Filled.Folder, Icons.Outlined.Folder, "nav_files"),
        TopTab(RouteSettings, R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
    )

    val showChrome = dest?.hasRoute<RoutePreview>() != true

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth >= 600.dp

        val navigateTab: (Any) -> Unit = { target ->
            navController.navigate(target) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }

        val navContent: @Composable (Modifier) -> Unit = { innerMod ->
            NavHost(
                navController = navController,
                startDestination = RouteChat,
                modifier = innerMod
            ) {
                composable<RouteChat> {
                    val vm: ChatViewModel = viewModel(factory = container.viewModelFactory)
                    ChatScreen(
                        viewModel = vm,
                        onOpenFiles = { navigateTab(RouteFiles) },
                        onOpenSettings = { navigateTab(RouteSettings) },
                        onOpenPreview = { editId ->
                            navController.navigate(RoutePreview(editId = editId))
                        }
                    )
                }
                composable<RouteFiles> {
                    val vm: FileBrowserViewModel = viewModel(factory = container.viewModelFactory)
                    FileBrowserScreen(
                        viewModel = vm,
                        onPreviewFile = { relPath ->
                            navController.navigate(RoutePreview(filePath = relPath))
                        }
                    )
                }
                composable<RouteSettings> {
                    val vm: SettingsViewModel = viewModel(factory = container.viewModelFactory)
                    SettingsScreen(viewModel = vm)
                }
                composable<RoutePreview> { entry ->
                    val args = entry.toRoute<RoutePreview>()
                    val vm: PreviewViewModel = viewModel(factory = container.viewModelFactory)
                    PreviewScreen(
                        viewModel = vm,
                        editId = args.editId.takeIf { it > 0L },
                        filePath = args.filePath.takeIf { it.isNotBlank() },
                        onBack = { navController.popBackStack() }
                    )
                }
            }
        }

        if (isWide && showChrome) {
            Row(modifier = Modifier.fillMaxSize()) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    tabs.forEach { tab ->
                        val selected = when (tab.route) {
                            RouteChat -> dest?.hasRoute<RouteChat>() == true
                            RouteFiles -> dest?.hasRoute<RouteFiles>() == true
                            RouteSettings -> dest?.hasRoute<RouteSettings>() == true
                            else -> false
                        }
                        NavigationRailItem(
                            selected = selected,
                            onClick = { navigateTab(tab.route) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = stringResource(tab.labelRes)
                                )
                            },
                            label = { Text(stringResource(tab.labelRes)) },
                            modifier = Modifier.testTag(tab.testTag)
                        )
                    }
                }
                navContent(Modifier.weight(1f).fillMaxSize())
            }
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.navigationBars,
                bottomBar = {
                    if (showChrome) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 4.dp
                        ) {
                            tabs.forEach { tab ->
                                val selected = when (tab.route) {
                                    RouteChat -> dest?.hasRoute<RouteChat>() == true
                                    RouteFiles -> dest?.hasRoute<RouteFiles>() == true
                                    RouteSettings -> dest?.hasRoute<RouteSettings>() == true
                                    else -> false
                                }
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTab(tab.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primary,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                navContent(
                    Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                )
            }
        }
    }
}
