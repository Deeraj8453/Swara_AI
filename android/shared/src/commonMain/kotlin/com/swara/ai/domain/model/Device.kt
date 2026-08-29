package com.swara.ai.domain.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class Device(
    val id: String = UUID.randomUUID().toString(),
    val deviceId: String,
    val deviceName: String? = null,
    val platform: String? = null,
    val appVersion: String? = null,
    val osVersion: String? = null,
    val isTrusted: Boolean = true,
    val isRevoked: Boolean = false,
    val lastSeenAt: String? = null,
    val registeredAt: String,
    val revokedAt: String? = null,
    val isCurrent: Boolean = false
) {
    fun copy(
        deviceId: String = this.deviceId,
        deviceName: String? = this.deviceName,
        platform: String? = this.platform,
        appVersion: String? = this.appVersion,
        osVersion: String? = this.osVersion,
        isTrusted: Boolean = this.isTrusted,
        isRevoked: Boolean = this.isRevoked,
        lastSeenAt: String? = this.lastSeenAt,
        registeredAt: String = this.registeredAt,
        revokedAt: String? = this.revokedAt,
        isCurrent: Boolean = this.isCurrent
    ) = Device(
        id = this.id,
        deviceId = deviceId,
        deviceName = deviceName,
        platform = platform,
        appVersion = appVersion,
        osVersion = osVersion,
        isTrusted = isTrusted,
        isRevoked = isRevoked,
        lastSeenAt = lastSeenAt,
        registeredAt = registeredAt,
        revokedAt = revokedAt,
        isCurrent = isCurrent
    )
}