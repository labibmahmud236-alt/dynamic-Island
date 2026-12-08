package com.island.dynamic.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TodoDao {
    @Query("SELECT * FROM todo_projects ORDER BY id ASC")
    fun observeProjects(): Flow<List<TodoProjectEntity>>

    @Query("SELECT COUNT(*) FROM todo_projects")
    suspend fun projectCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProject(project: TodoProjectEntity): Long

    @Query("SELECT * FROM todo_tasks WHERE projectId = :projectId ORDER BY completed ASC, createdAtMs DESC")
    fun observeTasksForProject(projectId: Long): Flow<List<TodoTaskEntity>>

    @Query("SELECT * FROM todo_tasks ORDER BY completed ASC, createdAtMs DESC")
    fun observeAllTasks(): Flow<List<TodoTaskEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: TodoTaskEntity): Long

    @Query("UPDATE todo_tasks SET completed = :completed WHERE id = :taskId")
    suspend fun setTaskCompleted(taskId: Long, completed: Boolean)

    @Query("DELETE FROM todo_tasks WHERE id = :taskId")
    suspend fun deleteTask(taskId: Long)
}

@Dao
interface NoteDao {
    @Query("SELECT * FROM quick_notes ORDER BY pinned DESC, updatedAtMs DESC")
    fun observeAll(): Flow<List<NoteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(note: NoteEntity): Long

    @Query("DELETE FROM quick_notes WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface ClipboardDao {
    @Query("SELECT * FROM clipboard_entries ORDER BY pinned DESC, createdAtMs DESC LIMIT 120")
    fun observeAll(): Flow<List<ClipboardEntryEntity>>

    @Query("SELECT * FROM clipboard_entries ORDER BY createdAtMs DESC LIMIT 1")
    suspend fun latest(): ClipboardEntryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: ClipboardEntryEntity): Long

    @Query("UPDATE clipboard_entries SET pinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: Long, pinned: Boolean)

    @Query("DELETE FROM clipboard_entries WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM clipboard_entries WHERE pinned = 0")
    suspend fun clearUnpinned()
}

@Dao
interface HabitDao {
    @Query("SELECT * FROM habits ORDER BY id ASC")
    fun observeAll(): Flow<List<HabitEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(habit: HabitEntity): Long

    @Query("DELETE FROM habits WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface AiChatDao {
    @Query("SELECT * FROM ai_chat_history ORDER BY timestampMs ASC LIMIT 120")
    fun observeChat(): Flow<List<ChatHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(msg: ChatHistoryEntity): Long

    @Query("DELETE FROM ai_chat_history")
    suspend fun clearChat()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUsage(usage: AiUsageLogEntity)

    @Query("SELECT * FROM ai_usage_log WHERE timestampMs >= :sinceMs")
    fun observeUsageSince(sinceMs: Long): Flow<List<AiUsageLogEntity>>
}

@Dao
interface AgentDao {
    @Query("SELECT * FROM agent_endpoints ORDER BY id ASC")
    fun observeAll(): Flow<List<AgentEndpointEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(agent: AgentEndpointEntity): Long

    @Query("DELETE FROM agent_endpoints WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface ShelfDao {
    @Query("SELECT * FROM shelf_items ORDER BY addedAtMs DESC")
    fun observeAll(): Flow<List<ShelfEntryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: ShelfEntryEntity)

    @Query("DELETE FROM shelf_items WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM shelf_items")
    suspend fun clearAll()
}
