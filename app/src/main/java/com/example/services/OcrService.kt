package com.example.services

import android.graphics.Bitmap
import com.example.data.model.OcrLanguage
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class OcrResult(
    val fullText: String,
    val blockCount: Int,
    val pageCountProcessed: Int,
    val languageUsed: OcrLanguage
)

object OcrService {

    /**
     * Runs real on-device Google ML Kit Text Recognition on a Bitmap.
     * Supports English (Latin) and Hindi (Devanagari + English).
     */
    suspend fun extractTextFromBitmap(
        bitmap: Bitmap,
        language: OcrLanguage
    ): Result<OcrResult> = withContext(Dispatchers.Default) {
        runCatching {
            val recognizer = when (language) {
                OcrLanguage.ENGLISH -> TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                OcrLanguage.HINDI -> TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
            }

            try {
                val inputImage = InputImage.fromBitmap(bitmap, 0)
                val visionText = suspendCancellableCoroutine { cont ->
                    recognizer.process(inputImage)
                        .addOnSuccessListener { result ->
                            if (cont.isActive) cont.resume(result)
                        }
                        .addOnFailureListener { e ->
                            if (cont.isActive) cont.resumeWithException(e)
                        }
                }

                OcrResult(
                    fullText = visionText.text.trim(),
                    blockCount = visionText.textBlocks.size,
                    pageCountProcessed = 1,
                    languageUsed = language
                )
            } finally {
                recognizer.close()
            }
        }
    }

    /**
     * Extracts text from an image file path using on-device ML Kit Text Recognition.
     */
    suspend fun extractTextFromImageFile(
        imagePath: String,
        language: OcrLanguage
    ): Result<OcrResult> = withContext(Dispatchers.IO) {
        val bmp = ImageProcessingService.loadBitmapSafely(imagePath, 2200)
            ?: return@withContext Result.failure(IllegalArgumentException("Could not load image file for OCR."))
        try {
            extractTextFromBitmap(bmp, language)
        } finally {
            bmp.recycle()
        }
    }

    /**
     * Renders PDF pages to bitmaps using PdfRenderer and runs ML Kit Text Recognition on each page.
     */
    suspend fun extractTextFromPdf(
        pdfPath: String,
        language: OcrLanguage,
        maxPagesToProcess: Int = 15,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Result<OcrResult> = withContext(Dispatchers.IO) {
        runCatching {
            val totalPages = PdfProcessingService.getPdfPageCount(pdfPath)
            require(totalPages > 0) { "Selected PDF has no readable pages." }

            val pagesToRun = totalPages.coerceAtMost(maxPagesToProcess)
            val combinedBuilder = StringBuilder()
            var totalBlocks = 0

            for (pageIndex in 0 until pagesToRun) {
                onProgress(pageIndex + 1, pagesToRun)
                val pageBmp = PdfProcessingService.renderPdfPage(pdfPath, pageIndex, scaleFactor = 2.0f)
                    ?: continue
                try {
                    val pageResult = extractTextFromBitmap(pageBmp, language).getOrNull()
                    if (pageResult != null && pageResult.fullText.isNotBlank()) {
                        if (pagesToRun > 1) {
                            combinedBuilder.appendLine("--- Page ${pageIndex + 1} ---")
                        }
                        combinedBuilder.appendLine(pageResult.fullText)
                        combinedBuilder.appendLine()
                        totalBlocks += pageResult.blockCount
                    }
                } finally {
                    pageBmp.recycle()
                }
            }

            OcrResult(
                fullText = combinedBuilder.toString().trim(),
                blockCount = totalBlocks,
                pageCountProcessed = pagesToRun,
                languageUsed = language
            )
        }
    }
}
