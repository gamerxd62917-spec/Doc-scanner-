package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.model.DocumentEntity
import com.example.data.model.OperationHistoryEntity

@Database(
    entities = [DocumentEntity::class, OperationHistoryEntity::class],
    version = 1,
    exportSchema = false
)
abstract class DocuScanDatabase : RoomDatabase() {
    abstract fun dao(): DocuScanDao

    companion object {
        @Volatile
        private var INSTANCE: DocuScanDatabase? = null

        fun getInstance(context: Context): DocuScanDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DocuScanDatabase::class.java,
                    "docuscan_toolkit.db"
                )
                    .fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
