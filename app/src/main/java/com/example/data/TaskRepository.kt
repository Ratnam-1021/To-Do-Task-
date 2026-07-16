package com.example.data

import kotlinx.coroutines.flow.Flow

class TaskRepository(private val taskDao: TaskDao) {
    val allTasks: Flow<List<Task>> = taskDao.getAllTasks()
    val allCategories: Flow<List<CategoryEntity>> = taskDao.getAllCategories()

    suspend fun getAllTasksSync(): List<Task> {
        return taskDao.getAllTasksSync()
    }

    suspend fun insert(task: Task): Long {
        return taskDao.insertTask(task)
    }

    suspend fun update(task: Task) {
        taskDao.updateTask(task)
    }

    suspend fun delete(task: Task) {
        taskDao.deleteTask(task)
    }

    suspend fun deleteById(id: Int) {
        taskDao.deleteTaskById(id)
    }

    suspend fun deleteCompletedTasks() {
        taskDao.deleteCompletedTasks()
    }

    suspend fun insertCategory(category: CategoryEntity) {
        taskDao.insertCategory(category)
    }

    suspend fun deleteCategory(category: CategoryEntity) {
        taskDao.deleteCategory(category)
    }
}
