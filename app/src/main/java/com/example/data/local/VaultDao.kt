package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.domain.model.SyncStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface VaultDao {

    @Query("SELECT * FROM encrypted_vault_entries WHERE userId = :userId AND deleted = 0 ORDER BY updatedAt DESC")
    fun observeActiveEntries(userId: String): Flow<List<EncryptedVaultEntryEntity>>

    @Query("SELECT * FROM encrypted_vault_entries WHERE userId = :userId")
    suspend fun getAllEntriesForUser(userId: String): List<EncryptedVaultEntryEntity>

    @Query("SELECT * FROM encrypted_vault_entries WHERE userId = :userId AND syncStatus IN (:statuses)")
    suspend fun getEntriesBySyncStatus(userId: String, statuses: List<SyncStatus>): List<EncryptedVaultEntryEntity>

    @Query("SELECT * FROM encrypted_vault_entries WHERE id = :entryId AND userId = :userId LIMIT 1")
    suspend fun getEntryById(userId: String, entryId: String): EncryptedVaultEntryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEntry(entity: EncryptedVaultEntryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEntries(entities: List<EncryptedVaultEntryEntity>)

    @Query("DELETE FROM encrypted_vault_entries WHERE userId = :userId")
    suspend fun clearEntriesForUser(userId: String)

    @Query("DELETE FROM encrypted_vault_entries WHERE userId = :userId AND deleted = 1 AND syncStatus = :syncedStatus")
    suspend fun purgeSyncedTombstones(
        userId: String,
        syncedStatus: SyncStatus = SyncStatus.SYNCED
    ): Int

    // Vault Key Metadata
    @Query("SELECT * FROM vault_key_metadata WHERE userId = :userId LIMIT 1")
    suspend fun getVaultKeyMetadata(userId: String): VaultKeyMetadataEntity?

    @Query("SELECT * FROM vault_key_metadata WHERE userId = :userId LIMIT 1")
    fun observeVaultKeyMetadata(userId: String): Flow<VaultKeyMetadataEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVaultKeyMetadata(metadata: VaultKeyMetadataEntity)

    @Query("UPDATE vault_key_metadata SET biometricCiphertextBase64 = NULL, biometricIvBase64 = NULL, biometricAad = NULL WHERE userId = :userId")
    suspend fun clearBiometricBlob(userId: String)

    // Devices
    @Query("SELECT * FROM cached_devices WHERE userId = :userId ORDER BY isCurrentDevice DESC, createdAt DESC")
    fun observeDevices(userId: String): Flow<List<DeviceCacheEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDevices(devices: List<DeviceCacheEntity>)

    @Query("UPDATE cached_devices SET isAuthorized = 0, isRevoked = 1, remoteLockRequired = 1 WHERE userId = :userId AND id = :deviceId")
    suspend fun markDeviceRevoked(userId: String, deviceId: String)

    @Query("DELETE FROM cached_devices WHERE userId = :userId AND id = :deviceId")
    suspend fun removeCachedDevice(userId: String, deviceId: String)

    @Query("DELETE FROM cached_devices WHERE userId = :userId")
    suspend fun clearDevices(userId: String)

    // Security Events
    @Query("SELECT * FROM security_events WHERE userId = :userId ORDER BY createdAt DESC LIMIT 100")
    fun observeSecurityEvents(userId: String): Flow<List<SecurityEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSecurityEvent(event: SecurityEventEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSecurityEvents(events: List<SecurityEventEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRemoteSecurityEvents(events: List<SecurityEventEntity>): List<Long>

    @Query("SELECT * FROM security_events WHERE id = :eventId AND userId = :userId LIMIT 1")
    suspend fun getSecurityEvent(userId: String, eventId: String): SecurityEventEntity?

    @Query("SELECT * FROM security_events WHERE userId = :userId AND eventType = 'VAULT_UNLOCKED' AND serverReported = 0")
    suspend fun getPendingVaultUnlockEvents(userId: String): List<SecurityEventEntity>

    @Query("SELECT * FROM security_events WHERE userId = :userId AND isRemote = 1 AND isRead = 0 AND notificationHandled = 0 ORDER BY createdAt ASC, id ASC")
    suspend fun getUndeliveredRemoteSecurityNotifications(userId: String): List<SecurityEventEntity>

    @Query("UPDATE security_events SET notificationHandled = 1 WHERE userId = :userId AND id = :eventId")
    suspend fun markSecurityNotificationHandled(userId: String, eventId: String)

    @Query("UPDATE security_events SET serverReported = 1 WHERE userId = :userId AND id = :eventId")
    suspend fun markSecurityEventReported(userId: String, eventId: String)

    @Query("UPDATE security_events SET isRead = 1, readReceiptPending = isRemote WHERE userId = :userId AND id = :eventId")
    suspend fun markSecurityEventRead(userId: String, eventId: String)

    @Query("SELECT * FROM security_events WHERE userId = :userId AND readReceiptPending = 1")
    suspend fun getPendingSecurityReadReceipts(userId: String): List<SecurityEventEntity>

    @Query("UPDATE security_events SET readReceiptPending = 0 WHERE userId = :userId AND id = :eventId")
    suspend fun markSecurityReadReceiptReported(userId: String, eventId: String)

    // Support Tickets
    @Query("SELECT * FROM support_tickets WHERE userId = :userId ORDER BY createdAt DESC")
    fun observeSupportTickets(userId: String): Flow<List<SupportTicketEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSupportTickets(tickets: List<SupportTicketEntity>)
}
