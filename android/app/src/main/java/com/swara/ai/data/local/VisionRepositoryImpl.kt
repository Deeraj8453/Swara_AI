package com.swara.ai.data.local

import android.graphics.Bitmap
import android.util.Log
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.swara.ai.domain.repository.BarcodeResult
import com.swara.ai.domain.repository.ReceiptData
import com.swara.ai.domain.repository.ReceiptItem
import com.swara.ai.domain.repository.VisionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.tasks.await
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import android.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Concrete VisionRepository.
 *
 * OCR and barcode scanning use ML Kit (fully offline, no API key).
 * AI image analysis calls the Swara backend which proxies Gemini Vision.
 */
@Singleton
class VisionRepositoryImpl @Inject constructor(
    private val okHttpClient: OkHttpClient
) : VisionRepository {

    companion object {
        private const val TAG = "VisionRepository"
        // TODO: Replace with your production backend URL
        private const val VISION_ENDPOINT = "http://localhost:8000/api/v1/vision/analyze"

    }

    private val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val barcodeScanner = BarcodeScanning.getClient()

    override suspend fun recognizeText(bitmap: Bitmap): Result<String> = runCatching {
        val image = InputImage.fromBitmap(bitmap, 0)
        val result = textRecognizer.process(image).await()
        result.text
    }

    override suspend fun scanBarcode(bitmap: Bitmap): Result<BarcodeResult> = runCatching {
        val image = InputImage.fromBitmap(bitmap, 0)
        val barcodes = barcodeScanner.process(image).await()
        val barcode = barcodes.firstOrNull()
            ?: throw NoSuchElementException("No barcode detected in image")
        BarcodeResult(
            rawValue = barcode.rawValue ?: "",
            format = formatName(barcode.format),
            valueType = valueTypeName(barcode.valueType)
        )
    }

    override fun analyzeImageWithAI(bitmap: Bitmap, prompt: String): Flow<String> = flow {
        try {
            val base64 = bitmapToBase64(bitmap)
            val body = JSONObject().apply {
                put("image_base64", base64)
                put("prompt", prompt)
            }.toString().toRequestBody("application/json".toMediaType())

            val request = Request.Builder()
                .url(VISION_ENDPOINT)
                .post(body)
                .build()

            val response = okHttpClient.newCall(request).execute()
            if (response.isSuccessful) {
                val responseBody = response.body?.string() ?: ""
                val json = JSONObject(responseBody)
                emit(json.optString("result", "No result from model"))
            } else {
                emit("Error: ${response.code} ${response.message}")
            }
        } catch (e: Exception) {
            Log.e(TAG, "AI vision error: ${e.message}", e)
            emit("Vision analysis failed: ${e.localizedMessage}")
        }
    }

    override suspend fun extractReceiptData(bitmap: Bitmap): Result<ReceiptData> = runCatching {
        // Step 1: OCR
        val rawText = recognizeText(bitmap).getOrThrow()

        // Step 2: Parse with simple heuristics
        // In production, send rawText to AI for structured extraction
        val lines = rawText.lines().filter { it.isNotBlank() }
        val merchant = lines.firstOrNull() ?: "Unknown"
        val dateRegex = Regex("""\d{1,2}[/-]\d{1,2}[/-]\d{2,4}""")
        val date = lines.firstNotNullOfOrNull { dateRegex.find(it)?.value } ?: ""
        val totalRegex = Regex("""(?i)(total|amount)[^\d]*(\d+[.,]\d{2})""")
        val total = lines.firstNotNullOfOrNull { totalRegex.find(it)?.groupValues?.get(2) } ?: ""

        ReceiptData(merchant = merchant, date = date, total = total, items = emptyList())
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private fun bitmapToBase64(bitmap: Bitmap): String {
        val outputStream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 80, outputStream)
        return Base64.encodeToString(outputStream.toByteArray(), Base64.NO_WRAP)
    }

    private fun formatName(format: Int) = when (format) {
        Barcode.FORMAT_QR_CODE -> "QR_CODE"
        Barcode.FORMAT_EAN_13 -> "EAN_13"
        Barcode.FORMAT_EAN_8 -> "EAN_8"
        Barcode.FORMAT_CODE_128 -> "CODE_128"
        Barcode.FORMAT_CODE_39 -> "CODE_39"
        Barcode.FORMAT_DATA_MATRIX -> "DATA_MATRIX"
        Barcode.FORMAT_PDF417 -> "PDF417"
        Barcode.FORMAT_AZTEC -> "AZTEC"
        Barcode.FORMAT_UPC_A -> "UPC_A"
        Barcode.FORMAT_UPC_E -> "UPC_E"
        else -> "UNKNOWN"
    }

    private fun valueTypeName(valueType: Int) = when (valueType) {
        Barcode.TYPE_URL -> "URL"
        Barcode.TYPE_TEXT -> "TEXT"
        Barcode.TYPE_PRODUCT -> "PRODUCT"
        Barcode.TYPE_CONTACT_INFO -> "CONTACT"
        Barcode.TYPE_EMAIL -> "EMAIL"
        Barcode.TYPE_PHONE -> "PHONE"
        Barcode.TYPE_SMS -> "SMS"
        Barcode.TYPE_WIFI -> "WIFI"
        Barcode.TYPE_GEO -> "GEO"
        Barcode.TYPE_CALENDAR_EVENT -> "CALENDAR"
        Barcode.TYPE_DRIVER_LICENSE -> "DRIVER_LICENSE"
        else -> "UNKNOWN"
    }
}
