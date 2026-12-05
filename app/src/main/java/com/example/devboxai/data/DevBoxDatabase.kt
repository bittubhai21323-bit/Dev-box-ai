package com.example.devboxai.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ChatMessage::class, JournalEntry::class, Reminder::class,
        Routine::class, DailyTask::class,
        BlockedApp::class, SecurityLog::class, ProcessSnapshot::class
    ],
    version = 2,
    exportSchema = false
)
abstract class DevBoxDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun journalDao(): JournalDao
    abstract fun reminderDao(): ReminderDao
    abstract fun routineDao(): RoutineDao
    abstract fun taskDao(): TaskDao
    abstract fun blockedAppDao(): BlockedAppDao
    abstract fun securityLogDao(): SecurityLogDao
    abstract fun processSnapshotDao(): ProcessSnapshotDao

    companion object {
        // Bug fix (audit 2026-12-05): pehle sirf fallbackToDestructiveMigration()
        // tha — schema badalte hi Boss ki saari saved chat/journal/tasks ud
        // jaate the. v1 -> v2 me security tables (BlockedApp, SecurityLog,
        // ProcessSnapshot) aaye the; unhe IF NOT EXISTS se bana do taaki
        // purana data bache. Agar v1 schema isse alag nikla to Room validation
        // fail par destructive fallback ab bhi safety-net ki tarah maujud hai.
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `BlockedApp` (" +
                        "`packageName` TEXT NOT NULL, `appLabel` TEXT NOT NULL, " +
                        "`reason` TEXT NOT NULL, `blockedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`packageName`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `SecurityLog` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`event` TEXT NOT NULL, `packageName` TEXT, " +
                        "`details` TEXT NOT NULL, `severity` TEXT NOT NULL, " +
                        "`timestamp` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `ProcessSnapshot` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`processName` TEXT NOT NULL, `pid` INTEGER NOT NULL, " +
                        "`cpuPercent` REAL NOT NULL, `memoryMb` REAL NOT NULL, " +
                        "`timestamp` INTEGER NOT NULL)"
                )
            }
        }

        @Volatile private var INSTANCE: DevBoxDatabase? = null
        fun get(context: Context): DevBoxDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext, DevBoxDatabase::class.java, "devbox.db"
                ).addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration().build().also { INSTANCE = it }
            }
    }
}
