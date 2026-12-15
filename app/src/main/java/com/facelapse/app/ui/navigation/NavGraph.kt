package com.facelapse.app.ui.navigation

import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.facelapse.app.ui.home.HomeScreen
import com.facelapse.app.ui.home.HomeViewModel
import com.facelapse.app.ui.project.FaceAuditScreen
import com.facelapse.app.ui.project.ProjectDetailScreen
import com.facelapse.app.ui.project.ProjectViewModel
import com.facelapse.app.ui.settings.SettingsScreen

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun FaceLapseNavGraph(navController: NavHostController) {
    SharedTransitionLayout {
        NavHost(navController = navController, startDestination = Screen.Home.route) {
            composable(Screen.Home.route) {
                HomeAdaptiveRoute(
                    sharedTransitionScope = this@SharedTransitionLayout,
                    animatedVisibilityScope = this@composable,
                    onNavigateToSettings = { navController.navigate(Screen.Settings.route) }
                )
            }

            composable(Screen.Settings.route) {
                SettingsScreen(
                    onBackClick = { navController.popBackStack() }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class, ExperimentalSharedTransitionApi::class)
@Composable
fun HomeAdaptiveRoute(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onNavigateToSettings: () -> Unit
) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var pending by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    var autoplay by remember { mutableStateOf<String?>(null) }
    val navigator = rememberListDetailPaneScaffoldNavigator<String>()

    // State to track if Face Audit is active within the Detail pane
    var isFaceAuditActive by remember { mutableStateOf(false) }

    // If Face Audit is active, back press should return to Project Detail (exit audit mode)
    // If not, back press should follow navigator logic (e.g. Detail -> List)
    BackHandler(enabled = isFaceAuditActive) {
        isFaceAuditActive = false
    }

    // Only enable navigator back handler if Face Audit is NOT active
    // This ensures we don't pop the detail pane entirely when just trying to exit Face Audit
    BackHandler(enabled = !isFaceAuditActive && navigator.canNavigateBack()) {
        scope.launch { navigator.navigateBack() }
    }

    ListDetailPaneScaffold(
        directive = navigator.scaffoldDirective,
        value = navigator.scaffoldValue,
        listPane = {
            AnimatedPane {
                val homeViewModel: HomeViewModel = hiltViewModel()
                HomeScreen(
                    viewModel = homeViewModel,
                    onPlay = { id ->
                        autoplay = id
                        isFaceAuditActive = false
                        scope.launch { navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, id) }
                    },
                    onProjectClick = { projectId ->
                        autoplay = null
                        // Reset audit mode when selecting a project
                        isFaceAuditActive = false
                        scope.launch { navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, projectId) }
                    },
                    onImport = { id, photos ->
                        pending = ArrayList(listOf(id) + photos.map { it.toString() })
                        isFaceAuditActive = false
                        scope.launch { navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, id) }
                    },
                    onSettingsClick = onNavigateToSettings,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope
                )
            }
        },
        detailPane = {
            AnimatedPane {
                val projectId = navigator.currentDestination?.contentKey
                if (projectId != null) {
                    // Use projectId as key to ensure we get a ViewModel instance scoped to the current project selection
                    // This allows sharing the same instance between Detail and Audit views as long as projectId is constant
                    val projectViewModel: ProjectViewModel = hiltViewModel(key = projectId)

                    LaunchedEffect(projectId, pending) {
                        projectViewModel.setProjectId(projectId)
                        pending?.takeIf { it.firstOrNull() == projectId }?.let { entries ->
                            projectViewModel.addPhotos(entries.drop(1).map { android.net.Uri.parse(it) })
                            pending = null
                        }
                    }

                    if (isFaceAuditActive) {
                        FaceAuditScreen(
                            viewModel = projectViewModel,
                            onBackClick = { isFaceAuditActive = false }
                        )
                    } else {
                        androidx.compose.runtime.key(projectId) {
                        ProjectDetailScreen(
                            autoplay = autoplay == projectId,
                            consumePlay = { autoplay = null },
                            viewModel = projectViewModel,
                            onBackClick = { scope.launch { navigator.navigateBack() } },
                            onNavigateToFaceAudit = { isFaceAuditActive = true },
                            sharedTransitionScope = sharedTransitionScope,
                            animatedVisibilityScope = animatedVisibilityScope
                        )
                        }
                    }
                }
            }
        }
    )
}
