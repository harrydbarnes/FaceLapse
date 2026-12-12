package com.facelapse.app.ui.home

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.facelapse.app.R
import com.facelapse.app.domain.model.Project
import java.time.format.DateTimeFormatter
import java.util.Locale

private val defaultProjectNameFormatter = DateTimeFormatter.ofPattern("MMM dd, yyyy", Locale.getDefault())

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel = hiltViewModel(),
    onProjectClick: (String) -> Unit,
    onImport: (String, List<android.net.Uri>) -> Unit,
    onSettingsClick: () -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val projects by viewModel.projects.collectAsStateWithLifecycle(initialValue = emptyList())
    var showCreateDialog by remember { mutableStateOf(false) }
    var projectToDelete by remember { mutableStateOf<Project?>(null) }

    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia()
    ) { photos ->
        if (photos.isNotEmpty()) viewModel.createProject(defaultProjectNameFormatter.format(java.time.LocalDate.now())) { id -> onImport(id, photos) }
    }
    val importPhotos = {
        picker.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val preferences = remember { context.getSharedPreferences("welcome", android.content.Context.MODE_PRIVATE) }
    var welcome by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(!preferences.getBoolean("seen", false)) }
    fun dismissWelcome() { preferences.edit().putBoolean("seen", true).apply(); welcome = false }
    val activity = androidx.activity.compose.LocalActivity.current
    var shared by remember(activity) { mutableStateOf(activity?.intent?.sharedImages().orEmpty()) }
    fun consumeShare() {
        shared = emptyList()
        activity?.intent = android.content.Intent(android.content.Intent.ACTION_MAIN)
    }
    if (shared.isNotEmpty()) AlertDialog(onDismissRequest = ::consumeShare,
        title = { Text("Start a timelapse?") },
        text = { Text("Copy ${shared.size} shared pictures into a new private project on this device.") },
        confirmButton = { Button({
            val batch = shared
            consumeShare()
            dismissWelcome()
            viewModel.createProject(defaultProjectNameFormatter.format(java.time.LocalDate.now())) { id -> onImport(id, batch) }
        }) { Text("Import") } },
        dismissButton = { androidx.compose.material3.TextButton(::consumeShare) { Text("Cancel") } })
    else if (welcome) AlertDialog(onDismissRequest = ::dismissWelcome,
        title = { Text("Your photos, one timelapse") },
        text = { Text("In Google Photos, select pictures of one person and share to FaceLapse, or choose photos here. FaceLapse keeps a private copy on this device, lines up faces and lets you check each frame before sharing.") },
        confirmButton = { Button(onClick = { dismissWelcome(); importPhotos() }) { Text("Choose photos") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = ::dismissWelcome) { Text("Skip") } })
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("FaceLapse") },
                actions = {
                    IconButton(onClick = { showCreateDialog = true }) { Icon(Icons.Default.Add, "Create empty project") }
                    IconButton(onClick = onSettingsClick) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings")
                    }
                }
            )
        },
        floatingActionButton = {
            androidx.compose.material3.ExtendedFloatingActionButton(onClick = importPhotos, icon = { Icon(Icons.Default.Add, null) }, text = { Text("Import photos") })
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(projects, key = { it.id }) { project ->
                val dismissState = rememberSwipeToDismissBoxState(
                    confirmValueChange = {
                        if (it == SwipeToDismissBoxValue.EndToStart) {
                            projectToDelete = project
                            false
                        } else false
                    }
                )

                SwipeToDismissBox(
                    state = dismissState,
                    backgroundContent = {
                        val showDeleteAction = dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart
                        val color = if (showDeleteAction) {
                            MaterialTheme.colorScheme.error
                        } else {
                            Color.Transparent
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CardDefaults.shape)
                                .background(color)
                                .padding(horizontal = 20.dp),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            if (showDeleteAction) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = stringResource(R.string.action_delete),
                                    tint = MaterialTheme.colorScheme.onError
                                )
                            }
                        }
                    },
                    enableDismissFromStartToEnd = false
                ) {
                    ProjectItem(
                        project = project,
                        onClick = { onProjectClick(project.id) },
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope
                    )
                }
            }
            if (projects.isEmpty()) {
                item {
                    EmptyProjectState(modifier = Modifier.fillParentMaxSize())
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateProjectDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { name ->
                viewModel.createProject(name, onProjectClick)
                showCreateDialog = false
            }
        )
    }

    if (projectToDelete != null) {
        AlertDialog(
            onDismissRequest = { projectToDelete = null },
            title = { Text("Delete Project") },
            text = { Text("Are you sure you want to delete '${projectToDelete?.name}'?") },
            confirmButton = {
                Button(
                    onClick = {
                        projectToDelete?.let { viewModel.deleteProject(it) }
                        projectToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                Button(onClick = { projectToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun ProjectItem(
    project: Project,
    onClick: () -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            val titleModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
                with(sharedTransitionScope) {
                    Modifier.sharedElement(
                        sharedContentState = rememberSharedContentState(key = "project-title-${project.id}"),
                        animatedVisibilityScope = animatedVisibilityScope
                    )
                }
            } else Modifier

            Text(
                text = project.name,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = titleModifier
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Created: ${project.createdAt.format(defaultProjectNameFormatter)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun CreateProjectDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    val defaultName = remember {
        defaultProjectNameFormatter.format(java.time.LocalDate.now())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Project") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Project Name") },
                placeholder = { Text(defaultName, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)) },
                singleLine = true
            )
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name.ifBlank { defaultName }) }
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            Button(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun EmptyProjectState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.Face,
            contentDescription = stringResource(R.string.empty_projects_icon_description),
            modifier = Modifier.size(80.dp),
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.empty_project_state_title),
            style = MaterialTheme.typography.titleLarge
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Import photos to create your first timelapse.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

// Android mirrors shared streams into ClipData when dispatching SEND intents.
private fun android.content.Intent.sharedImages(): List<android.net.Uri> {
    if (action != android.content.Intent.ACTION_SEND && action != android.content.Intent.ACTION_SEND_MULTIPLE) return emptyList()
    if (type?.startsWith("image/") != true) return emptyList()
    val clip = clipData ?: return emptyList()
    return (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
        .filter { it.scheme == "content" && !it.authority.isNullOrBlank() && it.authority != "com.facelapse.app.provider" }
        .distinct()
}
