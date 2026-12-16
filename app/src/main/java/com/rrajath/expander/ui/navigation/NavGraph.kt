package com.rrajath.expander.ui.navigation

import android.net.Uri
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.rrajath.expander.data.AppDatabase
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.rrajath.expander.ui.SnippetViewModel
import com.rrajath.expander.ui.screens.AddEditSnippetScreen
import com.rrajath.expander.ui.screens.SettingsScreen
import com.rrajath.expander.ui.screens.SnippetListScreen
import com.rrajath.expander.util.ImportExportManager
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry

/**
 * Only the screen that is on top and resumed may navigate. A quick double tap on
 * Save or Back used to pop twice and leave the app on an empty screen.
 */
private fun NavHostController.popFrom(entry: NavBackStackEntry) {
    if (entry.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && currentBackStackEntry == entry) {
        popBackStack()
    }
}

private fun NavHostController.openFrom(entry: NavBackStackEntry, route: String) {
    if (entry.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
        navigate(route) { launchSingleTop = true }
    }
}

sealed class Screen(val route: String) {
    object SnippetList : Screen("snippet_list")
    object AddSnippet : Screen("add_snippet?prefillExpansion={prefillExpansion}") {
        fun createRoute(prefillExpansion: String? = null): String =
            if (prefillExpansion == null) {
                "add_snippet"
            } else {
                "add_snippet?prefillExpansion=${Uri.encode(prefillExpansion)}"
            }
    }
    object EditSnippet : Screen("edit_snippet/{snippetId}") {
        fun createRoute(snippetId: Long) = "edit_snippet/$snippetId"
    }
    object Settings : Screen("settings")
}

@Composable
fun NavGraph(
    navController: NavHostController,
    initialExpansion: String? = null,
    viewModel: SnippetViewModel = viewModel()
) {
    // Navigate to Add Snippet when launched via ACTION_PROCESS_TEXT. Remember that it
    // happened, so rotating the phone does not stack a second Add screen.
    var handledProcessText by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (initialExpansion != null && !handledProcessText) {
            handledProcessText = true
            navController.navigate(Screen.AddSnippet.createRoute(initialExpansion))
        }
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val snippets by viewModel.snippets.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val sortMode by viewModel.sortMode.collectAsState()

    // Export launcher
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        uri?.let {
            scope.launch {
                val result = ImportExportManager.exportSnippets(context, it)
                result.onSuccess {
                    Toast.makeText(context, "문구 ${it}개를 백업했습니다.", Toast.LENGTH_SHORT).show()
                }.onFailure { error ->
                    Toast.makeText(context, "백업 실패: ${error.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    var pending by remember { mutableStateOf<ImportExportManager.Preview?>(null) }
    pending?.let { preview ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("문구를 불러올까요?") },
            text = { Text("추가 ${preview.rows.size}개 · 중복 ${preview.skipped}개 제외\n\n기존 문구는 유지됩니다. 트리거가 같아도 내용이 다르면 추가합니다.") },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("취소") } },
            confirmButton = {
                TextButton(enabled = preview.rows.isNotEmpty(), onClick = {
                    pending = null
                    scope.launch {
                        val message = try {
                            val count = AppDatabase.getDatabase(context).snippetDao().restore(preview.rows)
                            viewModel.updateSearchQuery("")
                            "문구 ${count}개를 불러왔습니다."
                        } catch (error: Exception) {
                            "복원에 실패했습니다."
                        }
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                    }
                }) { Text("불러오기") }
            }
        )
    }

    // Import launcher
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            scope.launch {
                val result = ImportExportManager.importSnippets(context, it)
                result.onSuccess { preview ->
                    pending = preview
                }.onFailure { error ->
                    Toast.makeText(context, "백업 JSON 파일을 확인해 주세요.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = Screen.SnippetList.route
    ) {
        composable(Screen.SnippetList.route) { entry ->
            SnippetListScreen(
                snippets = snippets,
                searchQuery = searchQuery,
                sortMode = sortMode,
                onSearchQueryChange = viewModel::updateSearchQuery,
                onSortModeChange = viewModel::updateSortMode,
                onSnippetClick = { snippetId ->
                    navController.openFrom(entry, Screen.EditSnippet.createRoute(snippetId))
                },
                onSnippetDelete = viewModel::deleteSnippet,
                onSnippetRestore = viewModel::restoreSnippet,
                onSnippetToggle = viewModel::toggleSnippetEnabled,
                onAddClick = {
                    navController.openFrom(entry, Screen.AddSnippet.createRoute())
                },
                onSettingsClick = {
                    navController.openFrom(entry, Screen.Settings.route)
                }
            )
        }

        composable(
            route = Screen.AddSnippet.route,
            arguments = listOf(
                navArgument("prefillExpansion") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) { backStackEntry ->
            val prefillExpansion = backStackEntry.arguments?.getString("prefillExpansion")
            AddEditSnippetScreen(
                snippet = null,
                initialExpansion = prefillExpansion,
                existingTriggers = remember(snippets) { snippets.mapTo(HashSet()) { it.trigger.lowercase() } },
                onSave = { trigger, expansion, alias ->
                    viewModel.insertSnippet(trigger, expansion, alias) {
                        navController.popFrom(backStackEntry)
                    }
                },
                onNavigateBack = {
                    navController.popFrom(backStackEntry)
                }
            )
        }

        composable(
            route = Screen.EditSnippet.route,
            arguments = listOf(
                navArgument("snippetId") { type = NavType.LongType }
            )
        ) { backStackEntry ->
            val snippetId = backStackEntry.arguments?.getLong("snippetId") ?: return@composable
            var snippet by remember { mutableStateOf<com.rrajath.expander.data.Snippet?>(null) }

            LaunchedEffect(snippetId) {
                viewModel.getSnippetById(snippetId) { result ->
                    // The row can vanish (deleted elsewhere, restored backup). Never leave
                    // the user on a blank screen.
                    if (result == null) navController.popFrom(backStackEntry) else snippet = result
                }
            }

            snippet?.let { currentSnippet ->
                AddEditSnippetScreen(
                    snippet = currentSnippet,
                    existingTriggers = remember(snippets, currentSnippet.id) {
                        snippets.filter { it.id != currentSnippet.id }.mapTo(HashSet()) { it.trigger.lowercase() }
                    },
                    onSave = { trigger, expansion, alias ->
                        val updatedSnippet = currentSnippet.copy(
                            trigger = trigger,
                            alias = alias,
                            expansion = expansion
                        )
                        viewModel.updateSnippet(updatedSnippet) {
                            navController.popFrom(backStackEntry)
                        }
                    },
                    onNavigateBack = {
                        navController.popFrom(backStackEntry)
                    }
                )
            }
        }

        composable(Screen.Settings.route) { entry ->
            SettingsScreen(
                onNavigateBack = {
                    navController.popFrom(entry)
                },
                onExportClick = {
                    exportLauncher.launch(ImportExportManager.getDefaultExportFilename())
                },
                onImportClick = {
                    importLauncher.launch(arrayOf("application/json", "text/plain"))
                }
            )
        }
    }
}
