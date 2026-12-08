package com.jochris.lunbooster.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        GameProfileEntity::class,
        QuickChatAppEntity::class,
        BoostSessionLogEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class LunBoosterDatabase : RoomDatabase() {
    abstract fun gameProfileDao(): GameProfileDao
    abstract fun quickChatAppDao(): QuickChatAppDao
    abstract fun boostSessionLogDao(): BoostSessionLogDao

    companion object {
        @Volatile
        private var instance: LunBoosterDatabase? = null

        fun getInstance(context: Context): LunBoosterDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    LunBoosterDatabase::class.java,
                    "lunbooster.db"
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}

