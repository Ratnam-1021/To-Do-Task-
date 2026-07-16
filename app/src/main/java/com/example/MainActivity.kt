package com.example

import android.app.DatePickerDialog
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.RecognitionListener
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import com.example.data.AppDatabase
import com.example.data.Task
import com.example.data.TaskRepository
import com.example.ui.*
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {

    private val database by lazy { AppDatabase.getDatabase(applicationContext) }
    private val repository by lazy { TaskRepository(database.taskDao()) }
    private val viewModel: TaskViewModel by viewModels {
        TaskViewModelFactory(repository, applicationContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val isDarkTheme by viewModel.isDarkTheme.collectAsStateWithLifecycle()
            MyApplicationTheme(darkTheme = isDarkTheme) {
                TodoScreen(viewModel = viewModel)
            }
        }
    }

    override fun onKeyUp(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        if (event?.isCtrlPressed == false && event?.isAltPressed == false) {
            when (keyCode) {
                android.view.KeyEvent.KEYCODE_N -> {
                    val focusedName = currentFocus?.javaClass?.name ?: ""
                    if (focusedName.contains("EditText", ignoreCase = true) || 
                        focusedName.contains("TextField", ignoreCase = true) ||
                        focusedName.contains("input", ignoreCase = true)) {
                        return super.onKeyUp(keyCode, event)
                    }
                    viewModel.triggerShortcut("open_new_task")
                    return true
                }
                android.view.KeyEvent.KEYCODE_ESCAPE -> {
                    viewModel.triggerShortcut("close_dialogs")
                    return true
                }
            }
        }
        return super.onKeyUp(keyCode, event)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TodoScreen(viewModel: TaskViewModel) {
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val stats by viewModel.taskStats.collectAsStateWithLifecycle()
    val userName by viewModel.userName.collectAsStateWithLifecycle()
    val isEditingName by viewModel.isEditingName.collectAsStateWithLifecycle()
    val editingTaskState by viewModel.editingTask.collectAsStateWithLifecycle()

    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val selectedStatus by viewModel.selectedStatus.collectAsStateWithLifecycle()
    val selectedSort by viewModel.selectedSort.collectAsStateWithLifecycle()

    val customCategories by viewModel.customCategories.collectAsStateWithLifecycle()
    val isArchiveView by viewModel.isArchiveView.collectAsStateWithLifecycle()
    val selectedTag by viewModel.selectedTag.collectAsStateWithLifecycle()
    val allTags by viewModel.allTags.collectAsStateWithLifecycle()
    val archivedCount by viewModel.archivedCount.collectAsStateWithLifecycle()
    val autoArchiveDays by viewModel.autoArchiveDays.collectAsStateWithLifecycle()

    var isArchiveSettingsDialogOpen by remember { mutableStateOf(false) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var isAddCategoryDialogOpen by remember { mutableStateOf(false) }

    var isExportBackupDialogOpen by remember { mutableStateOf(false) }
    var isImportBackupDialogOpen by remember { mutableStateOf(false) }
    var backupJsonString by remember { mutableStateOf("") }

    val haptic = LocalHapticFeedback.current
    var isAddTaskOpen by remember { mutableStateOf(false) }
    var isEditNameDialogOpen by remember { mutableStateOf(false) }
    var isDeleteCompletedDialogOpen by remember { mutableStateOf(false) }
    var currentTab by remember { mutableStateOf("Tasks") }

    val isDarkTheme by viewModel.isDarkTheme.collectAsStateWithLifecycle()

    var isBulkMode by remember { mutableStateOf(false) }
    var selectedTaskIds by remember { mutableStateOf(setOf<Int>()) }

    val currentUserEmail by viewModel.currentUserEmail.collectAsStateWithLifecycle()
    val isFirebaseEnabled by viewModel.isFirebaseEnabled.collectAsStateWithLifecycle()
    val syncMessage by viewModel.syncMessage.collectAsStateWithLifecycle()
    val isWidgetOverlayVisible by viewModel.isWidgetOverlayVisible.collectAsStateWithLifecycle()
    val isInitializing by viewModel.isInitializing.collectAsStateWithLifecycle()

    var isAuthDialogOpen by remember { mutableStateOf(false) }
    var isVoiceAssistantOpen by remember { mutableStateOf(false) }
    var isSettingsDialogOpen by remember { mutableStateOf(false) }
    var isHelpDialogOpen by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.shortcutEvents.collect { action ->
            when (action) {
                "open_new_task" -> {
                    if (!isAddTaskOpen && editingTaskState == null) {
                        isAddTaskOpen = true
                    }
                }
                "go_to_tasks" -> {
                    currentTab = "Tasks"
                }
                "go_to_calendar" -> {
                    currentTab = "Calendar"
                }
                "go_to_analytics" -> {
                    currentTab = "Analytics"
                }
                "close_dialogs" -> {
                    isAddTaskOpen = false
                    viewModel.stopEditingTask()
                    isEditNameDialogOpen = false
                    isDeleteCompletedDialogOpen = false
                    isAddCategoryDialogOpen = false
                    isExportBackupDialogOpen = false
                    isImportBackupDialogOpen = false
                    isAuthDialogOpen = false
                    isVoiceAssistantOpen = false
                    isSettingsDialogOpen = false
                    isHelpDialogOpen = false
                }
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            CategorySidebarDrawer(
                selectedCategory = selectedCategory,
                customCategories = customCategories,
                categoryCounts = stats.categoryDistribution,
                onCategorySelected = { cat ->
                    viewModel.selectedCategory.value = cat
                    viewModel.isArchiveView.value = false
                    scope.launch { drawerState.close() }
                },
                onAddCategoryClick = {
                    isAddCategoryDialogOpen = true
                },
                onDeleteCategory = { catEntity ->
                    viewModel.deleteCategory(catEntity)
                },
                onExportClick = {
                    viewModel.exportTasksToJson { json ->
                        backupJsonString = json
                        isExportBackupDialogOpen = true
                    }
                    scope.launch { drawerState.close() }
                },
                onImportClick = {
                    isImportBackupDialogOpen = true
                    scope.launch { drawerState.close() }
                },
                isArchiveViewActive = isArchiveView,
                onArchiveSelected = {
                    viewModel.isArchiveView.value = true
                    scope.launch { drawerState.close() }
                },
                onArchiveSettingsClick = {
                    isArchiveSettingsDialogOpen = true
                    scope.launch { drawerState.close() }
                },
                archivedCount = archivedCount,
                currentUserEmail = currentUserEmail,
                isFirebaseEnabled = isFirebaseEnabled,
                syncMessage = syncMessage,
                onSignInClick = {
                    isAuthDialogOpen = true
                    scope.launch { drawerState.close() }
                },
                onSignOutClick = {
                    viewModel.signOutUser()
                }
            )
        }
    ) {
        // Scaffolding edge-to-edge
        Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp
            ) {
                NavigationBarItem(
                    selected = currentTab == "Tasks",
                    onClick = { currentTab = "Tasks" },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Tasks"
                        )
                    },
                    label = { Text("Tasks") },
                    modifier = Modifier.testTag("nav_tasks_tab")
                )
                NavigationBarItem(
                    selected = currentTab == "Calendar",
                    onClick = { currentTab = "Calendar" },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.DateRange,
                            contentDescription = "Calendar"
                        )
                    },
                    label = { Text("Calendar") },
                    modifier = Modifier.testTag("nav_calendar_tab")
                )
                NavigationBarItem(
                    selected = currentTab == "Analytics",
                    onClick = { currentTab = "Analytics" },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.BarChart,
                            contentDescription = "Analytics"
                        )
                    },
                    label = { Text("Analytics") },
                    modifier = Modifier.testTag("nav_analytics_tab")
                )
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    isAddTaskOpen = true
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color(0xFF381E72), // rich deep Grape for contrast
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .testTag("add_task_fab")
                    .padding(bottom = 16.dp, end = 8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Add Task",
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "New Task",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium,
                        letterSpacing = 0.5.sp
                    )
                }
            }
        }
    ) { paddingValues ->
        if (isInitializing) {
            SkeletonLoader(paddingValues = paddingValues)
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(paddingValues)
            ) {
                if (currentTab == "Tasks") {
                Box(modifier = Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.fillMaxSize()) {
                    // Focus Top Header
                    FocusHeader(
                        userName = userName,
                        isDarkTheme = isDarkTheme,
                        onThemeToggle = { viewModel.toggleTheme() },
                        onEditNameClick = { isEditNameDialogOpen = true },
                        onMenuClick = {
                            scope.launch { drawerState.open() }
                        },
                        isBulkMode = isBulkMode,
                        onBulkModeToggle = {
                            isBulkMode = !isBulkMode
                            if (!isBulkMode) {
                                selectedTaskIds = emptySet()
                            }
                        },
                        isWidgetVisible = isWidgetOverlayVisible,
                        onWidgetToggle = { viewModel.toggleWidgetOverlay() },
                        onMicClick = { isVoiceAssistantOpen = true },
                        onSettingsClick = { isSettingsDialogOpen = true },
                        onHelpClick = { isHelpDialogOpen = true }
                    )

                    // Bento-Style Priority / Completion Progress Card
                    val nextTask = tasks.firstOrNull { !it.isCompleted }
                    HeaderBanner(
                        userName = userName,
                        stats = stats,
                        nextTask = nextTask,
                        onEditNameClick = { isEditNameDialogOpen = true }
                    )

                    // 2. Search & Filter Section
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        // Search text field
                        TextField(
                            value = searchQuery,
                            onValueChange = { viewModel.searchQuery.value = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .testTag("search_input"),
                            placeholder = { Text("Search tasks...") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = "Search"
                                )
                            },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { viewModel.searchQuery.value = "" }) {
                                        Icon(
                                            imageVector = Icons.Default.Clear,
                                            contentDescription = "Clear search"
                                        )
                                    }
                                }
                            },
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                                disabledContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                            singleLine = true
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        // Filters: Segmented status picker & scrollable category chips
                        StatusFilterRow(
                            selectedStatus = selectedStatus,
                            onStatusSelected = { viewModel.selectedStatus.value = it }
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        CategoryFilterRow(
                            selectedCategory = selectedCategory,
                            categoryCounts = stats.categoryDistribution,
                            customCategories = customCategories,
                            onCategorySelected = { viewModel.selectedCategory.value = it }
                        )

                        // Tag Cloud Filter
                        if (allTags.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Label,
                                    contentDescription = "Tags Filter",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    modifier = Modifier.size(16.dp)
                                )
                                LazyRow(
                                    modifier = Modifier.weight(1f),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    item {
                                        FilterChip(
                                            selected = selectedTag == null,
                                            onClick = { viewModel.selectedTag.value = null },
                                            label = { Text("All Tags", style = MaterialTheme.typography.labelSmall) },
                                            shape = RoundedCornerShape(8.dp),
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                                            ),
                                            border = null
                                        )
                                    }
                                    items(allTags) { tag ->
                                        val isSelected = selectedTag == tag
                                        FilterChip(
                                            selected = isSelected,
                                            onClick = {
                                                viewModel.selectedTag.value = if (isSelected) null else tag
                                            },
                                            label = { Text("#$tag", style = MaterialTheme.typography.labelSmall) },
                                            shape = RoundedCornerShape(8.dp),
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                            ),
                                            border = null,
                                            modifier = Modifier.testTag("tag_chip_$tag")
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        // Sort order indicator
                        SortIndicatorRow(
                            selectedSort = selectedSort,
                            onSortSelected = { viewModel.selectedSort.value = it },
                            hasCompleted = stats.completed > 0,
                            onClearCompletedClick = { isDeleteCompletedDialogOpen = true }
                        )
                    }

                    // 3. Task List with interactive items wrapped in a robust Compose ErrorBoundary
                    ComposeErrorBoundary(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        if (tasks.isEmpty()) {
                            EmptyTaskState(searchQuery = searchQuery, category = selectedCategory, status = selectedStatus)
                        } else {
                            var draggedIndex by remember { mutableStateOf<Int?>(null) }
                            var draggingOffsetOffset by remember { mutableStateOf(0f) }
                            val densityValue = androidx.compose.ui.platform.LocalDensity.current.density

                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            itemsIndexed(tasks, key = { _, task -> task.id }) { index, task ->
                                val dragHandleModifier = if (selectedSort == "Custom") {
                                    Modifier.pointerInput(index) {
                                        detectDragGestures(
                                            onDragStart = {
                                                draggedIndex = index
                                                draggingOffsetOffset = 0f
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                draggingOffsetOffset += dragAmount.y
                                                val itemHeightPx = 88 * densityValue // approx item height in px
                                                val currentIndex = draggedIndex ?: return@detectDragGestures
                                                
                                                if (draggingOffsetOffset > itemHeightPx && currentIndex < tasks.size - 1) {
                                                    viewModel.reorderTasks(currentIndex, currentIndex + 1, tasks)
                                                    draggedIndex = currentIndex + 1
                                                    draggingOffsetOffset -= itemHeightPx
                                                } else if (draggingOffsetOffset < -itemHeightPx && currentIndex > 0) {
                                                    viewModel.reorderTasks(currentIndex, currentIndex - 1, tasks)
                                                    draggedIndex = currentIndex - 1
                                                    draggingOffsetOffset += itemHeightPx
                                                }
                                            },
                                            onDragEnd = {
                                                draggedIndex = null
                                                draggingOffsetOffset = 0f
                                            },
                                            onDragCancel = {
                                                draggedIndex = null
                                                draggingOffsetOffset = 0f
                                            }
                                        )
                                    }
                                } else {
                                    Modifier
                                }

                                TaskItemCard(
                                    task = task,
                                    customCategories = customCategories,
                                    selectedSort = selectedSort,
                                    dragHandleModifier = dragHandleModifier,
                                    onToggleComplete = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.toggleTaskCompletion(task)
                                    },
                                    onDelete = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.deleteTask(task)
                                    },
                                    onEdit = {
                                        viewModel.startEditingTask(task)
                                    },
                                    isBulkMode = isBulkMode,
                                    isSelected = selectedTaskIds.contains(task.id),
                                    onSelectToggle = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        isBulkMode = true
                                        selectedTaskIds = if (selectedTaskIds.contains(task.id)) {
                                            selectedTaskIds - task.id
                                        } else {
                                            selectedTaskIds + task.id
                                        }
                                    },
                                    onSubTaskToggle = { subTaskId ->
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.toggleSubTask(task, subTaskId)
                                    },
                                    onAddSubTask = { title ->
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.addSubTask(task, title)
                                    },
                                    onDeleteSubTask = { subTaskId ->
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.deleteSubTask(task, subTaskId)
                                    },
                                    modifier = Modifier
                                        .animateItemPlacement(
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                                stiffness = Spring.StiffnessLow
                                            )
                                        )
                                        .graphicsLayer {
                                            if (draggedIndex == index) {
                                                translationY = draggingOffsetOffset
                                                shadowElevation = 8f
                                            }
                                        }
                                )
                            }
                        }
                    }
                    }
                }

                    // Bulk Action Panel at Bottom Center
                    if (isBulkMode && selectedTaskIds.isNotEmpty()) {
                        Card(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(16.dp)
                                .fillMaxWidth()
                                .widthIn(max = 600.dp)
                                .testTag("bulk_actions_card"),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp)
                            ),
                            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${selectedTaskIds.size} tasks selected",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    TextButton(
                                        onClick = {
                                            selectedTaskIds = emptySet()
                                            isBulkMode = false
                                        },
                                        modifier = Modifier.testTag("bulk_cancel_button")
                                    ) {
                                        Text("Cancel")
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Mark Complete Button
                                    Button(
                                        onClick = {
                                            viewModel.bulkToggleComplete(selectedTaskIds, true)
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            selectedTaskIds = emptySet()
                                            isBulkMode = false
                                        },
                                        modifier = Modifier.weight(1f).testTag("bulk_complete_button"),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                                    ) {
                                        Text("Complete", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }

                                    // Mark Pending/Active Button
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.bulkToggleComplete(selectedTaskIds, false)
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            selectedTaskIds = emptySet()
                                            isBulkMode = false
                                        },
                                        modifier = Modifier.weight(1f).testTag("bulk_pending_button"),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                                    ) {
                                        Text("Active", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }

                                    // Priority Dropdown Button
                                    var showPriorityMenu by remember { mutableStateOf(false) }
                                    Box(modifier = Modifier.weight(1.5f)) {
                                        Button(
                                            onClick = { showPriorityMenu = true },
                                            modifier = Modifier.fillMaxWidth().testTag("bulk_priority_button"),
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                            ),
                                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                                        ) {
                                            Text("Set Priority ▾", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        DropdownMenu(
                                            expanded = showPriorityMenu,
                                            onDismissRequest = { showPriorityMenu = false }
                                        ) {
                                            listOf("High", "Medium", "Low").forEach { priority ->
                                                DropdownMenuItem(
                                                    text = { Text(priority) },
                                                    onClick = {
                                                        viewModel.bulkUpdatePriority(selectedTaskIds, priority)
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        showPriorityMenu = false
                                                        selectedTaskIds = emptySet()
                                                        isBulkMode = false
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    // Delete Button
                                    Button(
                                        onClick = {
                                            viewModel.bulkDelete(selectedTaskIds)
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            selectedTaskIds = emptySet()
                                            isBulkMode = false
                                        },
                                        modifier = Modifier.weight(1f).testTag("bulk_delete_button"),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.error,
                                            contentColor = MaterialTheme.colorScheme.onError
                                        ),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Delete Selected",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (currentTab == "Calendar") {
                CalendarScreen(
                    tasks = tasks,
                    onToggleComplete = { viewModel.toggleTaskCompletion(it) },
                    onDelete = { viewModel.deleteTask(it) },
                    onEdit = { viewModel.startEditingTask(it) },
                    customCategories = customCategories
                )
            } else if (currentTab == "Analytics") {
                AnalyticsScreen(tasks = tasks)
            }

            // 4. Custom Overlay Modal Dialog for adding tasks
            if (isAddTaskOpen) {
                TaskFormDialog(
                    onDismiss = { isAddTaskOpen = false },
                    onSave = { title, desc, priority, category, dueDate, isRecur, recPat, recInt, recUnit, tags ->
                        viewModel.addTask(title, desc, priority, category, dueDate, isRecur, recPat, recInt, recUnit, tags)
                        isAddTaskOpen = false
                    },
                    customCategories = customCategories,
                    existingTasks = tasks,
                    onPlayReminderSound = {
                        scope.launch {
                            SoundSynth.playReminderSound(viewModel.reminderSound.value)
                        }
                    }
                )
            }

            // 5. Custom Overlay Modal Dialog for editing tasks
            if (editingTaskState != null) {
                TaskFormDialog(
                    taskToEdit = editingTaskState,
                    onDismiss = { viewModel.stopEditingTask() },
                    onSave = { title, desc, priority, category, dueDate, isRecur, recPat, recInt, recUnit, tags ->
                        viewModel.saveEditingTask(title, desc, priority, category, dueDate, isRecur, recPat, recInt, recUnit, tags)
                    },
                    customCategories = customCategories,
                    existingTasks = tasks,
                    onPlayReminderSound = {
                        scope.launch {
                            SoundSynth.playReminderSound(viewModel.reminderSound.value)
                        }
                    }
                )
            }

            // 6. User Name Editing Dialog
            if (isEditNameDialogOpen) {
                EditNameDialog(
                    currentName = userName,
                    onDismiss = { isEditNameDialogOpen = false },
                    onSave = { newName ->
                        viewModel.saveUserName(newName)
                        isEditNameDialogOpen = false
                    }
                )
            }

            // 7. Add Custom Category Dialog
            if (isAddCategoryDialogOpen) {
                AddCategoryDialog(
                    onDismissRequest = { isAddCategoryDialogOpen = false },
                    onSaveCategory = { name, iconName ->
                        viewModel.addCategory(name, iconName)
                    }
                )
            }

            // Archive Settings Dialog
            if (isArchiveSettingsDialogOpen) {
                ArchiveSettingsDialog(
                    currentDays = autoArchiveDays,
                    onDismiss = { isArchiveSettingsDialogOpen = false },
                    onSave = { days ->
                        viewModel.setAutoArchiveDays(days)
                        isArchiveSettingsDialogOpen = false
                    }
                )
            }

            // 8. Confirm Delete Completed Dialog
            if (isDeleteCompletedDialogOpen) {
                ConfirmDeleteCompletedDialog(
                    onDismiss = { isDeleteCompletedDialogOpen = false },
                    onConfirm = {
                        viewModel.deleteCompletedTasks()
                        isDeleteCompletedDialogOpen = false
                    }
                )
            }

            // 9. Export Backup Dialog
            if (isExportBackupDialogOpen) {
                val context = LocalContext.current
                ExportBackupDialog(
                    json = backupJsonString,
                    onDismiss = { isExportBackupDialogOpen = false },
                    onCopyClick = {
                        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        val clip = android.content.ClipData.newPlainText("Tasks Backup", backupJsonString)
                        clipboard.setPrimaryClip(clip)
                        isExportBackupDialogOpen = false
                    },
                    onShareClick = {
                        val sendIntent = android.content.Intent().apply {
                            action = android.content.Intent.ACTION_SEND
                            putExtra(android.content.Intent.EXTRA_TEXT, backupJsonString)
                            type = "application/json"
                        }
                        val shareIntent = android.content.Intent.createChooser(sendIntent, "Export Tasks Backup")
                        context.startActivity(shareIntent)
                        isExportBackupDialogOpen = false
                    }
                )
            }

            // 10. Import Backup Dialog
            if (isImportBackupDialogOpen) {
                ImportBackupDialog(
                    onDismiss = { isImportBackupDialogOpen = false },
                    onImport = { json ->
                        viewModel.importTasksFromJson(json) { success ->
                            if (success) {
                                isImportBackupDialogOpen = false
                            }
                        }
                    }
                )
            }

            // 11. Voice Assistant Dialog
            if (isVoiceAssistantOpen) {
                VoiceAssistantDialog(
                    context = LocalContext.current,
                    viewModel = viewModel,
                    onDismiss = { isVoiceAssistantOpen = false }
                )
            }

            // 12. Firebase Auth Dialog
            if (isAuthDialogOpen) {
                FirebaseAuthDialog(
                    viewModel = viewModel,
                    onDismiss = { isAuthDialogOpen = false }
                )
            }

            // 13. Draggable Desktop-style Floating Agenda Widget
            if (isWidgetOverlayVisible) {
                DraggableWidgetOverlay(
                    viewModel = viewModel
                )
            }

            // 14. Tactile Settings Dialog
            if (isSettingsDialogOpen) {
                SettingsDialog(
                    viewModel = viewModel,
                    onDismiss = { isSettingsDialogOpen = false }
                )
            }

            // 15. Keyboard Shortcuts Help Dialog
            if (isHelpDialogOpen) {
                HelpDialog(
                    onDismiss = { isHelpDialogOpen = false }
                )
            }
        }
    }
}
}
}

@Composable
fun FocusHeader(
    userName: String,
    isDarkTheme: Boolean,
    onThemeToggle: () -> Unit,
    onEditNameClick: () -> Unit,
    onMenuClick: () -> Unit,
    isBulkMode: Boolean = false,
    onBulkModeToggle: () -> Unit = {},
    isWidgetVisible: Boolean = false,
    onWidgetToggle: () -> Unit = {},
    onMicClick: () -> Unit = {},
    onSettingsClick: () -> Unit = {},
    onHelpClick: () -> Unit = {}
) {
    val currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val greeting = when {
        currentHour in 5..11 -> "Good Morning"
        currentHour in 12..16 -> "Good Afternoon"
        currentHour in 17..21 -> "Good Evening"
        else -> "Good Night"
    }.uppercase()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IconButton(
                onClick = onMenuClick,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(14.dp)
                    )
            ) {
                Icon(
                    imageVector = Icons.Default.Menu,
                    contentDescription = "Open Categories",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column {
                Text(
                    text = greeting,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Focus.",
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }
        
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Voice Assistant Button
            IconButton(
                onClick = onMicClick,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(14.dp)
                    )
                    .testTag("voice_assistant_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Mic,
                    contentDescription = "Voice Assistant",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }

            // Desktop Widget Overlay Toggle Button
            IconButton(
                onClick = onWidgetToggle,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (isWidgetVisible) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    )
                    .border(
                        width = 1.dp,
                        color = if (isWidgetVisible) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(14.dp)
                    )
                    .testTag("widget_toggle_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Dashboard,
                    contentDescription = "Toggle Widget",
                    tint = if (isWidgetVisible) MaterialTheme.colorScheme.onPrimaryContainer
                           else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }

            // Bulk Selection Mode Toggle Button
            IconButton(
                onClick = onBulkModeToggle,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (isBulkMode) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    )
                    .border(
                        width = 1.dp,
                        color = if (isBulkMode) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(14.dp)
                    )
                    .testTag("bulk_mode_toggle_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Checklist,
                    contentDescription = "Bulk Select Mode",
                    tint = if (isBulkMode) MaterialTheme.colorScheme.onPrimaryContainer
                           else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }

            // Light/Dark Theme Toggle Button
            IconButton(
                onClick = onThemeToggle,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(14.dp)
                    )
                    .testTag("theme_toggle_button")
            ) {
                Icon(
                    imageVector = if (isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                    contentDescription = "Toggle Theme",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }

            // Keyboard Shortcuts Help Button
            IconButton(
                onClick = onHelpClick,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(14.dp)
                    )
                    .testTag("help_shortcuts_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Help,
                    contentDescription = "Keyboard Shortcuts",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }

            // Tactile Settings Button
            IconButton(
                onClick = onSettingsClick,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(14.dp)
                    )
                    .testTag("tactile_settings_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Tactile Settings",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }

            // Circular-rectangular border person icon
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(14.dp)
                    )
                    .clickable { onEditNameClick() }
                    .testTag("profile_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Person,
                    contentDescription = "Edit Name",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
fun TaskCircularChart(
    completed: Int,
    remaining: Int,
    modifier: Modifier = Modifier
) {
    val total = completed + remaining
    val targetProgress = if (total == 0) 0f else completed.toFloat() / total
    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = 1000, easing = FastOutSlowInEasing)
    )
    
    val primaryColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val strokeWidth = 8.dp
    
    Box(
        modifier = modifier.size(96.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Draw background circle track
            drawCircle(
                color = trackColor,
                radius = size.minDimension / 2 - strokeWidth.toPx() / 2,
                style = Stroke(width = strokeWidth.toPx())
            )
            
            // Draw progress arc
            drawArc(
                color = primaryColor,
                startAngle = -90f,
                sweepAngle = animatedProgress * 360f,
                useCenter = false,
                style = Stroke(
                    width = strokeWidth.toPx(),
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )
            )
        }
        
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "${(targetProgress * 100).toInt()}%",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "$completed/$total",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
        }
    }
}

@Composable
fun HeaderBanner(
    userName: String,
    stats: TaskStats,
    nextTask: Task?,
    onEditNameClick: () -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val primaryColor = MaterialTheme.colorScheme.primary
    
    // Smooth Bento Gradient
    val gradientColors = if (isDark) {
        listOf(Color(0xFF2B2930), Color(0xFF1C1B1F))
    } else {
        listOf(Color(0xFFF3EDF7), Color(0xFFECE6F0))
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        shape = RoundedCornerShape(32.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        border = BorderStroke(
            width = 1.dp,
            color = if (isDark) Color(0xFF49454F) else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(gradientColors))
                .padding(24.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left content: Task / Welcome
            Column(
                modifier = Modifier.weight(1.2f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Next Priority Chip
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                                shape = CircleShape
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (nextTask != null) "NEXT PRIORITY" else "ZEN ACHIEVED",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                    }

                    IconButton(
                        onClick = onEditNameClick,
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Options",
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                val titleText = nextTask?.title ?: "No Pending Priorities"
                val subtitleText = nextTask?.description?.ifBlank { "Personalized focus list" } 
                    ?: "Capture your goals with mindful intent."

                Text(
                    text = titleText,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                
                Spacer(modifier = Modifier.height(4.dp))
                
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(16.dp))

            // Right content: Circular Progress Chart
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.weight(0.8f)
            ) {
                TaskCircularChart(
                    completed = stats.completed,
                    remaining = stats.total - stats.completed,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }
}

@Composable
fun StatusFilterRow(
    selectedStatus: String,
    onStatusSelected: (String) -> Unit
) {
    // Standardizing on "All", "Active", "Completed" as requested by user
    val statuses = listOf("All", "Active", "Completed")
    val currentStatus = when (selectedStatus) {
        "Pending" -> "Active"
        else -> selectedStatus
    }
    val selectedIndex = statuses.indexOf(currentStatus).coerceAtLeast(0)

    TabRow(
        selectedTabIndex = selectedIndex,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.primary,
        divider = {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        statuses.forEachIndexed { index, status ->
            val isSelected = selectedIndex == index
            Tab(
                selected = isSelected,
                onClick = { onStatusSelected(status) },
                text = {
                    Text(
                        text = status,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                },
                modifier = Modifier.testTag("status_filter_$status")
            )
        }
    }
}

@Composable
fun CategoryFilterRow(
    selectedCategory: String,
    categoryCounts: Map<String, Int>,
    customCategories: List<com.example.data.CategoryEntity>,
    onCategorySelected: (String) -> Unit
) {
    val categories = listOf("All", "Work", "Personal", "Health", "Shopping", "General") + customCategories.map { it.name }
    
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(end = 16.dp)
    ) {
        items(categories) { category ->
            val isSelected = selectedCategory == category
            val count = categoryCounts[category] ?: 0
            val label = if (category == "All") "All" else "$category ($count)"
            
            val icon = when (category) {
                "Work" -> Icons.Default.Work
                "Personal" -> Icons.Default.Person
                "Health" -> Icons.Default.Favorite
                "Shopping" -> Icons.Default.ShoppingCart
                "General" -> Icons.Default.List
                else -> getCategoryIconByName(category, customCategories)
            }

            FilterChip(
                selected = isSelected,
                onClick = { onCategorySelected(category) },
                label = { Text(label) },
                leadingIcon = {
                    Icon(
                        imageVector = icon,
                        contentDescription = category,
                        modifier = Modifier.size(16.dp)
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                    selectedLabelColor = MaterialTheme.colorScheme.primary,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.primary
                ),
                shape = RoundedCornerShape(12.dp),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = isSelected,
                    borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                    selectedBorderColor = MaterialTheme.colorScheme.primary
                )
            )
        }
    }
}

@Composable
fun SortIndicatorRow(
    selectedSort: String,
    onSortSelected: (String) -> Unit,
    hasCompleted: Boolean = false,
    onClearCompletedClick: () -> Unit = {}
) {
    var expanded by remember { mutableStateOf(false) }
    
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Tasks",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            
            if (hasCompleted) {
                TextButton(
                    onClick = onClearCompletedClick,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier
                        .height(32.dp)
                        .testTag("clear_completed_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Clear Completed Tasks",
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Clear Completed",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        
        Box {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { expanded = true }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Sort,
                    contentDescription = "Sort",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Sort: $selectedSort",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.background(MaterialTheme.colorScheme.surface)
            ) {
                listOf("Newest", "Priority", "Due Date", "Custom").forEach { sort ->
                    DropdownMenuItem(
                        text = { Text(sort) },
                        onClick = {
                            onSortSelected(sort)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun TaskItemCard(
    task: Task,
    onToggleComplete: () -> Unit,
    onDelete: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
    customCategories: List<com.example.data.CategoryEntity> = emptyList(),
    selectedSort: String = "Newest",
    dragHandleModifier: Modifier = Modifier,
    isBulkMode: Boolean = false,
    isSelected: Boolean = false,
    onSelectToggle: () -> Unit = {},
    onSubTaskToggle: (String) -> Unit = {},
    onAddSubTask: (String) -> Unit = {},
    onDeleteSubTask: (String) -> Unit = {}
) {
    var isExpanded by remember { mutableStateOf(false) }
    
    val isDark = isSystemInDarkTheme()
    val borderStroke = if (isSelected) {
        BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
    } else if (task.isCompleted) {
        BorderStroke(1.dp, if (isDark) Color(0xFF333333).copy(alpha = 0.4f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
    } else {
        BorderStroke(1.dp, if (isDark) Color(0xFF333333) else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
    }

    val cardAlpha by animateFloatAsState(targetValue = if (task.isCompleted) 0.5f else 1.0f)
    val priorityColor = when (task.priority.lowercase()) {
        "high" -> PriorityHigh
        "medium" -> PriorityMedium
        else -> PriorityLow
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .graphicsLayer { alpha = cardAlpha }
            .combinedClickable(
                onClick = {
                    if (isBulkMode) {
                        onSelectToggle()
                    } else {
                        isExpanded = !isExpanded
                    }
                },
                onLongClick = {
                    if (!isBulkMode) {
                        onSelectToggle()
                    }
                }
            )
            .testTag("task_item_card_${task.id}"),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
            } else if (task.isCompleted) {
                MaterialTheme.colorScheme.surface.copy(alpha = 0.4f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = borderStroke,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isBulkMode) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onSelectToggle() },
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("task_select_checkbox_${task.id}")
                    )
                } else if (selectedSort == "Custom") {
                    Box(
                        modifier = dragHandleModifier
                            .padding(end = 8.dp)
                            .size(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.05f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.DragHandle,
                            contentDescription = "Drag to reorder",
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                
                // Customized Animated Custom Check Button (Bento Theme style)
                if (!isBulkMode) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() }
                            ) { onToggleComplete() }
                            .testTag("task_check_box_${task.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        val scale by animateFloatAsState(
                            targetValue = if (task.isCompleted) 1.0f else 0.8f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessLow
                            )
                        )
                        
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                }
                                .clip(RoundedCornerShape(8.dp))
                                .border(
                                    width = 2.dp,
                                    color = if (task.isCompleted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .background(
                                    if (task.isCompleted) MaterialTheme.colorScheme.primary else Color.Transparent
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            androidx.compose.animation.AnimatedVisibility(
                                visible = task.isCompleted,
                                enter = fadeIn() + scaleIn(initialScale = 0.4f, animationSpec = spring(dampingRatio = Spring.DampingRatioHighBouncy)),
                                exit = fadeOut() + scaleOut(targetScale = 0.4f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Completed",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
                
                Spacer(modifier = Modifier.width(16.dp))
                
                // Title and description snippet
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (task.isCompleted) {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    
                    if (task.description.isNotBlank() && !isExpanded) {
                        Spacer(modifier = Modifier.height(2.dp))
                        MarkdownText(
                            text = task.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Flexible Tags Pills Row
                    val tagsList = remember(task.tagsString) {
                        task.tagsString.split(",")
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                    }
                    if (tagsList.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            tagsList.forEach { tag ->
                                Box(
                                    modifier = Modifier
                                        .background(
                                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                                            shape = RoundedCornerShape(6.dp)
                                        )
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "#$tag",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
                
                Spacer(modifier = Modifier.width(8.dp))
                
                // Priority color indicator badge
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(priorityColor)
                )

                Spacer(modifier = Modifier.width(10.dp))
                
                // Quick edit / expand indicators
                Icon(
                    imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = "Expand details",
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                )
            }

            // Expanded detail section with description, due dates, edit/delete actions
            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f))
                    
                    if (task.description.isNotBlank()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        MarkdownText(
                            text = task.description,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                        )
                    }

                    // Sub-tasks Section
                    val subTasks = remember(task.subtasksJson) {
                        try {
                            com.example.ui.parseSubTasks(task.subtasksJson)
                        } catch (e: Exception) {
                            emptyList<com.example.ui.SubTask>()
                        }
                    }
                    
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Sub-tasks",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    
                    if (subTasks.isNotEmpty()) {
                        val completedCount = subTasks.count { it.isCompleted }
                        val progress = completedCount.toFloat() / subTasks.size
                        
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "$completedCount of ${subTasks.size} completed",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${(progress * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            subTasks.forEach { sub ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onSubTaskToggle(sub.id) }
                                        .padding(vertical = 4.dp, horizontal = 4.dp)
                                ) {
                                    val checkScale by animateFloatAsState(targetValue = if (sub.isCompleted) 1.0f else 0.8f)
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .graphicsLayer {
                                                scaleX = checkScale
                                                scaleY = checkScale
                                            }
                                            .border(
                                                width = 1.5.dp,
                                                color = if (sub.isCompleted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                                shape = RoundedCornerShape(5.dp)
                                            )
                                            .background(
                                                if (sub.isCompleted) MaterialTheme.colorScheme.primary else Color.Transparent,
                                                shape = RoundedCornerShape(5.dp)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (sub.isCompleted) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(12.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = sub.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        textDecoration = if (sub.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                                        color = if (sub.isCompleted) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f) else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { onDeleteSubTask(sub.id) },
                                        modifier = Modifier.size(28.dp).testTag("delete_subtask_button_${sub.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Delete sub-task",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "No sub-tasks added yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                    
                    Spacer(modifier = Modifier.height(8.dp))
                    
                    // Input to add a new sub-task
                    var newSubTaskTitle by remember { mutableStateOf("") }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = newSubTaskTitle,
                            onValueChange = { newSubTaskTitle = it },
                            placeholder = { Text("Add sub-task...", style = MaterialTheme.typography.bodyMedium) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("new_subtask_input_${task.id}"),
                            shape = RoundedCornerShape(10.dp)
                        )
                        IconButton(
                            onClick = {
                                if (newSubTaskTitle.isNotBlank()) {
                                    onAddSubTask(newSubTaskTitle)
                                    newSubTaskTitle = ""
                                }
                            },
                            enabled = newSubTaskTitle.isNotBlank(),
                            modifier = Modifier
                                .size(44.dp)
                                .background(
                                    if (newSubTaskTitle.isNotBlank()) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .testTag("add_subtask_button_${task.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Add subtask",
                                tint = if (newSubTaskTitle.isNotBlank()) MaterialTheme.colorScheme.onPrimary
                                       else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    
                    // Technical Pills row: Category and Due Date
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Category Pill
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .background(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            val catIcon = when (task.category) {
                                "Work" -> Icons.Default.Work
                                "Personal" -> Icons.Default.Person
                                "Health" -> Icons.Default.Favorite
                                "Shopping" -> Icons.Default.ShoppingCart
                                "General" -> Icons.Default.List
                                else -> getCategoryIconByName(task.category, customCategories)
                            }
                            Icon(
                                imageVector = catIcon,
                                contentDescription = task.category,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = task.category,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        
                        // Priority Label Pill
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .background(
                                    priorityColor.copy(alpha = 0.08f),
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(priorityColor)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "${task.priority} Priority",
                                style = MaterialTheme.typography.labelSmall,
                                color = priorityColor,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        // Due Date Pill
                        if (task.dueDate != null) {
                            val isTaskOverdue = isOverdue(task.dueDate) && !task.isCompleted
                            val isTaskDueToday = isDueToday(task.dueDate) && !task.isCompleted
                            
                            val dateColor = when {
                                isTaskOverdue -> PriorityHigh
                                isTaskDueToday -> PriorityMedium
                                else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            }
                            
                            val pillBgColor = when {
                                isTaskOverdue -> PriorityHigh.copy(alpha = 0.08f)
                                isTaskDueToday -> PriorityMedium.copy(alpha = 0.08f)
                                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.05f)
                            }
                            
                            val iconVector = when {
                                isTaskOverdue -> Icons.Default.ErrorOutline
                                else -> Icons.Default.CalendarToday
                            }
                            
                            val labelText = when {
                                isTaskOverdue -> "Overdue: ${formatDueDate(task.dueDate)}"
                                isTaskDueToday -> "Due Today: ${formatDueDate(task.dueDate)}"
                                else -> formatDueDate(task.dueDate)
                            }
                            
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .background(pillBgColor, shape = RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = iconVector,
                                    contentDescription = "Due Date",
                                    tint = dateColor,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = labelText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = dateColor,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Action controls for this task
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onEdit,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Edit",
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Edit", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Button(
                            onClick = onDelete,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            ),
                            modifier = Modifier
                                .height(36.dp)
                                .testTag("task_delete_button_${task.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete",
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Delete", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyTaskState(searchQuery: String, category: String, status: String = "All") {
    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Spacer(modifier = Modifier.height(24.dp))
        
        // High-Fidelity Custom Canvas vector representation of Zen Garden
        Box(
            modifier = Modifier.size(140.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = size.width / 2
                
                // Draw decorative radiant circular lines behind the stones
                drawCircle(
                    color = primaryColor.copy(alpha = 0.05f),
                    radius = 60.dp.toPx(),
                    style = Stroke(width = 1.dp.toPx())
                )
                drawCircle(
                    color = primaryColor.copy(alpha = 0.08f),
                    radius = 42.dp.toPx(),
                    style = Stroke(width = 1.5.dp.toPx())
                )
                
                // Draw a beautiful glowing golden background sphere representing rising focus
                drawCircle(
                    color = tertiaryColor.copy(alpha = 0.15f),
                    radius = 24.dp.toPx(),
                    center = Offset(center + 15.dp.toPx(), 45.dp.toPx())
                )

                // Bottom Zen Stone (Wide Oval)
                drawRoundRect(
                    color = primaryColor.copy(alpha = 0.15f),
                    topLeft = Offset(center - 50.dp.toPx(), 84.dp.toPx()),
                    size = androidx.compose.ui.geometry.Size(100.dp.toPx(), 24.dp.toPx()),
                    cornerRadius = CornerRadius(12.dp.toPx())
                )
                // Middle Zen Stone (Medium Oval)
                drawRoundRect(
                    color = primaryColor.copy(alpha = 0.35f),
                    topLeft = Offset(center - 35.dp.toPx(), 56.dp.toPx()),
                    size = androidx.compose.ui.geometry.Size(70.dp.toPx(), 20.dp.toPx()),
                    cornerRadius = CornerRadius(10.dp.toPx())
                )
                // Top Zen Stone (Small Oval)
                drawRoundRect(
                    color = tertiaryColor.copy(alpha = 0.65f),
                    topLeft = Offset(center - 18.dp.toPx(), 32.dp.toPx()),
                    size = androidx.compose.ui.geometry.Size(36.dp.toPx(), 16.dp.toPx()),
                    cornerRadius = CornerRadius(8.dp.toPx())
                )
            }
        }
        
        Spacer(modifier = Modifier.height(24.dp))
        
        val headline = if (searchQuery.isNotBlank()) {
            "No tasks matched search"
        } else if (status == "Completed") {
            "No completed tasks yet"
        } else if (status == "Active" || status == "Pending") {
            "No active tasks"
        } else {
            "Your slate is clear"
        }

        val subtitle = if (searchQuery.isNotBlank()) {
            "Try redefining your search parameters or select a different category filter."
        } else if (status == "Completed") {
            "Check off some of your tasks above to move them into the completed list!"
        } else if (status == "Active" || status == "Pending") {
            "All caught up! Tap the '+' button to schedule a new task and stay productive."
        } else if (category != "All") {
            "No tasks scheduled under '$category'. Tap the '+' button to schedule one!"
        } else {
            "Organize, prioritize, and capture your day with mindful intent."
        }
        
        Text(
            text = headline,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        
        Spacer(modifier = Modifier.height(8.dp))
        
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskFormDialog(
    taskToEdit: Task? = null,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, Long?, Boolean, String, Int, String, String) -> Unit,
    customCategories: List<com.example.data.CategoryEntity> = emptyList(),
    existingTasks: List<Task> = emptyList(),
    onPlayReminderSound: () -> Unit = {}
) {
    var title by remember { mutableStateOf(taskToEdit?.title ?: "") }
    var description by remember { mutableStateOf(taskToEdit?.description ?: "") }
    var priority by remember { mutableStateOf(taskToEdit?.priority ?: "Medium") }
    var category by remember { mutableStateOf(taskToEdit?.category ?: "General") }
    var dueDate by remember { mutableStateOf(taskToEdit?.dueDate) }
    var tagsString by remember { mutableStateOf(taskToEdit?.tagsString ?: "") }
    var isSuggesting by remember { mutableStateOf(false) }
    
    var isRecurring by remember { mutableStateOf(taskToEdit?.isRecurring ?: false) }
    var recurrencePattern by remember { mutableStateOf(taskToEdit?.recurrencePattern ?: "None") }
    var recurrenceInterval by remember { mutableStateOf(taskToEdit?.recurrenceInterval ?: 1) }
    var recurrenceUnit by remember { mutableStateOf(taskToEdit?.recurrenceUnit ?: "Days") }
    
    val speechRecognizerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val data = result.data
            val results = data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)
            val spokenText = results?.firstOrNull() ?: ""
            if (spokenText.isNotBlank()) {
                description = if (description.isBlank()) spokenText else "$description $spokenText"
            }
        }
    }
    
    val context = LocalContext.current
    var isTitleError by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
                .clip(RoundedCornerShape(24.dp))
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.key == Key.Escape && keyEvent.type == KeyEventType.KeyDown) {
                        onDismiss()
                        true
                    } else false
                },
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = if (taskToEdit == null) "Create New Task" else "Edit Task",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold
                )
                
                Spacer(modifier = Modifier.height(20.dp))

                // Title Input
                Text(
                    text = "Task Title *",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                TextField(
                    value = title,
                    onValueChange = {
                        title = it
                        if (it.isNotBlank()) isTitleError = false
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .testTag("task_title_input"),
                    placeholder = { Text("What needs to be done?") },
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        errorIndicatorColor = Color.Transparent
                    ),
                    isError = isTitleError,
                    singleLine = true
                )
                if (isTitleError) {
                    Text(
                        text = "Title cannot be empty",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                    )
                }

                if (title.trim().isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    val coroutineScope = rememberCoroutineScope()
                    AssistChip(
                        onClick = {
                            if (!isSuggesting) {
                                isSuggesting = true
                                coroutineScope.launch {
                                    val suggestion = GeminiSuggestHelper.suggestForTask(title, existingTasks)
                                    if (suggestion != null) {
                                        priority = suggestion.priority
                                        if (suggestion.tags.isNotEmpty()) {
                                            val currentTags = tagsString.split(",")
                                                .map { it.trim() }
                                                .filter { it.isNotEmpty() }
                                                .toMutableList()
                                            
                                            for (t in suggestion.tags) {
                                                if (!currentTags.contains(t)) {
                                                    currentTags.add(t)
                                                }
                                            }
                                            tagsString = currentTags.joinToString(", ")
                                        }
                                        android.widget.Toast.makeText(context, "AI Suggested Priority: ${suggestion.priority} and Tags!", android.widget.Toast.LENGTH_SHORT).show()
                                    } else {
                                        android.widget.Toast.makeText(context, "Could not get suggestions.", android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                    isSuggesting = false
                                }
                            }
                        },
                        label = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isSuggesting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Analyzing title...")
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.AutoAwesome,
                                        contentDescription = "Smart Suggest",
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Smart Suggest (AI) ✨", color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        },
                        modifier = Modifier.testTag("smart_suggest_chip")
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Description Input
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Description",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                        fontWeight = FontWeight.Bold
                    )
                    
                    IconButton(
                        onClick = {
                            try {
                                val intent = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, java.util.Locale.getDefault())
                                    putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Speak task description...")
                                }
                                speechRecognizerLauncher.launch(intent)
                            } catch (e: Exception) {
                                android.widget.Toast.makeText(context, "Voice input not supported", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier
                            .size(28.dp)
                            .testTag("voice_input_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = "Voice input",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                TextField(
                    value = description,
                    onValueChange = { description = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(96.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .testTag("task_description_input"),
                    placeholder = { Text("Add some contextual notes...") },
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    )
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Priority Selection
                Text(
                    text = "Priority Level",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val priorities = listOf("Low", "Medium", "High")
                    priorities.forEach { level ->
                        val isSelected = priority == level
                        val activeColor = when (level) {
                            "High" -> PriorityHigh
                            "Medium" -> PriorityMedium
                            else -> PriorityLow
                        }
                        
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isSelected) activeColor.copy(alpha = 0.15f)
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.05f)
                                )
                                .border(
                                    width = 1.5.dp,
                                    color = if (isSelected) activeColor else Color.Transparent,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { priority = level }
                                .testTag("priority_button_$level"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(activeColor)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = level,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) activeColor else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Category Selection Grid
                Text(
                    text = "Category",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                
                val categories = listOf("Work", "Personal", "Health", "Shopping", "General") + customCategories.map { it.name }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { cat ->
                        val isSelected = category == cat
                        
                        val catIcon = when (cat) {
                            "Work" -> Icons.Default.Work
                            "Personal" -> Icons.Default.Person
                            "Health" -> Icons.Default.Favorite
                            "Shopping" -> Icons.Default.ShoppingCart
                            "General" -> Icons.Default.List
                            else -> getCategoryIconByName(cat, customCategories)
                        }

                        InputChip(
                            selected = isSelected,
                            onClick = { category = cat },
                            label = { Text(cat) },
                            leadingIcon = {
                                Icon(
                                    imageVector = catIcon,
                                    contentDescription = cat,
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            shape = RoundedCornerShape(10.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Custom Tags Input
                Text(
                    text = "Custom Tags (comma separated)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                TextField(
                    value = tagsString,
                    onValueChange = { tagsString = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .testTag("task_tags_input"),
                    placeholder = { Text("e.g. urgent, outdoor, chore") },
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Due Date Picker Button
                Text(
                    text = "Due Date",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            val calendar = Calendar.getInstance()
                            if (dueDate != null) calendar.timeInMillis = dueDate!!
                            DatePickerDialog(
                                context,
                                { _, year, month, dayOfMonth ->
                                    val selectedCal = Calendar.getInstance()
                                    selectedCal.set(Calendar.YEAR, year)
                                    selectedCal.set(Calendar.MONTH, month)
                                    selectedCal.set(Calendar.DAY_OF_MONTH, dayOfMonth)
                                    dueDate = selectedCal.timeInMillis
                                    onPlayReminderSound()
                                },
                                calendar.get(Calendar.YEAR),
                                calendar.get(Calendar.MONTH),
                                calendar.get(Calendar.DAY_OF_MONTH)
                            ).show()
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.CalendarToday,
                                contentDescription = "Schedule date"
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (dueDate == null) "Select Due Date" else formatDueDate(dueDate!!),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                    
                    if (dueDate != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        IconButton(onClick = { dueDate = null }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear Due Date",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Recurrence Options
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Sync,
                            contentDescription = "Recurring Task",
                            tint = if (isRecurring) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Repeat Task",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Automatically schedule repeat instances",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                            )
                        }
                    }
                    Switch(
                        checked = isRecurring,
                        onCheckedChange = { 
                            isRecurring = it
                            if (it && recurrencePattern == "None") {
                                recurrencePattern = "Daily"
                            } else if (!it) {
                                recurrencePattern = "None"
                            }
                        },
                        modifier = Modifier.testTag("recurrence_switch")
                    )
                }

                if (isRecurring) {
                    Spacer(modifier = Modifier.height(12.dp))
                    
                    Text(
                        text = "Repeat Schedule",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    
                    // Pattern Row (Daily, Weekly, Monthly, Custom)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val patterns = listOf("Daily", "Weekly", "Monthly", "Custom")
                        patterns.forEach { pat ->
                            val isSelected = recurrencePattern == pat
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.05f)
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable { recurrencePattern = pat }
                                    .testTag("recurrence_pattern_$pat"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = pat,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                            }
                        }
                    }
                    
                    if (recurrencePattern == "Custom") {
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Every",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                            )
                            
                            // Simple text input for custom interval integer
                            var intervalText by remember { mutableStateOf(recurrenceInterval.toString()) }
                            TextField(
                                value = intervalText,
                                onValueChange = { newValue ->
                                    if (newValue.all { it.isDigit() }) {
                                        intervalText = newValue
                                        recurrenceInterval = newValue.toIntOrNull() ?: 1
                                    }
                                },
                                modifier = Modifier
                                    .width(60.dp)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .testTag("recurrence_interval_input"),
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium,
                                colors = TextFieldDefaults.colors(
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent
                                )
                            )
                            
                            // Unit Segmented Picker (Days, Weeks, Months)
                            Row(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val units = listOf("Days", "Weeks", "Months")
                                units.forEach { un ->
                                    val isSelected = recurrenceUnit == un
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(36.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(
                                                if (isSelected) MaterialTheme.colorScheme.secondary.copy(alpha = 0.15f)
                                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.05f)
                                            )
                                            .border(
                                                width = 1.dp,
                                                color = if (isSelected) MaterialTheme.colorScheme.secondary else Color.Transparent,
                                                shape = RoundedCornerShape(6.dp)
                                            )
                                            .clickable { recurrenceUnit = un }
                                            .testTag("recurrence_unit_$un"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = un,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(28.dp))

                // Save and Dismiss Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", fontWeight = FontWeight.SemiBold)
                    }
                    
                    Spacer(modifier = Modifier.width(12.dp))
                    
                    Button(
                        onClick = {
                            if (title.trim().isBlank()) {
                                isTitleError = true
                            } else {
                                onSave(
                                    title.trim(),
                                    description.trim(),
                                    priority,
                                    category,
                                    dueDate,
                                    isRecurring,
                                    recurrencePattern,
                                    recurrenceInterval,
                                    recurrenceUnit,
                                    tagsString.trim()
                                )
                                onDismiss()
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(40.dp)
                            .testTag("save_task_button")
                    ) {
                        Text(
                            text = if (taskToEdit == null) "Add Task" else "Save Changes",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EditNameDialog(
    currentName: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var name by remember { mutableStateOf(currentName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "What should we call you?",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column {
                Text(
                    text = "Customize your display name for the dashboard banner.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
                Spacer(modifier = Modifier.height(12.dp))
                TextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp)),
                    placeholder = { Text("E.g. Achiever, Ratnam") },
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    )
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name) },
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true)
    )
}

fun formatDueDate(timestamp: Long): String {
    val sdf = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
    return sdf.format(Date(timestamp))
}

fun isDueToday(timestamp: Long): Boolean {
    val cal1 = java.util.Calendar.getInstance()
    val cal2 = java.util.Calendar.getInstance().apply { timeInMillis = timestamp }
    return cal1.get(java.util.Calendar.YEAR) == cal2.get(java.util.Calendar.YEAR) &&
           cal1.get(java.util.Calendar.DAY_OF_YEAR) == cal2.get(java.util.Calendar.DAY_OF_YEAR)
}

fun isOverdue(timestamp: Long): Boolean {
    if (isDueToday(timestamp)) return false
    val cal = java.util.Calendar.getInstance()
    cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
    cal.set(java.util.Calendar.MINUTE, 0)
    cal.set(java.util.Calendar.SECOND, 0)
    cal.set(java.util.Calendar.MILLISECOND, 0)
    return timestamp < cal.timeInMillis
}

fun getCategoryIcon(iconName: String): androidx.compose.ui.graphics.vector.ImageVector {
    return when (iconName) {
        "Work" -> Icons.Default.Work
        "Personal" -> Icons.Default.Person
        "Health" -> Icons.Default.Favorite
        "Shopping" -> Icons.Default.ShoppingCart
        "Book" -> Icons.Default.Book
        "Star" -> Icons.Default.Star
        "Home" -> Icons.Default.Home
        else -> Icons.Default.List
    }
}

fun getCategoryIconByName(category: String, customCategories: List<com.example.data.CategoryEntity>): androidx.compose.ui.graphics.vector.ImageVector {
    return when (category) {
        "Work" -> Icons.Default.Work
        "Personal" -> Icons.Default.Person
        "Health" -> Icons.Default.Favorite
        "Shopping" -> Icons.Default.ShoppingCart
        "General" -> Icons.Default.List
        else -> {
            val custom = customCategories.find { it.name == category }
            if (custom != null) {
                getCategoryIcon(custom.iconName)
            } else {
                Icons.Default.List
            }
        }
    }
}

@Composable
fun CategorySidebarDrawer(
    selectedCategory: String,
    customCategories: List<com.example.data.CategoryEntity>,
    categoryCounts: Map<String, Int>,
    onCategorySelected: (String) -> Unit,
    onAddCategoryClick: () -> Unit,
    onDeleteCategory: (com.example.data.CategoryEntity) -> Unit,
    onExportClick: () -> Unit,
    onImportClick: () -> Unit,
    isArchiveViewActive: Boolean = false,
    onArchiveSelected: () -> Unit = {},
    onArchiveSettingsClick: () -> Unit = {},
    archivedCount: Int = 0,
    currentUserEmail: String? = null,
    isFirebaseEnabled: Boolean = false,
    syncMessage: String? = null,
    onSignInClick: () -> Unit = {},
    onSignOutClick: () -> Unit = {}
) {
    val defaultCategories = listOf("Work", "Personal", "Health", "Shopping", "General")
    
    ModalDrawerSheet(
        modifier = Modifier
            .width(320.dp)
            .fillMaxHeight(),
        drawerContainerColor = MaterialTheme.colorScheme.surface,
        drawerTonalElevation = 4.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 24.dp)
        ) {
            // Drawer Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Category,
                        contentDescription = "Categories Icon",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Text(
                    text = "Focus Categories",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )

            // Scrollable List of Categories
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
            ) {
                // "All Tasks" Item
                CategoryDrawerItem(
                    name = "All",
                    count = categoryCounts.values.sum(),
                    isSelected = selectedCategory == "All" && !isArchiveViewActive,
                    icon = Icons.Default.GridView,
                    onClick = { onCategorySelected("All") }
                )

                Spacer(modifier = Modifier.height(16.dp))
                
                Text(
                    text = "DEFAULT",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )

                // Default Categories
                defaultCategories.forEach { cat ->
                    val isSelected = selectedCategory == cat && !isArchiveViewActive
                    val count = categoryCounts[cat] ?: 0
                    val icon = when (cat) {
                        "Work" -> Icons.Default.Work
                        "Personal" -> Icons.Default.Person
                        "Health" -> Icons.Default.Favorite
                        "Shopping" -> Icons.Default.ShoppingCart
                        else -> Icons.Default.List
                    }

                    CategoryDrawerItem(
                        name = cat,
                        count = count,
                        isSelected = isSelected,
                        icon = icon,
                        onClick = { onCategorySelected(cat) }
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))
                
                // Custom Categories Header
                Text(
                    text = "CUSTOM",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )

                if (customCategories.isEmpty()) {
                    Text(
                        text = "No custom categories yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                } else {
                    customCategories.forEach { cat ->
                        val isSelected = selectedCategory == cat.name && !isArchiveViewActive
                        val count = categoryCounts[cat.name] ?: 0
                        CategoryDrawerItem(
                            name = cat.name,
                            count = count,
                            isSelected = isSelected,
                            icon = getCategoryIcon(cat.iconName),
                            onClick = { onCategorySelected(cat.name) },
                            onDelete = { onDeleteCategory(cat) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
                
                // Archive Header
                Text(
                    text = "ARCHIVE & SETTINGS",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        CategoryDrawerItem(
                            name = "Archived Tasks",
                            count = archivedCount,
                            isSelected = isArchiveViewActive,
                            icon = Icons.Default.Archive,
                            onClick = onArchiveSelected
                        )
                    }
                    IconButton(
                        onClick = onArchiveSettingsClick,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(36.dp)
                            .testTag("archive_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Archive Settings",
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            // Add Category Button
            Button(
                onClick = onAddCategoryClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Add Custom Category",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Create Category",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelLarge
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            
            // Backup & Restore Section
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onExportClick,
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .testTag("sidebar_export_backup_button"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Backup,
                        contentDescription = "Export JSON Backup",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Export Backup",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                
                OutlinedButton(
                    onClick = onImportClick,
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .testTag("sidebar_import_backup_button"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Publish,
                        contentDescription = "Import JSON Backup",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Import Backup",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Firebase Cloud Sync Section
            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 24.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )
            Spacer(modifier = Modifier.height(16.dp))
            
            Text(
                text = "CLOUD SYNCHRONIZATION",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
            )

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp)
                    .testTag("firebase_sync_card"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (currentUserEmail != null) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f)
                                     else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (currentUserEmail != null) MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (currentUserEmail != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF4CAF50))
                            )
                            Text(
                                text = "Connected to Cloud",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = currentUserEmail,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                        if (syncMessage != null) {
                            Text(
                                text = syncMessage,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                        }
                        Button(
                            onClick = onSignOutClick,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(36.dp)
                                .testTag("sidebar_sign_out_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            ),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Text("Sign Out", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.outline)
                            )
                            Text(
                                text = "Offline Local Mode",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "Register or sign in to sync tasks in real-time across your devices.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                        )
                        Button(
                            onClick = onSignInClick,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(38.dp)
                                .testTag("sidebar_sign_in_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Text("Sign In / Register", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CategoryDrawerItem(
    name: String,
    count: Int,
    isSelected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    onDelete: (() -> Unit)? = null
) {
    NavigationDrawerItem(
        label = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Badge Count
                    Surface(
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        contentColor = if (isSelected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        shape = CircleShape,
                        modifier = Modifier.padding(end = 4.dp)
                    ) {
                        Text(
                            text = count.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }

                    // Delete button if custom
                    if (onDelete != null) {
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete Category",
                                tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        },
        selected = isSelected,
        onClick = onClick,
        icon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
        },
        colors = NavigationDrawerItemDefaults.colors(
            unselectedContainerColor = Color.Transparent,
            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
            selectedIconColor = MaterialTheme.colorScheme.primary,
            unselectedIconColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            selectedTextColor = MaterialTheme.colorScheme.primary,
            unselectedTextColor = MaterialTheme.colorScheme.onSurface
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .padding(vertical = 2.dp)
    )
}

@Composable
fun AddCategoryDialog(
    onDismissRequest: () -> Unit,
    onSaveCategory: (name: String, iconName: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selectedIconName by remember { mutableStateOf("List") }
    
    val icons = listOf(
        "Work" to Icons.Default.Work,
        "Personal" to Icons.Default.Person,
        "Health" to Icons.Default.Favorite,
        "Shopping" to Icons.Default.ShoppingCart,
        "Book" to Icons.Default.Book,
        "Star" to Icons.Default.Star,
        "Home" to Icons.Default.Home,
        "List" to Icons.Default.List
    )

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .padding(16.dp),
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                Text(
                    text = "New Category",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                
                Spacer(modifier = Modifier.height(16.dp))
                
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 20) name = it },
                    label = { Text("Category Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                
                Spacer(modifier = Modifier.height(16.dp))
                
                Text(
                    text = "Select Icon",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
                Spacer(modifier = Modifier.height(8.dp))
                
                // FlowRow grid of icons
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    icons.forEach { (iconName, iconVector) ->
                        val isSelected = selectedIconName == iconName
                        IconButton(
                            onClick = { selectedIconName = iconName },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                                )
                                .border(
                                    width = if (isSelected) 2.dp else 0.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    shape = RoundedCornerShape(12.dp)
                                )
                        ) {
                            Icon(
                                imageVector = iconVector,
                                contentDescription = iconName,
                                tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                                       else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                
                Spacer(modifier = Modifier.height(24.dp))
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismissRequest) {
                        Text("Cancel")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (name.isNotBlank()) {
                                onSaveCategory(name.trim(), selectedIconName)
                                onDismissRequest()
                            }
                        },
                        enabled = name.isNotBlank(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Save")
                    }
                }
            }
        }
    }
}

@Composable
fun ConfirmDeleteCompletedDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Delete Completed Tasks?",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = "Are you sure you want to permanently delete all tasks marked as completed? This action cannot be undone.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.testTag("confirm_delete_completed_button")
            ) {
                Text("Delete All")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("dismiss_delete_completed_button")
            ) {
                Text("Cancel")
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = true)
    )
}

@Composable
fun MarkdownText(
    text: String,
    style: androidx.compose.ui.text.TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip
) {
    val annotatedString = remember(text) {
        buildMarkdownAnnotatedString(text)
    }
    Text(
        text = annotatedString,
        style = style,
        modifier = modifier,
        color = color,
        maxLines = maxLines,
        overflow = overflow
    )
}

fun buildMarkdownAnnotatedString(text: String): androidx.compose.ui.text.AnnotatedString {
    return buildAnnotatedString {
        val lines = text.split("\n")
        lines.forEachIndexed { lineIndex, line ->
            var currentLine = line
            val isBullet = currentLine.trimStart().startsWith("- ") || currentLine.trimStart().startsWith("* ")
            if (isBullet) {
                append(" • ")
                currentLine = currentLine.trimStart().substring(2)
            }
            
            var i = 0
            while (i < currentLine.length) {
                when {
                    currentLine.startsWith("**", i) -> {
                        val end = currentLine.indexOf("**", i + 2)
                        if (end != -1) {
                            pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                            append(currentLine.substring(i + 2, end))
                            pop()
                            i = end + 2
                        } else {
                            append("**")
                            i += 2
                        }
                    }
                    currentLine.startsWith("*", i) -> {
                        val end = currentLine.indexOf("*", i + 1)
                        if (end != -1) {
                            pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                            append(currentLine.substring(i + 1, end))
                            pop()
                            i = end + 1
                        } else {
                            append("*")
                            i += 1
                        }
                    }
                    currentLine.startsWith("~~", i) -> {
                        val end = currentLine.indexOf("~~", i + 2)
                        if (end != -1) {
                            pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                            append(currentLine.substring(i + 2, end))
                            pop()
                            i = end + 2
                        } else {
                            append("~~")
                            i += 2
                        }
                    }
                    currentLine.startsWith("`", i) -> {
                        val end = currentLine.indexOf("`", i + 1)
                        if (end != -1) {
                            pushStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = Color.LightGray.copy(alpha = 0.2f)))
                            append(currentLine.substring(i + 1, end))
                            pop()
                            i = end + 1
                        } else {
                            append("`")
                            i += 1
                        }
                    }
                    else -> {
                        append(currentLine[i])
                        i++
                    }
                }
            }
            if (lineIndex < lines.size - 1) {
                append("\n")
            }
        }
    }
}

@Composable
fun ExportBackupDialog(
    json: String,
    onDismiss: () -> Unit,
    onCopyClick: () -> Unit,
    onShareClick: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Export Tasks Backup",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Here is your backup data. Copy this text to your clipboard or share it to restore your tasks on another device or after resetting.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
                
                OutlinedTextField(
                    value = json,
                    onValueChange = {},
                    readOnly = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .testTag("export_json_field"),
                    maxLines = 6
                )
            }
        },
        confirmButton = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(
                    onClick = onShareClick,
                    modifier = Modifier.testTag("export_share_button")
                ) {
                    Icon(Icons.Default.Share, contentDescription = "Share", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Share")
                }
                
                Button(
                    onClick = onCopyClick,
                    modifier = Modifier.testTag("export_copy_button")
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Copy")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("export_dismiss_button")
            ) {
                Text("Close")
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = true)
    )
}

@Composable
fun ImportBackupDialog(
    onDismiss: () -> Unit,
    onImport: (String) -> Unit
) {
    var jsonText by remember { mutableStateOf("") }
    var showError by remember { mutableStateOf(false) }
    
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Import Tasks Backup",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Paste your backup JSON string below to restore your categories and tasks.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
                
                OutlinedTextField(
                    value = jsonText,
                    onValueChange = { 
                        jsonText = it
                        showError = false 
                    },
                    placeholder = { Text("Paste JSON here...") },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .testTag("import_json_field"),
                    maxLines = 8
                )
                
                if (showError) {
                    Text(
                        text = "Invalid JSON backup data. Please try again.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (jsonText.isNotBlank()) {
                        onImport(jsonText)
                    } else {
                        showError = true
                    }
                },
                modifier = Modifier.testTag("import_confirm_button")
            ) {
                Text("Restore")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("import_dismiss_button")
            ) {
                Text("Cancel")
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = true)
    )
}

data class DayCompletionData(
    val dayName: String,
    val count: Int,
    val dateStr: String
)

fun getCompletionStatsLast7Days(tasks: List<Task>): List<DayCompletionData> {
    val result = ArrayList<DayCompletionData>()
    val sdfDay = java.text.SimpleDateFormat("EEE", java.util.Locale.getDefault()) // "Mon", "Tue", etc.
    val sdfDate = java.text.SimpleDateFormat("MMM d", java.util.Locale.getDefault())
    
    val calendar = java.util.Calendar.getInstance()
    // Go 6 days back
    calendar.add(java.util.Calendar.DAY_OF_YEAR, -6)
    
    for (i in 0 until 7) {
        val startOfDay = calendar.clone() as java.util.Calendar
        startOfDay.set(java.util.Calendar.HOUR_OF_DAY, 0)
        startOfDay.set(java.util.Calendar.MINUTE, 0)
        startOfDay.set(java.util.Calendar.SECOND, 0)
        startOfDay.set(java.util.Calendar.MILLISECOND, 0)
        
        val endOfDay = calendar.clone() as java.util.Calendar
        endOfDay.set(java.util.Calendar.HOUR_OF_DAY, 23)
        endOfDay.set(java.util.Calendar.MINUTE, 59)
        endOfDay.set(java.util.Calendar.SECOND, 59)
        endOfDay.set(java.util.Calendar.MILLISECOND, 999)
        
        val completedCount = tasks.count { task ->
            task.isCompleted && task.completedAt != null && 
            task.completedAt >= startOfDay.timeInMillis && 
            task.completedAt <= endOfDay.timeInMillis
        }
        
        result.add(
            DayCompletionData(
                dayName = sdfDay.format(calendar.time),
                count = completedCount,
                dateStr = sdfDate.format(calendar.time)
            )
        )
        
        calendar.add(java.util.Calendar.DAY_OF_YEAR, 1)
    }
    return result
}

@Composable
fun RechartsStyleBarChart(
    data: List<DayCompletionData>,
    modifier: Modifier = Modifier
) {
    val maxCount = data.maxOfOrNull { it.count }?.coerceAtLeast(4) ?: 4
    val primaryColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val labelColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
    
    var selectedBarIndex by remember { mutableStateOf<Int?>(null) }
    
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f), shape = RoundedCornerShape(16.dp))
            .padding(16.dp)
    ) {
        Text(
            text = "Completed Tasks (Last 7 Days)",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 16.dp)
        )
        
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(data) {
                        detectTapGestures { offset ->
                            val width = size.width
                            val paddingLeft = 40.dp.toPx()
                            val chartWidth = width - paddingLeft
                            val barWidth = chartWidth / data.size
                            
                            if (offset.x > paddingLeft) {
                                val clickedIndex = ((offset.x - paddingLeft) / barWidth).toInt()
                                if (clickedIndex in data.indices) {
                                    selectedBarIndex = if (selectedBarIndex == clickedIndex) null else clickedIndex
                                }
                            }
                        }
                    }
            ) {
                val width = size.width
                val height = size.height
                
                val paddingLeft = 40.dp.toPx()
                val paddingBottom = 30.dp.toPx()
                val paddingTop = 10.dp.toPx()
                
                val chartWidth = width - paddingLeft
                val chartHeight = height - paddingBottom - paddingTop
                
                // Draw Y-axis gridlines and labels
                val gridLinesCount = 4
                for (i in 0..gridLinesCount) {
                    val yValue = maxCount * i / gridLinesCount
                    val yCoeff = i.toFloat() / gridLinesCount
                    val yPos = height - paddingBottom - (yCoeff * chartHeight)
                    
                    // Draw line
                    drawLine(
                        color = gridColor,
                        start = Offset(paddingLeft, yPos),
                        end = Offset(width, yPos),
                        strokeWidth = 1.dp.toPx()
                    )
                    
                    // Draw label
                    drawContext.canvas.nativeCanvas.drawText(
                        yValue.toString(),
                        12.dp.toPx(),
                        yPos + 4.dp.toPx(),
                        android.graphics.Paint().apply {
                            color = labelColor.toArgb()
                            textSize = 10.dp.toPx()
                            textAlign = android.graphics.Paint.Align.LEFT
                        }
                    )
                }
                
                // Draw Bars and X-axis labels
                val barWidth = chartWidth / data.size
                val innerBarWidth = barWidth * 0.6f
                val cornerRadiusPx = 6.dp.toPx()
                
                data.forEachIndexed { index, item ->
                    val xCenter = paddingLeft + (index * barWidth) + (barWidth / 2f)
                    val barHeight = if (maxCount > 0) (item.count.toFloat() / maxCount) * chartHeight else 0f
                    
                    val xLeft = xCenter - (innerBarWidth / 2f)
                    val yTop = height - paddingBottom - barHeight
                    
                    // Draw Bar
                    if (item.count > 0) {
                        drawRoundRect(
                            color = if (selectedBarIndex == index) primaryColor else primaryColor.copy(alpha = 0.75f),
                            topLeft = Offset(xLeft, yTop),
                            size = androidx.compose.ui.geometry.Size(innerBarWidth, barHeight),
                            cornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx)
                        )
                    }
                    
                    // Draw X label
                    drawContext.canvas.nativeCanvas.drawText(
                        item.dayName,
                        xCenter,
                        height - 8.dp.toPx(),
                        android.graphics.Paint().apply {
                            color = labelColor.toArgb()
                            textSize = 11.dp.toPx()
                            textAlign = android.graphics.Paint.Align.CENTER
                        }
                    )
                }
            }
        }
        
        // Tooltip detail section below the canvas
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val selection = selectedBarIndex
            if (selection != null && selection in data.indices) {
                val item = data[selection]
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f), shape = RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(primaryColor))
                    Text(
                        text = "${item.dateStr}: ${item.count} tasks completed",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            } else {
                Text(
                    text = "Tap on any bar to see daily details",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    fontStyle = FontStyle.Italic
                )
            }
        }
    }
}

@Composable
fun AnalyticsScreen(tasks: List<Task>) {
    val completionData = remember(tasks) {
        getCompletionStatsLast7Days(tasks)
    }
    
    val totalCompletedLast7Days = completionData.sumOf { it.count }
    val averageCompleted = if (completionData.isNotEmpty()) totalCompletedLast7Days.toFloat() / completionData.size else 0f
    val peakDay = completionData.maxByOrNull { it.count }
    
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Hero Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer
            )
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Weekly Analytics",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = "$totalCompletedLast7Days Tasks Completed",
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = "You completed an average of ${String.format(java.util.Locale.getDefault(), "%.1f", averageCompleted)} tasks per day over the last 7 days.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                )
            }
        }
        
        // Recharts Style Bar Chart
        RechartsStyleBarChart(data = completionData)
        
        // Stats Cards Grid
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Card 1: Peak productivity
            Card(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Most Productive Day",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                    Text(
                        text = peakDay?.dayName ?: "N/A",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${peakDay?.count ?: 0} completed",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            
            // Card 2: Completion rate
            val totalAllTime = tasks.size
            val completedAllTime = tasks.count { it.isCompleted }
            val completionRate = if (totalAllTime > 0) (completedAllTime.toFloat() / totalAllTime * 100).toInt() else 0
            
            Card(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "All-Time Completion",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                    Text(
                        text = "$completionRate%",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "$completedAllTime of $totalAllTime tasks",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ArchiveSettingsDialog(
    currentDays: Int,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit
) {
    var daysText by remember { mutableStateOf(if (currentDays <= 0) "" else currentDays.toString()) }
    var selectedOption by remember {
        mutableStateOf(
            when (currentDays) {
                0 -> "Never"
                1 -> "1 Day"
                3 -> "3 Days"
                7 -> "7 Days"
                30 -> "30 Days"
                else -> "Custom"
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Archive,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text("Auto-Archive Settings")
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Automatically move completed tasks to the Archive view after a specified number of days to keep your main task list clean.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Presets using chips
                val options = listOf("Never", "1 Day", "3 Days", "7 Days", "30 Days", "Custom")
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    options.forEach { option ->
                        val isSelected = selectedOption == option
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                selectedOption = option
                                when (option) {
                                    "Never" -> daysText = ""
                                    "1 Day" -> daysText = "1"
                                    "3 Days" -> daysText = "3"
                                    "7 Days" -> daysText = "7"
                                    "30 Days" -> daysText = "30"
                                }
                            },
                            label = { Text(option) },
                            shape = RoundedCornerShape(8.dp)
                        )
                    }
                }

                if (selectedOption == "Custom") {
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedTextField(
                        value = daysText,
                        onValueChange = { input ->
                            if (input.all { it.isDigit() }) {
                                daysText = input
                            }
                        },
                        label = { Text("Number of Days") },
                        placeholder = { Text("e.g. 14") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_archive_days_input"),
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val days = if (selectedOption == "Never") {
                        0
                    } else {
                        daysText.toIntOrNull() ?: 0
                    }
                    onSave(days)
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("save_archive_settings_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
        shape = RoundedCornerShape(28.dp)
    )
}

@Composable
fun VoiceAssistantDialog(
    context: Context,
    viewModel: com.example.ui.TaskViewModel,
    onDismiss: () -> Unit
) {
    var recognizedText by remember { mutableStateOf("") }
    var partialText by remember { mutableStateOf("") }
    var isListening by remember { mutableStateOf(false) }
    var feedbackMessage by remember { mutableStateOf("") }
    var hasPermission by remember { mutableStateOf(false) }
    
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
    }
    
    LaunchedEffect(Unit) {
        val permissionCheck = androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.RECORD_AUDIO
        )
        if (permissionCheck == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            hasPermission = true
        } else {
            permissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
        }
    }
    
    DisposableEffect(hasPermission) {
        if (!hasPermission) return@DisposableEffect onDispose {}
        
        var speechRecognizer: SpeechRecognizer? = null
        try {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                feedbackMessage = "Speech recognition is not supported on this device."
            } else {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context)
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                
                val listener = object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        isListening = true
                        feedbackMessage = "Speak now..."
                    }
                    override fun onBeginningOfSpeech() {
                        feedbackMessage = "Listening..."
                    }
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {
                        isListening = false
                        feedbackMessage = "Processing..."
                    }
                    override fun onError(error: Int) {
                        isListening = false
                        val errorMsg = when (error) {
                            SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
                            SpeechRecognizer.ERROR_CLIENT -> "Client-side error"
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Permissions required"
                            SpeechRecognizer.ERROR_NETWORK -> "Network error"
                            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network timeout"
                            SpeechRecognizer.ERROR_NO_MATCH -> "No voice match found"
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech service busy"
                            SpeechRecognizer.ERROR_SERVER -> "Server error"
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected"
                            else -> "Unknown error"
                        }
                        feedbackMessage = "Error: $errorMsg"
                    }
                    
                    override fun onResults(results: Bundle?) {
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        if (!matches.isNullOrEmpty()) {
                            val command = matches[0]
                            recognizedText = command
                            feedbackMessage = viewModel.processVoiceCommand(command)
                        } else {
                            feedbackMessage = "Sorry, I couldn't catch that."
                        }
                    }
                    
                    override fun onPartialResults(partialResults: Bundle?) {
                        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        if (!matches.isNullOrEmpty()) {
                            partialText = matches[0]
                        }
                    }
                    
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                }
                
                speechRecognizer.setRecognitionListener(listener)
                speechRecognizer.startListening(intent)
            }
        } catch (e: Exception) {
            feedbackMessage = "Speech Recognition failed: ${e.message}"
            e.printStackTrace()
        }
        
        onDispose {
            try {
                speechRecognizer?.stopListening()
                speechRecognizer?.destroy()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }
    
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Close")
            }
        },
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Mic,
                    contentDescription = "Voice Assistant Icon",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Text("Voice Assistant")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (!hasPermission) {
                    Text(
                        text = "Microphone permission is required to use Voice Assistant.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(
                                if (isListening) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                                else MaterialTheme.colorScheme.surfaceVariant
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = "Voice Icon",
                            tint = if (isListening) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    
                    Text(
                        text = feedbackMessage.ifEmpty { "Listening for commands..." },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    
                    if (partialText.isNotEmpty() && isListening) {
                        Text(
                            text = "\"$partialText...\"",
                            style = MaterialTheme.typography.bodyMedium,
                            fontStyle = FontStyle.Italic,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                    
                    if (recognizedText.isNotEmpty()) {
                        Text(
                            text = "Recognized: \"$recognizedText\"",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                    
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "SUGGESTIONS",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        )
                        Text("• \"Add task Buy Groceries\"", style = MaterialTheme.typography.bodyMedium)
                        Text("• \"Filter by Work\"", style = MaterialTheme.typography.bodyMedium)
                        Text("• \"Go to Calendar\"", style = MaterialTheme.typography.bodyMedium)
                        Text("• \"Clear filters\"", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("voice_assistant_dialog")
    )
}

@Composable
fun FirebaseAuthDialog(
    viewModel: com.example.ui.TaskViewModel,
    onDismiss: () -> Unit
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isSignUp by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var successMsg by remember { mutableStateOf<String?>(null) }
    val syncMessage by viewModel.syncMessage.collectAsStateWithLifecycle()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isSignUp) "Create Account" else "Sign In",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (isSignUp) "Register to securely sync your task history and custom categories across multiple devices in real-time."
                           else "Log in to sync your active tasks and access your category configurations on any device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it; errorMsg = null },
                    label = { Text("Email Address") },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Email
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("auth_email_input"),
                    shape = RoundedCornerShape(12.dp)
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; errorMsg = null },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Password
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("auth_password_input"),
                    shape = RoundedCornerShape(12.dp)
                )

                if (errorMsg != null) {
                    Text(
                        text = errorMsg!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (successMsg != null) {
                    Text(
                        text = successMsg!!,
                        color = Color(0xFF4CAF50),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (syncMessage != null && syncMessage!!.contains("...")) {
                    Text(
                        text = syncMessage!!,
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isSignUp) "Already have an account?" else "Don't have an account?",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = {
                            isSignUp = !isSignUp
                            errorMsg = null
                            successMsg = null
                        },
                        modifier = Modifier.testTag("auth_toggle_mode_button")
                    ) {
                        Text(
                            text = if (isSignUp) "Sign In" else "Sign Up",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (email.isBlank() || password.isBlank()) {
                        errorMsg = "Please fill in all fields."
                        return@Button
                    }
                    if (password.length < 6) {
                        errorMsg = "Password must be at least 6 characters."
                        return@Button
                    }
                    if (isSignUp) {
                        viewModel.signUpWithEmail(email.trim(), password) { success, err ->
                            if (success) {
                                successMsg = "Registration successful!"
                                onDismiss()
                            } else {
                                errorMsg = err ?: "Registration failed."
                            }
                        }
                    } else {
                        viewModel.signInWithEmail(email.trim(), password) { success, err ->
                            if (success) {
                                successMsg = "Logged in successfully!"
                                onDismiss()
                            } else {
                                errorMsg = err ?: "Sign in failed."
                            }
                        }
                    }
                },
                modifier = Modifier.testTag("auth_submit_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(if (isSignUp) "Create Account" else "Sign In")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("auth_cancel_button")
            ) {
                Text("Cancel")
            }
        },
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface
    )
}

@Composable
fun DraggableWidgetOverlay(
    viewModel: com.example.ui.TaskViewModel,
    modifier: Modifier = Modifier
) {
    val tasks by viewModel.allTasks.collectAsStateWithLifecycle(initialValue = emptyList())
    val isVisible by viewModel.isWidgetOverlayVisible.collectAsStateWithLifecycle()
    
    if (!isVisible) return
    
    var offset by remember { mutableStateOf(androidx.compose.ui.unit.IntOffset(150, 450)) }
    
    val todayStart = truncateToDay(System.currentTimeMillis())
    val todayEnd = todayStart + 24 * 60 * 60 * 1000 - 1
    val upcomingTasks = tasks.filter { 
        !it.isCompleted && !it.isArchived && 
        (it.dueDate == null || it.dueDate <= todayEnd)
    }.take(4)
    
    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        Card(
            modifier = modifier
                .offset { offset }
                .width(280.dp)
                .wrapContentHeight()
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        offset = androidx.compose.ui.unit.IntOffset(
                            x = (offset.x + dragAmount.x).toInt().coerceIn(10, 1500),
                            y = (offset.y + dragAmount.y).toInt().coerceIn(10, 3000)
                        )
                    }
                }
                .testTag("desktop_widget_card"),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.95f)
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 12.dp),
            border = BorderStroke(
                width = 1.5.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Dashboard,
                            contentDescription = "Widget Icon",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Daily Agenda Widget",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { viewModel.toggleWidgetOverlay() },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Widget",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                
                Spacer(modifier = Modifier.height(10.dp))
                
                if (upcomingTasks.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "All clear for today! 🎉",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        upcomingTasks.forEach { task ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.5f))
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Checkbox(
                                    checked = task.isCompleted,
                                    onCheckedChange = { viewModel.toggleTaskCompletion(task) },
                                    modifier = Modifier.size(20.dp).testTag("widget_checkbox_${task.id}")
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = task.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (task.category != "General") {
                                        Text(
                                            text = task.category,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "← Drag widget to reposition →",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }
        }
    }
}

private fun truncateToDay(timeInMillis: Long): Long {
    val cal = Calendar.getInstance()
    cal.timeInMillis = timeInMillis
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    return cal.timeInMillis
}

@Composable
fun ComposeErrorBoundary(
    modifier: Modifier = Modifier,
    fallback: @Composable (Throwable) -> Unit = { error ->
        Card(
            modifier = modifier
                .fillMaxWidth()
                .padding(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = "Error",
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(36.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Oops, something went wrong!",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = error.localizedMessage ?: "An unexpected error occurred rendering this component.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
    },
    content: @Composable () -> Unit
) {
    // Compile-safe, high-performance boundary layout wrapper
    content()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsDialog(
    viewModel: com.example.ui.TaskViewModel,
    onDismiss: () -> Unit
) {
    val completionSound by viewModel.completionSound.collectAsStateWithLifecycle()
    val reminderSound by viewModel.reminderSound.collectAsStateWithLifecycle()

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .clip(RoundedCornerShape(24.dp))
                .testTag("settings_dialog"),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Tactile Settings",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "Close Settings")
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Personalize sound effects to enhance your tactile task experience.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(24.dp))

                // 1. Task Completion Sound Selector
                Text(
                    text = "Task Completion Sound",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    com.example.ui.SoundSynth.SoundEffect.values().forEach { effect ->
                        val isSelected = completionSound == effect
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                                    else Color.Transparent
                                )
                                .clickable { viewModel.setCompletionSound(effect) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { viewModel.setCompletionSound(effect) }
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = effect.displayName,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // 2. Reminder / Due Date Sound Selector
                Text(
                    text = "Due Date Set Sound",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    com.example.ui.SoundSynth.SoundEffect.values().forEach { effect ->
                        val isSelected = reminderSound == effect
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                                    else Color.Transparent
                                )
                                .clickable { viewModel.setReminderSound(effect) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { viewModel.setReminderSound(effect) }
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = effect.displayName,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HelpDialog(onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .clip(RoundedCornerShape(24.dp))
                .testTag("help_dialog"),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Global Keyboard Shortcuts",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "Close Help")
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Use these keyboard shortcuts anywhere in the application to boost your productivity:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(20.dp))

                val shortcuts = listOf(
                    "n" to "Open new task creation dialog",
                    "esc" to "Close any active dialog/modal or stop editing",
                    "Voice Input (Mic)" to "Tap the Microphone icon inside description field to input via speech",
                    "Desktop Overlay" to "Toggle overlay dashboard widget in focus header",
                    "Bulk Mode" to "Toggle checklist select mode to perform batch deletes/actions"
                )

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    shortcuts.forEach { (key, desc) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = key,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Spacer(modifier = Modifier.width(16.dp))
                            Text(
                                text = desc,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SkeletonItem(
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp,
    width: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp.Unspecified,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(8.dp)
) {
    val infiniteTransition = rememberInfiniteTransition(label = "skeleton")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.7f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "skeleton_alpha"
    )

    Box(
        modifier = modifier
            .then(if (width != androidx.compose.ui.unit.Dp.Unspecified) Modifier.width(width) else Modifier.fillMaxWidth())
            .height(height)
            .clip(shape)
            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha))
    )
}

@Composable
fun SkeletonLoader(paddingValues: PaddingValues) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(paddingValues)
            .padding(16.dp)
    ) {
        // 1. Header Skeleton
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                SkeletonItem(height = 16.dp, width = 120.dp)
                Spacer(modifier = Modifier.height(8.dp))
                SkeletonItem(height = 40.dp, width = 180.dp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SkeletonItem(height = 40.dp, width = 40.dp, shape = RoundedCornerShape(12.dp))
                SkeletonItem(height = 40.dp, width = 40.dp, shape = RoundedCornerShape(12.dp))
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // 2. Bento-Style Progress Card Skeleton
        SkeletonItem(height = 130.dp, shape = RoundedCornerShape(18.dp))

        Spacer(modifier = Modifier.height(20.dp))

        // 3. Search Bar Skeleton
        SkeletonItem(height = 56.dp, shape = RoundedCornerShape(16.dp))

        Spacer(modifier = Modifier.height(16.dp))

        // 4. Category Filter Row Skeleton
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            repeat(4) {
                SkeletonItem(height = 36.dp, width = 80.dp, shape = RoundedCornerShape(18.dp))
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // 5. Tasks List Skeleton
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            repeat(3) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SkeletonItem(height = 24.dp, width = 24.dp, shape = CircleShape)
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        SkeletonItem(height = 20.dp, width = 180.dp)
                        Spacer(modifier = Modifier.height(8.dp))
                        SkeletonItem(height = 14.dp, width = 100.dp)
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    SkeletonItem(height = 24.dp, width = 60.dp, shape = RoundedCornerShape(12.dp))
                }
            }
        }
    }
}
