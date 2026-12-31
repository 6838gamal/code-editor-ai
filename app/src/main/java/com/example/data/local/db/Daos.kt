package com.example.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getLatest(): ConversationEntity?

    @Query("SELECT * FROM conversations WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ConversationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ConversationEntity): Long

    @Query("UPDATE conversations SET title = :title, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateTitle(id: Long, title: String, updatedAt: Long)

    @Query("UPDATE conversations SET updatedAt = :updatedAt, projectUri = :projectUri WHERE id = :id")
    suspend fun touch(id: Long, updatedAt: Long, projectUri: String?)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC, id ASC")
    fun observeForConversation(conversationId: Long): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt DESC, id DESC LIMIT :limit")
    suspend fun getRecent(conversationId: Long, limit: Int): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: MessageEntity): Long

    @Update
    suspend fun update(entity: MessageEntity)

    @Query("UPDATE messages SET content = :content, isError = :isError WHERE id = :id")
    suspend fun updateContent(id: Long, content: String, isError: Boolean)

    @Query("DELETE FROM messages WHERE conversationId = :conversationId")
    suspend fun clearConversation(conversationId: Long)
}

@Dao
interface PendingEditDao {
    @Query("SELECT * FROM pending_edits WHERE conversationId = :conversationId ORDER BY createdAt DESC, id DESC")
    fun observeForConversation(conversationId: Long): Flow<List<PendingEditEntity>>

    @Query("SELECT * FROM pending_edits WHERE status = 'pending' ORDER BY createdAt DESC")
    fun observeAllPending(): Flow<List<PendingEditEntity>>

    @Query("SELECT * FROM pending_edits WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<PendingEditEntity?>

    @Query("SELECT * FROM pending_edits WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): PendingEditEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: PendingEditEntity): Long

    @Query("UPDATE pending_edits SET status = :status, errorMessage = :errorMessage WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String, errorMessage: String?)

    @Query("UPDATE pending_edits SET proposedContent = :content WHERE id = :id")
    suspend fun updateProposedContent(id: Long, content: String)
}
