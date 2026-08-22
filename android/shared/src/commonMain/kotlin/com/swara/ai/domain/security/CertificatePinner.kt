package com.swara.ai.domain.security

import okhttp3.CertificatePinner
import okhttp3.OkHttpClient

/**
 * CertificatePinner.kt
 */
class SwaraCertificatePinner () {

    companion object {
        // Primary pin — current leaf certificate public key
        // TODO: replace with your real production pin before release
        private const val PIN_PRIMARY = "sha256/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="

        // Backup pin — intermediate CA public key (rotate before expiry)
        private const val PIN_BACKUP  = "sha256/BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB="

        private const val API_HOST = "api.swara.ai"
    }

    /**
     * Returns an [OkHttpClient] with certificate pinning configured.
     *
     * Call this instead of constructing a bare [OkHttpClient] for all
     * requests to the Swara backend.
     */
    fun buildClient(baseBuilder: OkHttpClient.Builder = OkHttpClient.Builder()): OkHttpClient {
        val pinner = CertificatePinner.Builder()
            .add(API_HOST, PIN_PRIMARY)
            .add(API_HOST, PIN_BACKUP)
            .build()

        return baseBuilder.certificatePinner(pinner).build()
    }
}
