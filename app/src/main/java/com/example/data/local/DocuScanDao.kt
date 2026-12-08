package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.DocumentEntity
import com.example.data.model.OperationHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DocuScanDao {
    @Query("SELECT * FROM documents ORDER BY modifiedAt DESC")
    fun getAllDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT COUNT(*) FROM documents")
    suspend fun getDocumentCount(): Int

    @Query("SELECT * FROM documents WHERE id = :id LIMIT 1")
    suspend fun getDocumentById(id: Long): DocumentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDocument(document: DocumentEntity): Long

    @Update
    suspend fun updateDocument(document: DocumentEntity)

    @Query("UPDATE documents SET fileName = :newName, modifiedAt = :modifiedAt WHERE id = :id")
    suspend fun renameDocument(id: Long, newName: String, modifiedAt: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET isStarred = :starred, modifiedAt = :modifiedAt WHERE id = :id")
    suspend fun setStarred(id: Long, starred: Boolean, modifiedAt: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET folderName = :folderName, modifiedAt = :modifiedAt WHERE id = :id")
    suspend fun moveDocumentToFolder(id: Long, folderName: String, modifiedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun deleteDocumentById(id: Long)

    @Query("SELECT * FROM operation_history ORDER BY timestamp DESC")
    fun getAllHistory(): Flow<List<OperationHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entry: OperationHistoryEntity): Long

    @Query("DELETE FROM operation_history WHERE id = :id")
    suspend fun deleteHistoryById(id: Long)

    @Query("DELETE FROM operation_history")
    suspend fun clearAllHistory()
}
