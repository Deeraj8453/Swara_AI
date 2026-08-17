package com.swara.ai.domain.repository

import android.graphics.Bitmap
import kotlinx.coroutines.flow.Flow

/** Domain contract for all on-device and cloud vision operations. */
interface VisionRepository {
    /** ML Kit on-device text recognition (offline). */
    suspend fun recognizeText(bitmap: Bitmap): Result<String>

    /** ML Kit on-device barcode / QR scanning (offline). */
    suspend fun scanBarcode(bitmap: Bitmap): Result<BarcodeResult>

    /**
     * Cloud vision analysis via Gemini Vision API.
     * Requires GEMINI_API_KEY in the backend and an active network connection.
     */
    fun analyzeImageWithAI(bitmap: Bitmap, prompt: String): Flow<String>

    /** OCR + structured receipt extraction via AI. */
    suspend fun extractReceiptData(bitmap: Bitmap): Result<ReceiptData>
}

data class BarcodeResult(
    val rawValue: String,
    val format: String,   // e.g. "QR_CODE", "EAN_13"
    val valueType: String // e.g. "URL", "PRODUCT", "TEXT"
)

data class ReceiptData(
    val merchant: String,
    val date: String,
    val total: String,
    val items: List<ReceiptItem>
)

data class ReceiptItem(val name: String, val price: String)
