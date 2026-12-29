package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [OfflineMmQrConfirmationEntity::class],
    version = 1,
    exportSchema = false
)
abstract class MyPosLocalDatabase : RoomDatabase() {
    abstract fun offlineMmQrConfirmationDao(): OfflineMmQrConfirmationDao

    companion object {
        const val DATABASE_NAME = "mypos_offline_sync.db"

        @Volatile
        private var INSTANCE: MyPosLocalDatabase? = null

        fun getInstance(context: Context): MyPosLocalDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MyPosLocalDatabase::class.java,
                    DATABASE_NAME
                )
                    .fallbackToDestructiveMigration(dropAllTables = false)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
