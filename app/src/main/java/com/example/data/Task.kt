package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "tasks")
data class Task(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val title: String,
    val description: String = "",
    val isCompleted: Boolean = false,
    val priority: String = "Medium", // "Low", "Medium", "High"
    val category: String = "General", // "Work", "Personal", "Health", "Shopping", "General"
    val dueDate: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    
    // Recurrence fields
    val isRecurring: Boolean = false,
    val recurrencePattern: String = "None", // "None", "Daily", "Weekly", "Monthly", "Custom"
    val recurrenceInterval: Int = 1,
    val recurrenceUnit: String = "Days", // "Days", "Weeks", "Months"
    val recurrenceParentId: Int? = null,
    val position: Int = 0,
    
    // Custom feature fields
    val isArchived: Boolean = false,
    val subtasksJson: String = "[]",
    val tagsString: String = ""
)
