package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

@Entity(tableName = "memories")
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val category: String,
    val content: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val role: String, // "user" or "assistant"
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "activity_logs")
data class ActivityLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val detail: String,
    val category: String, // "Navigation", "Music", "App", "Call", "Message", "Vision", "Memory", "UI", "Expense", "Macro"
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "task_records")
data class TaskRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val commandText: String,
    val summary: String,
    val status: String, // "PENDING", "COMPLETED", "FAILED"
    val resultDetail: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "expenses")
data class ExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val merchant: String,
    val amount: Double,
    val currency: String = "INR",
    val category: String,
    val note: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memories ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories ORDER BY createdAt DESC")
    suspend fun getAllOnce(): List<MemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: MemoryEntity): Long

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC LIMIT 120")
    fun observeMessages(): Flow<List<ChatMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(msg: ChatMessageEntity): Long

    @Query("DELETE FROM chat_messages")
    suspend fun clearAll()
}

@Dao
interface ActivityLogDao {
    @Query("SELECT * FROM activity_logs ORDER BY timestamp DESC LIMIT 100")
    fun observeLogs(): Flow<List<ActivityLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: ActivityLogEntity): Long

    @Query("DELETE FROM activity_logs")
    suspend fun clearAll()
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM task_records ORDER BY updatedAt DESC LIMIT 150")
    fun observeAll(): Flow<List<TaskRecordEntity>>

    @Query("SELECT * FROM task_records ORDER BY updatedAt DESC LIMIT 150")
    suspend fun getAllOnce(): List<TaskRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: TaskRecordEntity): Long

    @Query("UPDATE task_records SET status = :status, resultDetail = :resultDetail, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String, resultDetail: String, updatedAt: Long)

    @Query("DELETE FROM task_records WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM task_records")
    suspend fun clearAll()
}

@Dao
interface ExpenseDao {
    @Query("SELECT * FROM expenses ORDER BY timestamp DESC LIMIT 200")
    fun observeAll(): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses ORDER BY timestamp DESC LIMIT 200")
    suspend fun getAllOnce(): List<ExpenseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: ExpenseEntity): Long

    @Query("DELETE FROM expenses WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM expenses")
    suspend fun clearAll()
}

