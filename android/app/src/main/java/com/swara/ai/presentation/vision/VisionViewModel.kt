package com.swara.ai.presentation.vision

import android.graphics.Bitmap
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.swara.ai.domain.repository.VisionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed class VisionResult {
    object Idle : VisionResult()
    object Processing : VisionResult()
    data class OcrResult(val text: String) : VisionResult()
    data class BarcodeResult(val value: String, val format: String) : VisionResult()
    data class AiResult(val response: String) : VisionResult()
    data class Error(val message: String) : VisionResult()
}

enum class VisionMode { OCR, BARCODE, AI_ANALYSIS }

@HiltViewModel
class VisionViewModel @Inject constructor(
    private val visionRepository: VisionRepository
) : ViewModel() {

    private val _result = MutableStateFlow<VisionResult>(VisionResult.Idle)
    val result: StateFlow<VisionResult> = _result.asStateFlow()

    private val _mode = MutableStateFlow(VisionMode.OCR)
    val mode: StateFlow<VisionMode> = _mode.asStateFlow()

    private val _capturedBitmap = MutableStateFlow<Bitmap?>(null)
    val capturedBitmap: StateFlow<Bitmap?> = _capturedBitmap.asStateFlow()

    fun setMode(mode: VisionMode) { _mode.value = mode }

    fun processBitmap(bitmap: Bitmap, aiPrompt: String = "Describe this image in detail.") {
        _capturedBitmap.value = bitmap
        _result.value = VisionResult.Processing

        viewModelScope.launch {
            when (_mode.value) {
                VisionMode.OCR -> {
                    visionRepository.recognizeText(bitmap)
                        .onSuccess { text ->
                            _result.value = if (text.isBlank()) VisionResult.Error("No text detected")
                            else VisionResult.OcrResult(text)
                        }
                        .onFailure { _result.value = VisionResult.Error(it.localizedMessage ?: "OCR failed") }
                }
                VisionMode.BARCODE -> {
                    visionRepository.scanBarcode(bitmap)
                        .onSuccess { barcode ->
                            _result.value = VisionResult.BarcodeResult(barcode.rawValue, barcode.format)
                        }
                        .onFailure { _result.value = VisionResult.Error(it.localizedMessage ?: "No barcode detected") }
                }
                VisionMode.AI_ANALYSIS -> {
                    val responseBuilder = StringBuilder()
                    visionRepository.analyzeImageWithAI(bitmap, aiPrompt)
                        .collect { token ->
                            responseBuilder.append(token)
                            _result.value = VisionResult.AiResult(responseBuilder.toString())
                        }
                }
            }
        }
    }

    fun resetResult() {
        _result.value = VisionResult.Idle
        _capturedBitmap.value = null
    }
}
