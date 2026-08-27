package me.bocheng.gadgetlab.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File
import me.bocheng.gadgetlab.R
import me.bocheng.gadgetlab.function.massstorage.MassStorageFunction
import me.bocheng.gadgetlab.root.RootSessionManager
import me.bocheng.gadgetlab.root.RootSessionState
import me.bocheng.gadgetlab.ui.configuration.ConfigurationScreen
import me.bocheng.gadgetlab.ui.configuration.ConfigurationViewModel
import me.bocheng.gadgetlab.ui.diagnostics.DiagnosticsScreen
import me.bocheng.gadgetlab.ui.filesystem.FileSelectorScreen
import me.bocheng.gadgetlab.ui.settings.SettingsScreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GadgetLabApp(
    rootSessionManager: RootSessionManager,
    onExit: () -> Unit,
) {
    val rootState by rootSessionManager.state.collectAsState()

    when (val state = rootState) {
        RootSessionState.RequestingRoot -> RootStartupScreen(
            message = stringResource(R.string.startup_requesting_root),
        )
        RootSessionState.ConnectingService -> RootStartupScreen(
            message = stringResource(R.string.startup_connecting_service),
        )
        RootSessionState.Ready -> GadgetLabMainContent()
        is RootSessionState.Error -> RootStartupScreen(
            message = state.message,
            isError = true,
            onRetry = rootSessionManager::retry,
            onExit = onExit,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GadgetLabMainContent() {
    val navController = rememberNavController()
    val configurationViewModel: ConfigurationViewModel = viewModel()
    var fileSelectionGadget by rememberSaveable { mutableStateOf<String?>(null) }
    var fileSelectionInstance by rememberSaveable { mutableStateOf<String?>(null) }
    var fileSelectionInitialDirectory by rememberSaveable {
        mutableStateOf(File.separator)
    }

    val navBackStackEntry = navController.currentBackStackEntryAsState().value
    val currentDestination = navBackStackEntry?.destination
    val isSelectingFile = currentDestination?.route == FILE_SELECTOR_ROUTE

    fun closeFileSelector() {
        navController.popBackStack()
        fileSelectionGadget = null
        fileSelectionInstance = null
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (isSelectingFile) {
                                R.string.select_backing_file
                            } else {
                                R.string.app_name
                            },
                        ),
                    )
                },
                navigationIcon = {
                    if (isSelectingFile) {
                        IconButton(onClick = ::closeFileSelector) {
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_back),
                                contentDescription = stringResource(R.string.navigate_back),
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (!isSelectingFile) NavigationBar {
                NavigationBarItem(
                    selected = currentDestination
                        ?.hierarchy
                        ?.any { it.route == "configuration" } == true,
                    onClick = {
                        navController.navigate("configuration") {
                            launchSingleTop = true
                            restoreState = true
                            popUpTo("configuration") {
                                saveState = true
                            }
                        }
                    },
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_usb),
                            contentDescription = "Configuration"
                        )
                    },
                    label = { Text(stringResource(R.string.configuration)) }
                )
                NavigationBarItem(
                    selected = currentDestination
                        ?.hierarchy
                        ?.any { it.route == "diagnostics" } == true,
                    onClick = {
                        navController.navigate("diagnostics") {
                            launchSingleTop = true
                            restoreState = true
                            popUpTo("configuration") {
                                saveState = true
                            }
                        }
                    },
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_build),
                            contentDescription = "Diagnostics"
                        )
                    },
                    label = { Text(stringResource(R.string.diagnostics)) }
                )
                NavigationBarItem(
                    selected = currentDestination
                        ?.hierarchy
                        ?.any { it.route == "settings" } == true,
                    onClick = {
                        navController.navigate("settings") {
                            launchSingleTop = true
                            restoreState = true
                            popUpTo("configuration") {
                                saveState = true
                            }
                        }
                    },
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_settings),
                            contentDescription = "Settings"
                        )
                    },
                    label = { Text(stringResource(R.string.settings)) }
                )
            }
        }
    ) { innerPadding ->

        NavHost(
            navController = navController,
            startDestination = "configuration",
            modifier = Modifier.padding(innerPadding)
        ) {

            composable("configuration") {
                ConfigurationScreen(
                    viewModel = configurationViewModel,
                    onSelectBackingFile = { gadgetName, instanceName, currentPath ->
                        fileSelectionGadget = gadgetName
                        fileSelectionInstance = instanceName
                        fileSelectionInitialDirectory = if (currentPath.isBlank()) {
                            File.separator
                        } else {
                            File(currentPath).parent ?: File.separator
                        }
                        navController.navigate(FILE_SELECTOR_ROUTE) {
                            launchSingleTop = true
                        }
                    },
                )
            }

            composable("diagnostics") {
                DiagnosticsScreen()
            }

            composable("settings") {
                SettingsScreen()
            }

            composable(FILE_SELECTOR_ROUTE) {
                FileSelectorScreen(
                    initialDirectory = fileSelectionInitialDirectory,
                    onFileSelected = { path ->
                        val gadgetName = fileSelectionGadget
                        val instanceName = fileSelectionInstance
                        if (gadgetName != null && instanceName != null) {
                            configurationViewModel.updateFunctionAttributes(
                                gadgetName = gadgetName,
                                instanceName = instanceName,
                                updates = mapOf(MassStorageFunction.FILE to path),
                            )
                        }
                        closeFileSelector()
                    },
                )
            }
        }
    }
}

private const val FILE_SELECTOR_ROUTE = "file-selector"
