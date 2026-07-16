package com.example.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Task
import com.example.data.CategoryEntity
import com.example.formatDueDate
import com.example.TaskItemCard
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun CalendarScreen(
    tasks: List<Task>,
    onToggleComplete: (Task) -> Unit,
    onDelete: (Task) -> Unit,
    onEdit: (Task) -> Unit,
    modifier: Modifier = Modifier,
    customCategories: List<CategoryEntity> = emptyList()
) {
    var viewMode by remember { mutableStateOf("Monthly") } // "Daily", "Weekly", "Monthly"
    val today = remember { Calendar.getInstance() }
    var selectedDate by remember { mutableStateOf(Calendar.getInstance()) }
    var currentMonth by remember { mutableStateOf(Calendar.getInstance()) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(8.dp))

        // Header: Switch between daily, weekly, monthly calendar views
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val modes = listOf("Daily", "Weekly", "Monthly")
            modes.forEach { mode ->
                val isSelected = viewMode == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primary
                            else Color.Transparent
                        )
                        .clickable { viewMode = mode }
                        .testTag("calendar_view_mode_$mode"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mode,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Render Calendar based on view mode
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentHeight()
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.12f), RoundedCornerShape(24.dp))
                .padding(16.dp)
        ) {
            AnimatedContent(
                targetState = viewMode,
                transitionSpec = {
                    fadeIn(animationSpec = tween(300)) togetherWith fadeOut(animationSpec = tween(300))
                },
                label = "calendar_view_anim"
            ) { mode ->
                when (mode) {
                    "Daily" -> DailyCalendarView(
                        selectedDate = selectedDate,
                        onDateSelected = { selectedDate = it }
                    )
                    "Weekly" -> WeeklyCalendarView(
                        selectedDate = selectedDate,
                        tasks = tasks,
                        onDateSelected = { selectedDate = it }
                    )
                    "Monthly" -> MonthlyCalendarView(
                        currentMonth = currentMonth,
                        selectedDate = selectedDate,
                        tasks = tasks,
                        onMonthChanged = { currentMonth = it },
                        onDateSelected = { 
                            selectedDate = it
                            currentMonth = it.clone() as Calendar
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Selected Date Details & Tasks
        val sdfLong = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault())
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = if (isSameDay(selectedDate, today)) "Today's Schedule" else "Scheduled Tasks",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = sdfLong.format(selectedDate.time),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }

            // Task count indicator
            val tasksOnDay = tasks.filter { it.dueDate != null && isSameDay(it.dueDate!!, selectedDate) }
            val completedCount = tasksOnDay.count { it.isCompleted }
            if (tasksOnDay.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                ) {
                    Text(
                        text = "$completedCount/${tasksOnDay.size} Done",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Schedule Task List
        val filteredTasks = tasks.filter { it.dueDate != null && isSameDay(it.dueDate!!, selectedDate) }
        
        if (filteredTasks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(vertical = 32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Inbox,
                        contentDescription = "No tasks",
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f),
                        modifier = Modifier.size(72.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "No tasks due on this day",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Enjoy the mental clarity, or schedule a new task.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(filteredTasks, key = { it.id }) { task ->
                    TaskItemCard(
                        task = task,
                        onToggleComplete = { onToggleComplete(task) },
                        onDelete = { onDelete(task) },
                        onEdit = { onEdit(task) },
                        customCategories = customCategories
                    )
                }
            }
        }
    }
}

@Composable
fun MonthlyCalendarView(
    currentMonth: Calendar,
    selectedDate: Calendar,
    tasks: List<Task>,
    onMonthChanged: (Calendar) -> Unit,
    onDateSelected: (Calendar) -> Unit
) {
    val monthYearFormat = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
    
    // Compute days in month grid
    val daysInMonth = remember(currentMonth) {
        val temp = currentMonth.clone() as Calendar
        temp.set(Calendar.DAY_OF_MONTH, 1)
        val firstDayOfWeek = temp.get(Calendar.DAY_OF_WEEK)
        val maxDays = temp.getActualMaximum(Calendar.DAY_OF_MONTH)
        
        // Sunday is 1, Monday is 2, etc.
        // If we want Monday as first day of week:
        // val offset = if (firstDayOfWeek == Calendar.SUNDAY) 6 else firstDayOfWeek - 2
        // Let's use Sunday as first day of week for simple standard:
        val prefix = firstDayOfWeek - 1
        
        val list = mutableListOf<Calendar?>()
        for (i in 0 until prefix) {
            list.add(null)
        }
        for (i in 1..maxDays) {
            val day = temp.clone() as Calendar
            day.set(Calendar.DAY_OF_MONTH, i)
            list.add(day)
        }
        list
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        // Month Selector Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    val prev = currentMonth.clone() as Calendar
                    prev.add(Calendar.MONTH, -1)
                    onMonthChanged(prev)
                }
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Previous Month",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            Text(
                text = monthYearFormat.format(currentMonth.time),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            IconButton(
                onClick = {
                    val next = currentMonth.clone() as Calendar
                    next.add(Calendar.MONTH, 1)
                    onMonthChanged(next)
                }
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "Next Month",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Weekday names
        val weekdayAbbreviations = listOf("S", "M", "T", "W", "T", "F", "S")
        Row(modifier = Modifier.fillMaxWidth()) {
            weekdayAbbreviations.forEach { day ->
                Text(
                    text = day,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Calendar Grid
        val chunkedDays = daysInMonth.chunked(7)
        chunkedDays.forEach { week ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                week.forEach { dayCal ->
                    if (dayCal == null) {
                        Spacer(modifier = Modifier.weight(1f))
                    } else {
                        val isSelected = isSameDay(dayCal, selectedDate)
                        val isToday = isSameDay(dayCal, Calendar.getInstance())
                        
                        // Tasks on this day
                        val dayTasks = tasks.filter { it.dueDate != null && isSameDay(it.dueDate!!, dayCal) }
                        
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primary
                                    else Color.Transparent
                                )
                                .clickable { onDateSelected(dayCal) }
                                .testTag("calendar_day_${dayCal.get(Calendar.DAY_OF_MONTH)}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Text(
                                    text = dayCal.get(Calendar.DAY_OF_MONTH).toString(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium,
                                    color = when {
                                        isSelected -> MaterialTheme.colorScheme.onPrimary
                                        isToday -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                
                                // Beautiful dots for tasks
                                if (dayTasks.isNotEmpty()) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(top = 1.dp)
                                    ) {
                                        val high = dayTasks.any { it.priority.equals("high", ignoreCase = true) }
                                        val med = dayTasks.any { it.priority.equals("medium", ignoreCase = true) }
                                        val low = dayTasks.any { it.priority.equals("low", ignoreCase = true) }
                                        
                                        if (high) {
                                            Box(modifier = Modifier.size(4.dp).clip(CircleShape).background(PriorityHigh))
                                        }
                                        if (med) {
                                            Box(modifier = Modifier.size(4.dp).clip(CircleShape).background(PriorityMedium))
                                        }
                                        if (low) {
                                            Box(modifier = Modifier.size(4.dp).clip(CircleShape).background(PriorityLow))
                                        }
                                        if (!high && !med && !low) {
                                            Box(modifier = Modifier.size(4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                                        }
                                    }
                                } else {
                                    Spacer(modifier = Modifier.height(5.dp))
                                }
                            }
                            
                            if (isToday && !isSelected) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), CircleShape)
                                )
                            }
                        }
                    }
                }
                
                // If the last week has fewer than 7 days, fill the row
                if (week.size < 7) {
                    repeat(7 - week.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
fun WeeklyCalendarView(
    selectedDate: Calendar,
    tasks: List<Task>,
    onDateSelected: (Calendar) -> Unit
) {
    val weekFormat = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
    
    // Find the 7 days of the selected date's week
    val weekDays = remember(selectedDate) {
        val temp = selectedDate.clone() as Calendar
        val dayOfWeek = temp.get(Calendar.DAY_OF_WEEK)
        temp.add(Calendar.DAY_OF_YEAR, -(dayOfWeek - 1))
        
        List(7) {
            val day = temp.clone() as Calendar
            temp.add(Calendar.DAY_OF_YEAR, 1)
            day
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    val prev = selectedDate.clone() as Calendar
                    prev.add(Calendar.DAY_OF_YEAR, -7)
                    onDateSelected(prev)
                }
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Previous Week",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            Text(
                text = weekFormat.format(selectedDate.time),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            IconButton(
                onClick = {
                    val next = selectedDate.clone() as Calendar
                    next.add(Calendar.DAY_OF_YEAR, 7)
                    onDateSelected(next)
                }
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "Next Week",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 7 columns for the week days
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val shortDayNames = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
            weekDays.forEachIndexed { index, dayCal ->
                val isSelected = isSameDay(dayCal, selectedDate)
                val isToday = isSameDay(dayCal, Calendar.getInstance())
                val dayTasks = tasks.filter { it.dueDate != null && isSameDay(it.dueDate!!, dayCal) }
                
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                        )
                        .border(
                            width = 1.dp,
                            color = if (isToday && !isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                            shape = RoundedCornerShape(16.dp)
                        )
                        .clickable { onDateSelected(dayCal) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = shortDayNames[index],
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = dayCal.get(Calendar.DAY_OF_MONTH).toString(),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                        )
                        
                        // Indicators
                        if (dayTasks.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val hasHigh = dayTasks.any { it.priority.equals("high", ignoreCase = true) }
                                Box(
                                    modifier = Modifier
                                        .size(4.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isSelected) Color.White 
                                            else if (hasHigh) PriorityHigh 
                                            else PriorityMedium
                                        )
                                )
                            }
                        } else {
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DailyCalendarView(
    selectedDate: Calendar,
    onDateSelected: (Calendar) -> Unit
) {
    val dayFormat = SimpleDateFormat("EEEE", Locale.getDefault())
    val monthFormat = SimpleDateFormat("MMMM d, yyyy", Locale.getDefault())
    
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    val prev = selectedDate.clone() as Calendar
                    prev.add(Calendar.DAY_OF_YEAR, -1)
                    onDateSelected(prev)
                }
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Previous Day"
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = dayFormat.format(selectedDate.time),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = monthFormat.format(selectedDate.time),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                )
            }

            IconButton(
                onClick = {
                    val next = selectedDate.clone() as Calendar
                    next.add(Calendar.DAY_OF_YEAR, 1)
                    onDateSelected(next)
                }
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "Next Day"
                )
            }
        }
        
        Spacer(modifier = Modifier.height(16.dp))
        
        // Let's add a neat Zen-like mini checklist indicator
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.FilterVintage,
                contentDescription = "Zen Flower",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Each day is a fresh canvas. Focus with intent.",
                style = MaterialTheme.typography.bodySmall,
                fontStyle = FontStyle.Italic,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

private fun isSameDay(cal1: Calendar, cal2: Calendar): Boolean {
    return cal1.get(Calendar.YEAR) == cal2.get(Calendar.YEAR) &&
           cal1.get(Calendar.DAY_OF_YEAR) == cal2.get(Calendar.DAY_OF_YEAR)
}

private fun isSameDay(timeInMillis: Long, cal: Calendar): Boolean {
    val temp = Calendar.getInstance().apply { this.timeInMillis = timeInMillis }
    return isSameDay(temp, cal)
}
