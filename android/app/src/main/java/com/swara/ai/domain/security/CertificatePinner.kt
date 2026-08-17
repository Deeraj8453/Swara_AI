package com.swara.ai.domain.security

import okhttp3.CertificatePinner
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 47 — CertificatePinner
 *
 * Provides an [OkHttpClient] configured with certificate pinning for the
 * Swara backend API. Prevents man-in-the-middle (MITM) attacks even if a
 * trusted CA is compromised.
 *
 * Pins are SHA-256 hashes of the DER-encoded Subject Public Key Info (SPKI)
 * — the `sha256/<base64>` format expected by OkHttp.
 *
 * HOW TO GENERATE PINS:
 *   openssl s_client -connect api.swara.ai:443 -servername api.swara.ai 2>/dev/null \
 *     | openssl x509 -pubkey -noout \
 *     | openssl pkey -pubin -outform DER \
 *     | openssl dgst -sha256 -binary \
 *     | openssl enc -base64
 */
@Singleton
class SwaraCertificatePinner @Inject constructor() {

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
