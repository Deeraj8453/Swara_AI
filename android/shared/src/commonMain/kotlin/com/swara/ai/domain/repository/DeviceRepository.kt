package com.swara.ai.domain.repository

import com.swara.ai.domain.model.Device

interface DeviceRepository {
    suspend fun getDevices(includeRevoked: Boolean = false): Result<List<Device>>

    suspend fun getDevice(deviceId: String): Result<Device>

    suspend fun registerDevice(
        deviceId: String,
        deviceName: String? = null,
        platform: String? = null,
        appVersion: String? = null,
        osVersion: String? = null
    ): Result<Device>

    suspend fun updateDevice(
        deviceId: String,
        deviceName: String? = null,
        isTrusted: Boolean? = null
    ): Result<Device>

    suspend fun revokeDevice(deviceId: String): Result<Unit>

    suspend fun revokeOtherDevices(currentDeviceId: String): Result<Int>
}