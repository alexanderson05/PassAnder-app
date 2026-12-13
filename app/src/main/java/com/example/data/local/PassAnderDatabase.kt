package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.domain.model.SyncStatus

class VaultTypeConverters {
    @TypeConverter
    fun fromSyncStatus(status: SyncStatus): String = status.name

    @TypeConverter
    fun toSyncStatus(value: String): SyncStatus =
        runCatching { SyncStatus.valueOf(value) }.getOrDefault(SyncStatus.SYNCED)
}

@Database(
    entities = [
        EncryptedVaultEntryEntity::class,
        VaultKeyMetadataEntity::class,
        DeviceCacheEntity::class,
        SecurityEventEntity::class,
        SupportTicketEntity::class
    ],
    version = 4,
    exportSchema = false
)
@TypeConverters(VaultTypeConverters::class)
abstract class PassAnderDatabase : RoomDatabase() {
    abstract fun vaultDao(): VaultDao

    companion object {
        @Volatile
        private var INSTANCE: PassAnderDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE encrypted_vault_entries ADD COLUMN syncedVersion INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE vault_key_metadata ADD COLUMN pendingCloudUpload INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE vault_key_metadata ADD COLUMN cloudKeyVersion INTEGER NOT NULL DEFAULT 1"
                )
                db.execSQL(
                    """
                    UPDATE encrypted_vault_entries
                    SET syncedVersion = CASE
                        WHEN syncStatus = 'SYNCED' THEN version
                        WHEN version > 0 THEN version - 1
                        ELSE 0
                    END
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE security_events ADD COLUMN deviceName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE security_events ADD COLUMN isRead INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE security_events ADD COLUMN highPriority INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE security_events ADD COLUMN isRemote INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE security_events ADD COLUMN serverReported INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE security_events ADD COLUMN readReceiptPending INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE security_events ADD COLUMN notificationHandled INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        fun getInstance(context: Context): PassAnderDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PassAnderDatabase::class.java,
                    "passander_encrypted_vault.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .addMigrations(MIGRATION_2_3)
                    .addMigrations(MIGRATION_3_4)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
