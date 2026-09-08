package com.swara.ai.domain.voice

import android.content.Context
import android.util.Log
import androidx.room.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.Executors

/**
 * AndroidVoiceIdentityAuditLogger.kt
 *
 * Android implementation of VoiceIdentityAuditLogger using Room database.
 * Stores audit events locally for security review and compliance.
 */
@Database(
    entities = [AuditEventEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AuditDatabase : RoomDatabase() {
    abstract fun auditEventDao(): AuditEventDao

    companion object {
        @Volatile private var INSTANCE: AuditDatabase? = null

        fun getInstance(context: Context): AuditDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AuditDatabase::class.java,
                    "voice_identity_audit.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

@Entity(tableName = "audit_events")
data class AuditEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val userId: String,
    val deviceId: String,
    val eventType: String,
    val eventSubType: String,
    val payloadJson: String,  // JSON serialized event details
    val success: Boolean
)

@Dao
interface AuditEventDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(event: AuditEventEntity)

    @Query("SELECT * FROM audit_events ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentEvents(limit: Int): List<AuditEventEntity>

    @Query("DELETE FROM audit_events WHERE timestamp < :cutoff")
    suspend fun deleteOldEvents(cutoff: Long)

    @Query("SELECT COUNT(*) FROM audit_events")
    suspend fun getTotalCount(): Long
}

actual class AndroidVoiceIdentityAuditLogger actual constructor(
    private val context: Context
) : VoiceIdentityAuditLogger {

    companion object {
        private const val TAG = "VoiceIdentityAudit"
        private const val MAX_EVENTS = 10000
        private const val RETENTION_DAYS = 90
    }

    private val database = AuditDatabase.getInstance(context)
    private val dao = database.auditEventDao()
    private val ioExecutor = Executors.newSingleThreadExecutor()

    override suspend fun logEnrollmentEvent(event: EnrollmentAuditEvent) = withContext(Dispatchers.IO) {
        val entity = toEntity(event)
        dao.insert(entity)
        cleanupOldEvents()
        Log.d(TAG, "Logged enrollment event: ${event.eventType} for user ${event.userId}")
        Unit
    }

    override suspend fun logVerificationEvent(event: VerificationAuditEvent) = withContext(Dispatchers.IO) {
        val entity = toEntity(event)
        dao.insert(entity)
        cleanupOldEvents()
        Log.d(TAG, "Logged verification event: ${event.eventType} (confidence: ${event.confidence}) for user ${event.userId}")
        Unit
    }

    override suspend fun logStepUpAuthEvent(event: StepUpAuthAuditEvent) = withContext(Dispatchers.IO) {
        val entity = toEntity(event)
        dao.insert(entity)
        cleanupOldEvents()
        Log.d(TAG, "Logged step-up auth event: ${event.eventType} for action ${event.action} user ${event.userId}")
        Unit
    }

    override suspend fun logSessionEvent(event: SessionAuditEvent) = withContext(Dispatchers.IO) {
        val entity = toEntity(event)
        dao.insert(entity)
        cleanupOldEvents()
        Log.d(TAG, "Logged session event: ${event.eventType} for user ${event.userId}")
        Unit
    }

    override suspend fun logAntiSpoofingEvent(event: AntiSpoofingAuditEvent) = withContext(Dispatchers.IO) {
        val entity = toEntity(event)
        dao.insert(entity)
        cleanupOldEvents()
        Log.d(TAG, "Logged anti-spoofing event: ${event.eventType} for user ${event.userId}")
        Unit
    }

    override suspend fun logConfigChangeEvent(event: ConfigChangeAuditEvent) = withContext(Dispatchers.IO) {
        val entity = toEntity(event)
        dao.insert(entity)
        cleanupOldEvents()
        Log.d(TAG, "Logged config change: ${event.setting} for user ${event.userId}")
        Unit
    }

    override suspend fun getRecentEvents(limit: Int): List<AuditEvent> = withContext(Dispatchers.IO) {
        val entities = dao.getRecentEvents(limit.coerceAtMost(MAX_EVENTS))
        return@withContext entities.map { parseEntity(it) }
    }

    private fun toEntity(event: EnrollmentAuditEvent): AuditEventEntity {
        val json = kotlinx.serialization.json.Json.encodeToString(event)
        return AuditEventEntity(
            timestamp = event.timestamp,
            userId = event.userId,
            deviceId = event.deviceId,
            eventType = "ENROLLMENT",
            eventSubType = event.eventType.name,
            payloadJson = json,
            success = event.success
        )
    }

    private fun toEntity(event: VerificationAuditEvent): AuditEventEntity {
        val json = kotlinx.serialization.json.Json.encodeToString(event)
        return AuditEventEntity(
            timestamp = event.timestamp,
            userId = event.userId,
            deviceId = event.deviceId,
            eventType = "VERIFICATION",
            eventSubType = event.eventType.name,
            payloadJson = json,
            success = event.success
        )
    }

    private fun toEntity(event: StepUpAuthAuditEvent): AuditEventEntity {
        val json = kotlinx.serialization.json.Json.encodeToString(event)
        return AuditEventEntity(
            timestamp = event.timestamp,
            userId = event.userId,
            deviceId = event.deviceId,
            eventType = "STEP_UP_AUTH",
            eventSubType = event.eventType.name,
            payloadJson = json,
            success = event.success
        )
    }

    private fun toEntity(event: SessionAuditEvent): AuditEventEntity {
        val json = kotlinx.serialization.json.Json.encodeToString(event)
        return AuditEventEntity(
            timestamp = event.timestamp,
            userId = event.userId,
            deviceId = event.deviceId,
            eventType = "SESSION",
            eventSubType = event.eventType.name,
            payloadJson = json,
            success = true // Session events are informational
        )
    }

    private fun toEntity(event: AntiSpoofingAuditEvent): AuditEventEntity {
        val json = kotlinx.serialization.json.Json.encodeToString(event)
        return AuditEventEntity(
            timestamp = event.timestamp,
            userId = event.userId,
            deviceId = event.deviceId,
            eventType = "ANTI_SPOOFING",
            eventSubType = event.eventType.name,
            payloadJson = json,
            success = event.success
        )
    }

    private fun toEntity(event: ConfigChangeAuditEvent): AuditEventEntity {
        val json = kotlinx.serialization.json.Json.encodeToString(event)
        return AuditEventEntity(
            timestamp = event.timestamp,
            userId = event.userId,
            deviceId = event.deviceId,
            eventType = "CONFIG_CHANGE",
            eventSubType = event.setting,
            payloadJson = json,
            success = event.success
        )
    }

    private fun parseEntity(entity: AuditEventEntity): AuditEvent {
        // For simplicity, return a generic audit event wrapper
        // In practice, you'd deserialize based on eventType
        return GenericAuditEvent(
            timestamp = entity.timestamp,
            userId = entity.userId,
            deviceId = entity.deviceId,
            eventType = entity.eventType,
            eventSubType = entity.eventSubType,
            payloadJson = entity.payloadJson,
            success = entity.success
        )
    }

    private suspend fun cleanupOldEvents() {
        val cutoff = System.currentTimeMillis() - (RETENTION_DAYS.toLong() * 24 * 60 * 60 * 1000)
        dao.deleteOldEvents(cutoff)
    }

    fun destroy() {
        ioExecutor.shutdown()
    }
}

data class GenericAuditEvent(
    override val timestamp: Long,
    override val userId: String,
    override val deviceId: String,
    val eventType: String,
    val eventSubType: String,
    val payloadJson: String,
    val success: Boolean
) : AuditEvent {
    override val eventTypeString: String = eventType
}