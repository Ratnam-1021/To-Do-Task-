package com.example.ui

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.Task
import com.example.data.TaskRepository
import com.example.data.CategoryEntity
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Date

class TaskViewModel(
    private val repository: TaskRepository,
    private val context: Context
) : ViewModel() {

    fun checkAndGenerateRecurringTasks() {
        viewModelScope.launch {
            try {
                val tasksList = allTasks.first()
                val recurringParents = tasksList.filter { it.isRecurring && it.recurrenceParentId == null }
                val newTasksToInsert = mutableListOf<Task>()
                for (parent in recurringParents) {
                    val occurrences = generateOccurrencesForTask(parent, tasksList)
                    newTasksToInsert.addAll(occurrences)
                }
                if (newTasksToInsert.isNotEmpty()) {
                    for (task in newTasksToInsert) {
                        repository.insert(task)
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private val sharedPrefs = context.getSharedPreferences("todo_prefs", Context.MODE_PRIVATE)

    // Firebase State
    private val _currentUserEmail = MutableStateFlow<String?>(null)
    val currentUserEmail: StateFlow<String?> = _currentUserEmail.asStateFlow()

    private val _isFirebaseEnabled = MutableStateFlow(false)
    val isFirebaseEnabled: StateFlow<Boolean> = _isFirebaseEnabled.asStateFlow()

    private val _syncMessage = MutableStateFlow<String?>(null)
    val syncMessage: StateFlow<String?> = _syncMessage.asStateFlow()

    private val _isInitializing = MutableStateFlow(true)
    val isInitializing: StateFlow<Boolean> = _isInitializing.asStateFlow()

    private var firestoreListener: ListenerRegistration? = null

    // Draggable Desktop Widget Overlay State
    private val _isWidgetOverlayVisible = MutableStateFlow(sharedPrefs.getBoolean("widget_overlay_visible", false))
    val isWidgetOverlayVisible: StateFlow<Boolean> = _isWidgetOverlayVisible.asStateFlow()

    // Sound Settings Preferences
    private val _completionSound = MutableStateFlow(
        try {
            SoundSynth.SoundEffect.valueOf(
                sharedPrefs.getString("completion_sound_effect", SoundSynth.SoundEffect.GENTLE_CHIME.name) ?: SoundSynth.SoundEffect.GENTLE_CHIME.name
            )
        } catch (e: Exception) {
            SoundSynth.SoundEffect.GENTLE_CHIME
        }
    )
    val completionSound: StateFlow<SoundSynth.SoundEffect> = _completionSound.asStateFlow()

    private val _reminderSound = MutableStateFlow(
        try {
            SoundSynth.SoundEffect.valueOf(
                sharedPrefs.getString("reminder_sound_effect", SoundSynth.SoundEffect.COSMIC_PING.name) ?: SoundSynth.SoundEffect.COSMIC_PING.name
            )
        } catch (e: Exception) {
            SoundSynth.SoundEffect.COSMIC_PING
        }
    )
    val reminderSound: StateFlow<SoundSynth.SoundEffect> = _reminderSound.asStateFlow()

    fun setCompletionSound(effect: SoundSynth.SoundEffect) {
        _completionSound.value = effect
        sharedPrefs.edit().putString("completion_sound_effect", effect.name).apply()
        viewModelScope.launch {
            SoundSynth.playCompletionSound(effect)
        }
    }

    fun setReminderSound(effect: SoundSynth.SoundEffect) {
        _reminderSound.value = effect
        sharedPrefs.edit().putString("reminder_sound_effect", effect.name).apply()
        viewModelScope.launch {
            SoundSynth.playReminderSound(effect)
        }
    }

    fun toggleWidgetOverlay() {
        val nextVal = !_isWidgetOverlayVisible.value
        _isWidgetOverlayVisible.value = nextVal
        sharedPrefs.edit().putBoolean("widget_overlay_visible", nextVal).apply()
    }

    fun initializeFirebase() {
        try {
            // Safe check for initialized FirebaseApp instances
            val apps = com.google.firebase.FirebaseApp.getApps(context)
            if (apps.isNotEmpty()) {
                val firebaseApp = com.google.firebase.FirebaseApp.getInstance()
                _isFirebaseEnabled.value = firebaseApp != null
                
                // Proper ordering: verify App is available before retrieving Auth & Firestore
                if (firebaseApp != null) {
                    val auth = FirebaseAuth.getInstance()
                    auth.addAuthStateListener { firebaseAuth ->
                        val user = firebaseAuth.currentUser
                        if (user != null) {
                            _currentUserEmail.value = user.email
                            _syncMessage.value = "Cloud Synced"
                            startFirestoreSync(user.uid)
                        } else {
                            _currentUserEmail.value = null
                            _syncMessage.value = "Local mode (Logged out)"
                            try {
                                firestoreListener?.remove()
                            } catch (e: Exception) {
                                e.printStackTrace()
                            }
                            firestoreListener = null
                            // If user is not logged in, authentication check is complete and we can stop loading
                            _isInitializing.value = false
                        }
                    }
                } else {
                    _isInitializing.value = false
                }
            } else {
                _isFirebaseEnabled.value = false
                _syncMessage.value = "Local mode (Firebase not initialized)"
                _isInitializing.value = false
            }
        } catch (e: Exception) {
            _isFirebaseEnabled.value = false
            _syncMessage.value = "Local mode (Firebase unavailable)"
            _isInitializing.value = false
            Log.e("FirebaseInit", "Firebase is not configured or unavailable.", e)
        }
    }

    fun signInWithEmail(email: String, password: String, onResult: (Boolean, String?) -> Unit) {
        if (!_isFirebaseEnabled.value) {
            onResult(false, "Firebase is not available.")
            return
        }
        _syncMessage.value = "Signing in..."
        FirebaseAuth.getInstance().signInWithEmailAndPassword(email, password)
            .addOnSuccessListener { result ->
                val user = result.user
                if (user != null) {
                    _currentUserEmail.value = user.email
                    _syncMessage.value = "Signed in as ${user.email}"
                    startFirestoreSync(user.uid)
                    onResult(true, null)
                } else {
                    _syncMessage.value = "Sign in failed: no user data"
                    onResult(false, "No user profile returned.")
                }
            }
            .addOnFailureListener { exception ->
                _syncMessage.value = "Sign in failed"
                onResult(false, exception.message)
            }
    }

    fun signUpWithEmail(email: String, password: String, onResult: (Boolean, String?) -> Unit) {
        if (!_isFirebaseEnabled.value) {
            onResult(false, "Firebase is not available.")
            return
        }
        _syncMessage.value = "Registering..."
        FirebaseAuth.getInstance().createUserWithEmailAndPassword(email, password)
            .addOnSuccessListener { result ->
                val user = result.user
                if (user != null) {
                    _currentUserEmail.value = user.email
                    _syncMessage.value = "Registered: ${user.email}"
                    startFirestoreSync(user.uid)
                    onResult(true, null)
                } else {
                    _syncMessage.value = "Registration failed"
                    onResult(false, "No user profile created.")
                }
            }
            .addOnFailureListener { exception ->
                _syncMessage.value = "Registration failed"
                onResult(false, exception.message)
            }
    }

    fun signOutUser() {
        if (!_isFirebaseEnabled.value) return
        try {
            firestoreListener?.remove()
            firestoreListener = null
            FirebaseAuth.getInstance().signOut()
            _currentUserEmail.value = null
            _syncMessage.value = "Logged out"
        } catch (e: Exception) {
            Log.e("FirebaseSignOut", "Failed to sign out.", e)
        }
    }

    private var isInitialSync = true

    fun startFirestoreSync(userId: String) {
        if (!_isFirebaseEnabled.value) {
            _isInitializing.value = false
            return
        }
        try {
            firestoreListener?.remove()
            _syncMessage.value = "Connecting to cloud..."
            isInitialSync = true
            val db = FirebaseFirestore.getInstance()
            firestoreListener = db.collection("users").document(userId).collection("tasks")
                .addSnapshotListener { snapshots, e ->
                    if (e != null) {
                        _syncMessage.value = "Sync error: ${e.message}"
                        _isInitializing.value = false
                        return@addSnapshotListener
                    }
                    if (snapshots != null) {
                        _syncMessage.value = "Cloud Synced"
                        _isInitializing.value = false
                        viewModelScope.launch {
                            try {
                                val localTasks = repository.getAllTasksSync()
                                val localTasksMap = localTasks.associateBy { it.id }
                                
                                // Process precise document changes (added, modified, removed) to avoid resurrection issues
                                for (change in snapshots.documentChanges) {
                                    val doc = change.document
                                    val data = doc.data
                                    val idStr = doc.id
                                    val id = idStr.toIntOrNull() ?: continue
                                    
                                    when (change.type) {
                                        com.google.firebase.firestore.DocumentChange.Type.ADDED,
                                        com.google.firebase.firestore.DocumentChange.Type.MODIFIED -> {
                                            val remoteTask = documentToTask(id, data)
                                            val localTask = localTasksMap[id]
                                            
                                            if (localTask == null) {
                                                repository.insert(remoteTask)
                                            } else {
                                                if (localTask.title != remoteTask.title ||
                                                    localTask.description != remoteTask.description ||
                                                    localTask.isCompleted != remoteTask.isCompleted ||
                                                    localTask.priority != remoteTask.priority ||
                                                    localTask.category != remoteTask.category ||
                                                    localTask.dueDate != remoteTask.dueDate ||
                                                    localTask.isArchived != remoteTask.isArchived ||
                                                    localTask.subtasksJson != remoteTask.subtasksJson ||
                                                    localTask.tagsString != remoteTask.tagsString) {
                                                    repository.update(remoteTask)
                                                }
                                            }
                                        }
                                        com.google.firebase.firestore.DocumentChange.Type.REMOVED -> {
                                            if (localTasksMap.containsKey(id)) {
                                                repository.deleteById(id)
                                            }
                                        }
                                    }
                                }
                                
                                // On initial sync, upload any local-only tasks that are missing in Firestore (to support offline-to-online transition)
                                if (isInitialSync) {
                                    isInitialSync = false
                                    val remoteIds = snapshots.documents.mapNotNull { it.id.toIntOrNull() }.toSet()
                                    for (localTask in localTasks) {
                                        if (!remoteIds.contains(localTask.id)) {
                                            uploadTaskToFirestore(userId, localTask)
                                        }
                                    }
                                }
                            } catch (err: Exception) {
                                err.printStackTrace()
                            }
                        }
                    } else {
                        _isInitializing.value = false
                    }
                }
        } catch (ex: Exception) {
            _syncMessage.value = "Sync failed: ${ex.message}"
            _isInitializing.value = false
        }
    }

    private fun uploadTaskToFirestore(userId: String, task: Task) {
        if (!_isFirebaseEnabled.value) return
        viewModelScope.launch {
            try {
                val db = FirebaseFirestore.getInstance()
                db.collection("users").document(userId).collection("tasks")
                    .document(task.id.toString())
                    .set(taskToMap(task))
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun deleteTaskFromFirestore(userId: String, taskId: Int) {
        if (!_isFirebaseEnabled.value) return
        viewModelScope.launch {
            try {
                val db = FirebaseFirestore.getInstance()
                db.collection("users").document(userId).collection("tasks")
                    .document(taskId.toString())
                    .delete()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun documentToTask(id: Int, data: Map<String, Any>): Task {
        return Task(
            id = id,
            title = data["title"] as? String ?: "",
            description = data["description"] as? String ?: "",
            isCompleted = data["isCompleted"] as? Boolean ?: false,
            priority = data["priority"] as? String ?: "Medium",
            category = data["category"] as? String ?: "General",
            dueDate = (data["dueDate"] as? Number)?.toLong(),
            createdAt = (data["createdAt"] as? Number)?.toLong() ?: System.currentTimeMillis(),
            completedAt = (data["completedAt"] as? Number)?.toLong(),
            isRecurring = data["isRecurring"] as? Boolean ?: false,
            recurrencePattern = data["recurrencePattern"] as? String ?: "None",
            recurrenceInterval = (data["recurrenceInterval"] as? Number)?.toInt() ?: 1,
            recurrenceUnit = data["recurrenceUnit"] as? String ?: "Days",
            recurrenceParentId = (data["recurrenceParentId"] as? Number)?.toInt(),
            position = (data["position"] as? Number)?.toInt() ?: 0,
            isArchived = data["isArchived"] as? Boolean ?: false,
            subtasksJson = data["subtasksJson"] as? String ?: "[]",
            tagsString = data["tagsString"] as? String ?: ""
        )
    }

    private fun taskToMap(task: Task): Map<String, Any?> {
        return mapOf(
            "id" to task.id,
            "title" to task.title,
            "description" to task.description,
            "isCompleted" to task.isCompleted,
            "priority" to task.priority,
            "category" to task.category,
            "dueDate" to task.dueDate,
            "createdAt" to task.createdAt,
            "completedAt" to task.completedAt,
            "isRecurring" to task.isRecurring,
            "recurrencePattern" to task.recurrencePattern,
            "recurrenceInterval" to task.recurrenceInterval,
            "recurrenceUnit" to task.recurrenceUnit,
            "recurrenceParentId" to task.recurrenceParentId,
            "position" to task.position,
            "isArchived" to task.isArchived,
            "subtasksJson" to task.subtasksJson,
            "tagsString" to task.tagsString
        )
    }

    fun processVoiceCommand(spokenText: String): String {
        val text = spokenText.trim().lowercase()
        
        // Match Add task [title]
        val addTaskRegex = Regex("^(?:add task|create task|new task) (.*)$", RegexOption.IGNORE_CASE)
        val matchAdd = addTaskRegex.find(text)
        if (matchAdd != null) {
            val taskTitle = matchAdd.groupValues[1].trim()
            if (taskTitle.isNotEmpty()) {
                addTask(
                    title = taskTitle.replaceFirstChar { it.uppercase() },
                    description = "Added via Voice Assistant",
                    priority = "Medium",
                    category = "General",
                    dueDate = null
                )
                return "Created task: \"${taskTitle}\""
            }
        }
        
        // Match Filter by [category]
        val filterRegex = Regex("^(?:filter by|category|show category|filter) (.*)$", RegexOption.IGNORE_CASE)
        val matchFilter = filterRegex.find(text)
        if (matchFilter != null) {
            val catName = matchFilter.groupValues[1].trim().lowercase()
            val defaultCategories = listOf("work", "personal", "health", "shopping", "general")
            val matchedCat = defaultCategories.find { it == catName }
                ?: customCategories.value.find { it.name.lowercase() == catName }?.name
            
            if (matchedCat != null) {
                selectedCategory.value = matchedCat.replaceFirstChar { it.uppercase() }
                isArchiveView.value = false
                return "Filtering tasks by: ${matchedCat.replaceFirstChar { it.uppercase() }}"
            } else if (catName == "all" || catName == "all tasks" || catName == "everything") {
                selectedCategory.value = "All"
                isArchiveView.value = false
                return "Showing all tasks"
            }
        }
        
        // Match Navigation Commands
        if (text.contains("go to tasks") || text.contains("show tasks") || text.contains("view tasks")) {
            triggerShortcut("go_to_tasks")
            return "Navigated to Tasks"
        }
        if (text.contains("go to calendar") || text.contains("show calendar") || text.contains("view calendar")) {
            triggerShortcut("go_to_calendar")
            return "Navigated to Calendar"
        }
        if (text.contains("go to analytics") || text.contains("show analytics") || text.contains("view analytics")) {
            triggerShortcut("go_to_analytics")
            return "Navigated to Analytics"
        }
        if (text.contains("clear filter") || text.contains("reset filter") || text.contains("show all")) {
            selectedCategory.value = "All"
            isArchiveView.value = false
            searchQuery.value = ""
            return "Cleared all filters"
        }
        
        // Search command
        val searchRegex = Regex("^(?:search for|find|search) (.*)$", RegexOption.IGNORE_CASE)
        val matchSearch = searchRegex.find(text)
        if (matchSearch != null) {
            val query = matchSearch.groupValues[1].trim()
            searchQuery.value = query
            return "Searching for: \"${query}\""
        }
        
        return "Command not recognized. Try saying: \"Add task Buy Groceries\" or \"Filter by Work\""
    }

    // Theme state
    private val _isDarkTheme = MutableStateFlow(
        if (sharedPrefs.contains("is_dark_theme")) {
            sharedPrefs.getBoolean("is_dark_theme", false)
        } else {
            val nightModeFlags = context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
            nightModeFlags == android.content.res.Configuration.UI_MODE_NIGHT_YES
        }
    )
    val isDarkTheme: StateFlow<Boolean> = _isDarkTheme.asStateFlow()

    fun toggleTheme() {
        val nextValue = !_isDarkTheme.value
        _isDarkTheme.value = nextValue
        sharedPrefs.edit().putBoolean("is_dark_theme", nextValue).apply()
    }

    // Global keyboard shortcuts flow
    private val _shortcutEvents = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val shortcutEvents = _shortcutEvents.asSharedFlow()

    fun triggerShortcut(action: String) {
        _shortcutEvents.tryEmit(action)
    }

    // Flow of all tasks from local database
    val allTasks: Flow<List<Task>> = repository.allTasks

    val customCategories: StateFlow<List<CategoryEntity>> = repository.allCategories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun addCategory(name: String, iconName: String = "List") {
        viewModelScope.launch {
            if (name.isNotBlank()) {
                repository.insertCategory(CategoryEntity(name = name.trim(), iconName = iconName))
            }
        }
    }

    fun deleteCategory(category: CategoryEntity) {
        viewModelScope.launch {
            repository.deleteCategory(category)
            if (selectedCategory.value == category.name) {
                selectedCategory.value = "All"
            }
        }
    }

    // Filter and Sort states
    val searchQuery = MutableStateFlow("")
    val selectedCategory = MutableStateFlow("All") // "All", "Work", "Personal", "Health", "Shopping", "General"
    val selectedStatus = MutableStateFlow("All")   // "All", "Pending", "Completed"
    val selectedSort = MutableStateFlow("Newest")  // "Newest", "Priority", "Due Date"
    val isArchiveView = MutableStateFlow(false)
    val selectedTag = MutableStateFlow<String?>(null)
    
    // Auto-Archive configuration
    val autoArchiveDays = MutableStateFlow(sharedPrefs.getInt("auto_archive_days", 0)) // 0 means disabled

    // Customizable User Name
    private val _userName = MutableStateFlow(sharedPrefs.getString("user_name", "Achiever") ?: "Achiever")
    val userName: StateFlow<String> = _userName.asStateFlow()

    private val _isEditingName = MutableStateFlow(false)
    val isEditingName: StateFlow<Boolean> = _isEditingName.asStateFlow()

    // Screen/Dialog States
    private val _editingTask = MutableStateFlow<Task?>(null)
    val editingTask: StateFlow<Task?> = _editingTask.asStateFlow()

    // Expose unique tags across active tasks
    val allTags: StateFlow<List<String>> = allTasks.map { tasksList ->
        tasksList.filter { !it.isArchived }
            .flatMap { task ->
                task.tagsString.split(",")
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
            }
            .distinct()
            .sorted()
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    // Expose count of archived tasks
    val archivedCount: StateFlow<Int> = allTasks.map { tasksList ->
        tasksList.count { it.isArchived }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = 0
    )

    // Flow of filtered and sorted tasks
    val tasks: StateFlow<List<Task>> = combine(
        allTasks,
        searchQuery,
        selectedCategory,
        selectedStatus,
        selectedSort,
        isArchiveView,
        selectedTag
    ) { args ->
        @Suppress("UNCHECKED_CAST")
        val tasksList = args[0] as List<Task>
        val query = args[1] as String
        val category = args[2] as String
        val status = args[3] as String
        val sort = args[4] as String
        val isArchive = args[5] as Boolean
        val tagFilter = args[6] as String?

        var result = tasksList

        // 1. Archive status filter
        result = if (isArchive) {
            result.filter { it.isArchived }
        } else {
            result.filter { !it.isArchived }
        }

        // 2. Filter by search query
        if (query.isNotBlank()) {
            result = result.filter {
                it.title.contains(query, ignoreCase = true) ||
                it.description.contains(query, ignoreCase = true)
            }
        }

        // 3. Filter by category
        if (category != "All") {
            result = result.filter { it.category.equals(category, ignoreCase = true) }
        }

        // 4. Filter by completion status
        when (status) {
            "Pending", "Active" -> result = result.filter { !it.isCompleted }
            "Completed" -> result = result.filter { it.isCompleted }
        }

        // 5. Filter by tag
        if (tagFilter != null) {
            result = result.filter { task ->
                val tags = task.tagsString.split(",").map { it.trim().lowercase() }
                tags.contains(tagFilter.lowercase())
            }
        }

        // 6. Sort
        when (sort) {
            "Newest" -> {
                // Uncompleted tasks first (sorted by newest), then completed tasks
                result = result.sortedWith(
                    compareBy<Task> { it.isCompleted }
                        .thenByDescending { it.createdAt }
                )
            }
            "Priority" -> {
                result = result.sortedWith(
                    compareBy<Task> { it.isCompleted }
                        .thenByDescending { getPriorityWeight(it.priority) }
                        .thenByDescending { it.createdAt }
                )
            }
            "Due Date" -> {
                result = result.sortedWith(
                    compareBy<Task> { it.isCompleted }
                        .thenBy { it.dueDate ?: Long.MAX_VALUE }
                        .thenByDescending { it.createdAt }
                )
            }
            "Custom" -> {
                result = result.sortedWith(
                    compareBy<Task> { it.isCompleted }
                        .thenBy { it.position }
                        .thenByDescending { it.createdAt }
                )
            }
        }

        result
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    // Completion Stats
    val taskStats: StateFlow<TaskStats> = allTasks.map { tasksList ->
        val activeTasks = tasksList.filter { !it.isArchived }
        val total = activeTasks.size
        val completed = activeTasks.count { it.isCompleted }
        val pending = total - completed
        val completionRate = if (total > 0) completed.toFloat() / total else 0f
        
        // Calculate category distribution
        val categoryCounts = activeTasks.groupBy { it.category }.mapValues { it.value.size }

        // Streak calculation (simple logic based on completion timestamps in past days)
        val streak = calculateStreak(activeTasks)

        TaskStats(
            total = total,
            completed = completed,
            pending = pending,
            completionRate = completionRate,
            categoryDistribution = categoryCounts,
            streak = streak
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = TaskStats()
    )

    private fun getPriorityWeight(priority: String): Int {
        return when (priority.lowercase()) {
            "high" -> 3
            "medium" -> 2
            "low" -> 1
            else -> 0
        }
    }

    private fun calculateStreak(tasksList: List<Task>): Int {
        // Find tasks completed on successive days
        val completedTimestamps = tasksList
            .filter { it.isCompleted && it.completedAt != null }
            .map { it.completedAt!! }
            .sortedDescending()

        if (completedTimestamps.isEmpty()) return 0

        // A quick and fun approximation of active completion streak
        // Let's count days of completions
        val MS_PER_DAY = 24 * 60 * 60 * 1000L
        val days = completedTimestamps.map { it / MS_PER_DAY }.distinct()
        
        var currentStreak = 0
        val today = System.currentTimeMillis() / MS_PER_DAY

        // If no tasks completed today or yesterday, streak is broken
        if (days.first() < today - 1) return 0

        var expectedDay = days.first()
        for (day in days) {
            if (day == expectedDay) {
                currentStreak++
                expectedDay--
            } else {
                break
            }
        }
        return currentStreak
    }

    // Database operations
    fun addTask(
        title: String,
        description: String,
        priority: String,
        category: String,
        dueDate: Long?,
        isRecurring: Boolean = false,
        recurrencePattern: String = "None",
        recurrenceInterval: Int = 1,
        recurrenceUnit: String = "Days",
        tagsString: String = ""
    ) {
        viewModelScope.launch {
            val tasksList = repository.getAllTasksSync()
            val maxPos = tasksList.maxOfOrNull { it.position } ?: 0
            val task = Task(
                title = title,
                description = description,
                priority = priority,
                category = category,
                dueDate = dueDate,
                isRecurring = isRecurring,
                recurrencePattern = recurrencePattern,
                recurrenceInterval = recurrenceInterval,
                recurrenceUnit = recurrenceUnit,
                tagsString = tagsString,
                position = maxPos + 1
            )
            val rowId = repository.insert(task)
            val insertedTask = task.copy(id = rowId.toInt())
            val user = try { FirebaseAuth.getInstance().currentUser } catch(e: Exception) { null }
            if (user != null) {
                uploadTaskToFirestore(user.uid, insertedTask)
            }
            if (isRecurring) {
                kotlinx.coroutines.delay(100)
                checkAndGenerateRecurringTasks()
            }
        }
    }

    fun reorderTasks(fromIndex: Int, toIndex: Int, currentList: List<Task>) {
        if (fromIndex !in currentList.indices || toIndex !in currentList.indices) return
        val updatedList = currentList.toMutableList()
        val item = updatedList.removeAt(fromIndex)
        updatedList.add(toIndex, item)
        
        viewModelScope.launch {
            val user = try { FirebaseAuth.getInstance().currentUser } catch(e: Exception) { null }
            updatedList.forEachIndexed { index, task ->
                if (task.position != index) {
                    val updatedTask = task.copy(position = index)
                    repository.update(updatedTask)
                    if (user != null) {
                        uploadTaskToFirestore(user.uid, updatedTask)
                    }
                }
            }
        }
    }

    fun updateTask(task: Task) {
        viewModelScope.launch {
            repository.update(task)
            val user = try { FirebaseAuth.getInstance().currentUser } catch(e: Exception) { null }
            if (user != null) {
                uploadTaskToFirestore(user.uid, task)
            }
            if (task.isRecurring && task.recurrenceParentId == null) {
                val tasksList = allTasks.first()
                val uncompletedOccurrences = tasksList.filter { 
                    it.recurrenceParentId == task.id && !it.isCompleted 
                }
                for (occurrence in uncompletedOccurrences) {
                    val updatedOccurrence = occurrence.copy(
                        title = task.title,
                        description = task.description,
                        priority = task.priority,
                        category = task.category
                    )
                    repository.update(updatedOccurrence)
                    if (user != null) {
                        uploadTaskToFirestore(user.uid, updatedOccurrence)
                    }
                }
            }
        }
    }

    fun toggleTaskCompletion(task: Task) {
        viewModelScope.launch {
            val isNowCompleted = !task.isCompleted
            val updated = task.copy(
                isCompleted = isNowCompleted,
                completedAt = if (isNowCompleted) System.currentTimeMillis() else null
            )
            repository.update(updated)
            
            if (isNowCompleted) {
                launch {
                    SoundSynth.playCompletionSound(_completionSound.value)
                }
            }
            
            val user = try { FirebaseAuth.getInstance().currentUser } catch(e: Exception) { null }
            if (user != null) {
                uploadTaskToFirestore(user.uid, updated)
            }
            
            if (isNowCompleted && task.isRecurring) {
                val baseTime = task.dueDate ?: System.currentTimeMillis()
                val nextDueDate = calculateNextDueDate(
                    baseTime,
                    task.recurrencePattern,
                    task.recurrenceInterval,
                    task.recurrenceUnit
                )
                
                val tasksList = repository.getAllTasksSync()
                val nextTruncated = truncateToDay(nextDueDate)
                val duplicateExists = tasksList.any { 
                    (it.recurrenceParentId == (task.recurrenceParentId ?: task.id) || it.id == (task.recurrenceParentId ?: task.id)) && 
                    it.dueDate != null && truncateToDay(it.dueDate) == nextTruncated 
                }
                
                if (!duplicateExists) {
                    val maxPos = tasksList.maxOfOrNull { it.position } ?: 0
                    val nextTask = Task(
                        title = task.title,
                        description = task.description,
                        priority = task.priority,
                        category = task.category,
                        dueDate = nextDueDate,
                        isCompleted = false,
                        isRecurring = true,
                        recurrencePattern = task.recurrencePattern,
                        recurrenceInterval = task.recurrenceInterval,
                        recurrenceUnit = task.recurrenceUnit,
                        recurrenceParentId = task.recurrenceParentId ?: task.id,
                        position = maxPos + 1
                    )
                    val rowId = repository.insert(nextTask)
                    if (user != null) {
                        uploadTaskToFirestore(user.uid, nextTask.copy(id = rowId.toInt()))
                    }
                }
            }
        }
    }

    fun deleteTask(task: Task) {
        viewModelScope.launch {
            repository.delete(task)
            val user = try { FirebaseAuth.getInstance().currentUser } catch(e: Exception) { null }
            if (user != null) {
                deleteTaskFromFirestore(user.uid, task.id)
            }
            if (task.isRecurring && task.recurrenceParentId == null) {
                val tasksList = allTasks.first()
                val occurrences = tasksList.filter { it.recurrenceParentId == task.id }
                for (occurrence in occurrences) {
                    repository.delete(occurrence)
                    if (user != null) {
                        deleteTaskFromFirestore(user.uid, occurrence.id)
                    }
                }
            }
        }
    }

    fun deleteTaskById(id: Int) {
        viewModelScope.launch {
            repository.deleteById(id)
            val user = try { FirebaseAuth.getInstance().currentUser } catch(e: Exception) { null }
            if (user != null) {
                deleteTaskFromFirestore(user.uid, id)
            }
        }
    }

    fun deleteCompletedTasks() {
        viewModelScope.launch {
            repository.deleteCompletedTasks()
        }
    }

    fun exportTasksToJson(onCompleted: (String) -> Unit) {
        viewModelScope.launch {
            try {
                val tasksList = repository.getAllTasksSync()
                val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
                val listType = Types.newParameterizedType(List::class.java, Task::class.java)
                val adapter = moshi.adapter<List<Task>>(listType)
                val json = adapter.toJson(tasksList)
                onCompleted(json)
            } catch (e: Exception) {
                onCompleted("")
            }
        }
    }

    fun importTasksFromJson(json: String, onCompleted: (Boolean) -> Unit) {
        viewModelScope.launch {
            try {
                val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
                val listType = Types.newParameterizedType(List::class.java, Task::class.java)
                val adapter = moshi.adapter<List<Task>>(listType)
                val tasksList = adapter.fromJson(json)
                if (tasksList != null) {
                    for (task in tasksList) {
                        repository.insert(task)
                    }
                    onCompleted(true)
                } else {
                    onCompleted(false)
                }
            } catch (e: Exception) {
                onCompleted(false)
            }
        }
    }

    // Edit UI flow helpers
    fun startEditingTask(task: Task) {
        _editingTask.value = task
    }

    fun stopEditingTask() {
        _editingTask.value = null
    }

    fun saveEditingTask(
        title: String,
        description: String,
        priority: String,
        category: String,
        dueDate: Long?,
        isRecurring: Boolean = false,
        recurrencePattern: String = "None",
        recurrenceInterval: Int = 1,
        recurrenceUnit: String = "Days",
        tagsString: String = ""
    ) {
        val current = _editingTask.value ?: return
        viewModelScope.launch {
            val updated = current.copy(
                title = title,
                description = description,
                priority = priority,
                category = category,
                dueDate = dueDate,
                isRecurring = isRecurring,
                recurrencePattern = recurrencePattern,
                recurrenceInterval = recurrenceInterval,
                recurrenceUnit = recurrenceUnit,
                tagsString = tagsString
            )
            repository.update(updated)
            
            if (current.recurrenceParentId == null && isRecurring) {
                val tasksList = allTasks.first()
                val uncompletedOccurrences = tasksList.filter { 
                    it.recurrenceParentId == current.id && !it.isCompleted 
                }
                for (occurrence in uncompletedOccurrences) {
                    repository.update(
                        occurrence.copy(
                            title = title,
                            description = description,
                            priority = priority,
                            category = category
                        )
                    )
                }
            }
            
            if (isRecurring) {
                kotlinx.coroutines.delay(100)
                checkAndGenerateRecurringTasks()
            }
            
            _editingTask.value = null
        }
    }

    // Recurrence generation helpers
    private fun generateOccurrencesForTask(parentTask: Task, existingTasks: List<Task>): List<Task> {
        val startDueDate = parentTask.dueDate ?: return emptyList()
        if (!parentTask.isRecurring) return emptyList()
        
        val newOccurrences = mutableListOf<Task>()
        // Generate up to 60 days in the future
        val horizon = System.currentTimeMillis() + (60 * 24 * 60 * 60 * 1000L)
        
        val existingDueDates = existingTasks
            .filter { it.recurrenceParentId == parentTask.id || it.id == parentTask.id }
            .mapNotNull { it.dueDate }
            .map { truncateToDay(it) }
            .toSet()
            
        var currentDueDate = startDueDate
        
        while (currentDueDate <= horizon) {
            val truncatedCurrent = truncateToDay(currentDueDate)
            if (!existingDueDates.contains(truncatedCurrent)) {
                val occurrence = Task(
                    title = parentTask.title,
                    description = parentTask.description,
                    priority = parentTask.priority,
                    category = parentTask.category,
                    dueDate = currentDueDate,
                    isCompleted = false,
                    isRecurring = true,
                    recurrencePattern = parentTask.recurrencePattern,
                    recurrenceInterval = parentTask.recurrenceInterval,
                    recurrenceUnit = parentTask.recurrenceUnit,
                    recurrenceParentId = parentTask.id
                )
                newOccurrences.add(occurrence)
            }
            
            val nextDate = calculateNextDueDate(
                currentDueDate,
                parentTask.recurrencePattern,
                parentTask.recurrenceInterval,
                parentTask.recurrenceUnit
            )
            if (nextDate <= currentDueDate) {
                break
            }
            currentDueDate = nextDate
        }
        
        return newOccurrences
    }

    private fun calculateNextDueDate(
        currentDueDate: Long,
        pattern: String,
        interval: Int,
        unit: String
    ): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = currentDueDate }
        when (pattern) {
            "Daily" -> cal.add(Calendar.DAY_OF_YEAR, 1)
            "Weekly" -> cal.add(Calendar.WEEK_OF_YEAR, 1)
            "Monthly" -> cal.add(Calendar.MONTH, 1)
            "Custom" -> {
                when (unit) {
                    "Days" -> cal.add(Calendar.DAY_OF_YEAR, interval)
                    "Weeks" -> cal.add(Calendar.WEEK_OF_YEAR, interval)
                    "Months" -> cal.add(Calendar.MONTH, interval)
                    else -> cal.add(Calendar.DAY_OF_YEAR, interval)
                }
            }
            else -> cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    private fun truncateToDay(timeInMillis: Long): Long {
        val cal = Calendar.getInstance().apply {
            this.timeInMillis = timeInMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    // User name updates
    fun startEditingName() {
        _isEditingName.value = true
    }

    fun saveUserName(newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isNotEmpty()) {
            _userName.value = trimmed
            sharedPrefs.edit().putString("user_name", trimmed).apply()
        }
        _isEditingName.value = false
    }

    // --- Sub-task Helper Structures and Methods ---
    fun toggleSubTask(task: Task, subTaskId: String) {
        viewModelScope.launch {
            val subtasks = parseSubTasks(task.subtasksJson).map {
                if (it.id == subTaskId) it.copy(isCompleted = !it.isCompleted) else it
            }
            val updatedJson = serializeSubTasks(subtasks)
            val updatedTask = task.copy(subtasksJson = updatedJson)
            repository.update(updatedTask)
        }
    }

    fun addSubTask(task: Task, subTaskTitle: String) {
        if (subTaskTitle.trim().isBlank()) return
        viewModelScope.launch {
            val subtasks = parseSubTasks(task.subtasksJson).toMutableList()
            val newId = System.currentTimeMillis().toString()
            subtasks.add(SubTask(newId, subTaskTitle.trim(), false))
            val updatedJson = serializeSubTasks(subtasks)
            val updatedTask = task.copy(subtasksJson = updatedJson)
            repository.update(updatedTask)
        }
    }

    fun deleteSubTask(task: Task, subTaskId: String) {
        viewModelScope.launch {
            val subtasks = parseSubTasks(task.subtasksJson).filter { it.id != subTaskId }
            val updatedJson = serializeSubTasks(subtasks)
            val updatedTask = task.copy(subtasksJson = updatedJson)
            repository.update(updatedTask)
        }
    }

    // --- Bulk Operations ---
    fun bulkToggleComplete(taskIds: Set<Int>, completed: Boolean) {
        viewModelScope.launch {
            val tasksList = repository.getAllTasksSync()
            val targetTasks = tasksList.filter { it.id in taskIds }
            for (task in targetTasks) {
                repository.update(task.copy(
                    isCompleted = completed,
                    completedAt = if (completed) System.currentTimeMillis() else null
                ))
            }
        }
    }

    fun bulkDelete(taskIds: Set<Int>) {
        viewModelScope.launch {
            for (id in taskIds) {
                repository.deleteById(id)
            }
        }
    }

    fun bulkUpdatePriority(taskIds: Set<Int>, priority: String) {
        viewModelScope.launch {
            val tasksList = repository.getAllTasksSync()
            val targetTasks = tasksList.filter { it.id in taskIds }
            for (task in targetTasks) {
                repository.update(task.copy(priority = priority))
            }
        }
    }

    // --- Archive & Auto-Archive ---
    fun toggleTaskArchive(task: Task) {
        viewModelScope.launch {
            repository.update(task.copy(isArchived = !task.isArchived))
        }
    }

    fun setAutoArchiveDays(days: Int) {
        autoArchiveDays.value = days
        sharedPrefs.edit().putInt("auto_archive_days", days).apply()
        checkAndAutoArchiveCompletedTasks()
    }

    fun checkAndAutoArchiveCompletedTasks() {
        val days = autoArchiveDays.value
        if (days <= 0) return
        viewModelScope.launch {
            try {
                val tasksList = repository.getAllTasksSync()
                val now = System.currentTimeMillis()
                val limitMillis = days * 24 * 60 * 60 * 1000L
                val toArchive = tasksList.filter {
                    it.isCompleted && !it.isArchived && it.completedAt != null && (now - it.completedAt) >= limitMillis
                }
                for (task in toArchive) {
                    repository.update(task.copy(isArchived = true))
                }
            } catch (e: java.lang.Exception) {
                e.printStackTrace()
            }
        }
    }

    init {
        checkAndGenerateRecurringTasks()
        checkAndAutoArchiveCompletedTasks()
        initializeFirebase()
    }

    override fun onCleared() {
        super.onCleared()
        try {
            firestoreListener?.remove()
            firestoreListener = null
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}

data class SubTask(
    val id: String,
    val title: String,
    val isCompleted: Boolean
)

private val moshi = Moshi.Builder().addLast(com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory()).build()
private val subTaskType = Types.newParameterizedType(List::class.java, SubTask::class.java)
private val subTaskAdapter = moshi.adapter<List<SubTask>>(subTaskType)

fun parseSubTasks(json: String): List<SubTask> {
    return try {
        subTaskAdapter.fromJson(json) ?: emptyList()
    } catch (e: java.lang.Exception) {
        emptyList()
    }
}

fun serializeSubTasks(list: List<SubTask>): String {
    return try {
        subTaskAdapter.toJson(list) ?: "[]"
    } catch (e: java.lang.Exception) {
        "[]"
    }
}

data class TaskStats(
    val total: Int = 0,
    val completed: Int = 0,
    val pending: Int = 0,
    val completionRate: Float = 0f,
    val categoryDistribution: Map<String, Int> = emptyMap(),
    val streak: Int = 0
)

class TaskViewModelFactory(
    private val repository: TaskRepository,
    private val context: Context
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(TaskViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return TaskViewModel(repository, context) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