@Database(
    entities = [
        MemoryEntity::class,
        ChatMessageEntity::class,
        ActivityLogEntity::class,
        TaskRecordEntity::class,
        ExpenseEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class MaxDatabase : RoomDatabase() {
    abstract fun memoryDao(): MemoryDao
    abstract fun chatDao(): ChatDao
    abstract fun activityLogDao(): ActivityLogDao
    abstract fun taskDao(): TaskDao
    abstract fun expenseDao(): ExpenseDao

    companion object {
        @Volatile
        private var INSTANCE: MaxDatabase? = null

        fun getInstance(context: Context): MaxDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MaxDatabase::class.java,
                    "max_assistant_db"
                )
                    .fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

object MaxRepository {
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun observeMemories(context: Context): Flow<List<MemoryEntity>> =
        MaxDatabase.getInstance(context).memoryDao().observeAll()

    fun observeChatMessages(context: Context): Flow<List<ChatMessageEntity>> =
        MaxDatabase.getInstance(context).chatDao().observeMessages()

    fun observeActivityLogs(context: Context): Flow<List<ActivityLogEntity>> =
        MaxDatabase.getInstance(context).activityLogDao().observeLogs()

    fun observeTasks(context: Context): Flow<List<TaskRecordEntity>> =
        MaxDatabase.getInstance(context).taskDao().observeAll()

    fun observeExpenses(context: Context): Flow<List<ExpenseEntity>> =
        MaxDatabase.getInstance(context).expenseDao().observeAll()

    suspend fun getMemoriesSnapshot(context: Context): List<MemoryEntity> =
        MaxDatabase.getInstance(context).memoryDao().getAllOnce()

    suspend fun getTasksSnapshot(context: Context): List<TaskRecordEntity> =
        MaxDatabase.getInstance(context).taskDao().getAllOnce()

    suspend fun getExpensesSnapshot(context: Context): List<ExpenseEntity> =
        MaxDatabase.getInstance(context).expenseDao().getAllOnce()

    fun saveMemoryAsync(context: Context, category: String, content: String) {
        val cleaned = content.trim()
        if (cleaned.isEmpty()) return
        ioScope.launch {
            val id = MaxDatabase.getInstance(context).memoryDao().insert(
                MemoryEntity(category = category.ifBlank { "General" }, content = cleaned)
            )
            MaxDatabase.getInstance(context).activityLogDao().insert(
                ActivityLogEntity(
                    title = "Memory Saved",
                    detail = cleaned,
                    category = "Memory"
                )
            )
            CloudSyncRepository.pushMemoryIfSignedIn(context, id, category.ifBlank { "General" }, cleaned)
        }
    }

    fun deleteMemoryAsync(context: Context, id: Long) {
        ioScope.launch {
            MaxDatabase.getInstance(context).memoryDao().deleteById(id)
        }
    }

    suspend fun recordTaskSync(
        context: Context,
        commandText: String,
        summary: String,
        status: String,
        resultDetail: String = ""
    ): Long {
        val now = System.currentTimeMillis()
        val entry = TaskRecordEntity(
            commandText = commandText.trim().take(900),
            summary = summary.trim().take(480).ifBlank { commandText.trim().take(120) },
            status = status,
            resultDetail = resultDetail.trim().take(1800),
            createdAt = now,
            updatedAt = now
        )
        val id = MaxDatabase.getInstance(context).taskDao().insert(entry)
        CloudSyncRepository.pushTaskIfSignedIn(context, entry.copy(id = id))
        return id
    }

    fun recordTaskAsync(
        context: Context,
        commandText: String,
        summary: String,
        status: String,
        resultDetail: String = ""
    ) {
        if (commandText.isBlank()) return
        ioScope.launch {
            recordTaskSync(context, commandText, summary, status, resultDetail)
        }
    }

    fun updateTaskStatusAsync(context: Context, id: Long, status: String, resultDetail: String) {
        ioScope.launch {
            val now = System.currentTimeMillis()
            MaxDatabase.getInstance(context).taskDao().updateStatus(id, status, resultDetail.take(1800), now)
            val updated = MaxDatabase.getInstance(context).taskDao().getAllOnce().firstOrNull { it.id == id }
            if (updated != null) {
                CloudSyncRepository.pushTaskIfSignedIn(context, updated)
            }
        }
    }

    fun deleteTaskAsync(context: Context, id: Long) {
        ioScope.launch {
            MaxDatabase.getInstance(context).taskDao().deleteById(id)
        }
    }

    fun clearTasksAsync(context: Context) {
        ioScope.launch {
            MaxDatabase.getInstance(context).taskDao().clearAll()
        }
    }

    fun addExpenseAsync(
        context: Context,
        merchant: String,
        amount: Double,
        category: String,
        note: String = "",
        currency: String = "INR"
    ) {
        if (amount < 0.0 || merchant.isBlank()) return
        ioScope.launch {
            val entry = ExpenseEntity(
                merchant = merchant.trim().take(180),
                amount = amount,
                currency = currency.ifBlank { "INR" },
                category = category.ifBlank { "General" },
                note = note.trim().take(800)
            )
            val id = MaxDatabase.getInstance(context).expenseDao().insert(entry)
            MaxDatabase.getInstance(context).activityLogDao().insert(
                ActivityLogEntity(
                    title = "Expense Logged (Rs.${amount.toInt()})",
                    detail = "$merchant • $category",
                    category = "Expense"
                )
            )
            CloudSyncRepository.pushExpenseIfSignedIn(context, entry.copy(id = id))
        }
    }

    fun deleteExpenseAsync(context: Context, id: Long) {
        ioScope.launch {
            MaxDatabase.getInstance(context).expenseDao().deleteById(id)
        }
    }

    fun logChatAsync(context: Context, role: String, text: String) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return
        ioScope.launch {
            MaxDatabase.getInstance(context).chatDao().insert(
                ChatMessageEntity(role = role, text = cleaned)
            )
        }
    }

    fun clearChatAsync(context: Context) {
        ioScope.launch {
            MaxDatabase.getInstance(context).chatDao().clearAll()
        }
    }

    fun logActivityAsync(context: Context, title: String, detail: String, category: String) {
        ioScope.launch {
            MaxDatabase.getInstance(context).activityLogDao().insert(
                ActivityLogEntity(title = title, detail = detail, category = category)
            )
        }
    }

    fun clearActivityLogsAsync(context: Context) {
        ioScope.launch {
            MaxDatabase.getInstance(context).activityLogDao().clearAll()
        }
    }
}
