package com.example.services

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Typeface
import android.media.ExifInterface
import com.example.data.model.ScanFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

object ImageProcessingService {

    /**
     * Loads a bitmap safely with downsampling and EXIF rotation correction to prevent OOM on low-RAM Android devices.
     */
    fun loadBitmapSafely(filePath: String, maxDimension: Int = 2048): Bitmap? {
        return runCatching {
            val file = File(filePath)
            if (!file.exists()) return null

            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(filePath, boundsOptions)
            if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) return null

            var sampleSize = 1
            while (
                boundsOptions.outWidth / sampleSize > maxDimension ||
                boundsOptions.outHeight / sampleSize > maxDimension
            ) {
                sampleSize *= 2
            }

            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val rawBitmap = BitmapFactory.decodeFile(filePath, decodeOptions) ?: return null

            val exifRotation = runCatching {
                val exif = ExifInterface(filePath)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            }.getOrDefault(0f)

            if (exifRotation != 0f) {
                val matrix = Matrix().apply { postRotate(exifRotation) }
                val rotated = Bitmap.createBitmap(
                    rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true
                )
                if (rotated != rawBitmap) rawBitmap.recycle()
                rotated
            } else {
                rawBitmap
            }
        }.getOrNull()
    }

    /**
     * Automatic document edge detection using luminance contrast and Sobel gradient thresholding.
     * Returns normalized clockwise corner coordinates (topLeft, topRight, bottomRight, bottomLeft)
     * and a boolean indicating whether a clear document boundary was detected.
     */
    suspend fun detectDocumentEdges(bitmap: Bitmap): Pair<List<PointF>, Boolean> =
        withContext(Dispatchers.Default) {
            runCatching {
                val analysisW = 160
                val analysisH = (bitmap.height.toFloat() / bitmap.width.toFloat() * analysisW)
                    .toInt()
                    .coerceIn(100, 260)
                val scaled = Bitmap.createScaledBitmap(bitmap, analysisW, analysisH, true)
                val pixels = IntArray(analysisW * analysisH)
                scaled.getPixels(pixels, 0, analysisW, 0, 0, analysisW, analysisH)
                if (scaled != bitmap) scaled.recycle()

                // Compute luminance array
                val lum = IntArray(analysisW * analysisH)
                var sumLum = 0L
                for (i in pixels.indices) {
                    val c = pixels[i]
                    val r = (c shr 16) and 0xFF
                    val g = (c shr 8) and 0xFF
                    val b = c and 0xFF
                    val l = (r * 299 + g * 587 + b * 114) / 1000
                    lum[i] = l
                    sumLum += l
                }
                val avgLum = (sumLum / pixels.size).toInt()
                // Threshold for bright paper vs background
                val threshold = (avgLum + 22).coerceIn(115, 215)

                var minX = analysisW
                var maxX = 0
                var minY = analysisH
                var maxY = 0
                var brightCount = 0

                val marginX = (analysisW * 0.03f).toInt()
                val marginY = (analysisH * 0.03f).toInt()

                for (y in marginY until (analysisH - marginY)) {
                    for (x in marginX until (analysisW - marginX)) {
                        val l = lum[y * analysisW + x]
                        val gradX = abs(lum[y * analysisW + (x + 1)] - lum[y * analysisW + (x - 1)])
                        val gradY = abs(lum[(y + 1) * analysisW + x] - lum[(y - 1) * analysisW + x])
                        val isBrightPaper = l >= threshold
                        val isStrongEdge = (gradX + gradY) > 48 && l >= (avgLum - 10)

                        if (isBrightPaper || isStrongEdge) {
                            brightCount++
                            if (x < minX) minX = x
                            if (x > maxX) maxX = x
                            if (y < minY) minY = y
                            if (y > maxY) maxY = y
                        }
                    }
                }

                val coverage = brightCount.toFloat() / (analysisW * analysisH).toFloat()
                val boxW = maxX - minX
                val boxH = maxY - minY

                if (boxW > analysisW * 0.35f && boxH > analysisH * 0.35f && coverage in 0.12f..0.88f) {
                    val left = (minX.toFloat() / analysisW).coerceIn(0.03f, 0.35f)
                    val top = (minY.toFloat() / analysisH).coerceIn(0.03f, 0.35f)
                    val right = (maxX.toFloat() / analysisW).coerceIn(0.65f, 0.97f)
                    val bottom = (maxY.toFloat() / analysisH).coerceIn(0.65f, 0.97f)
                    Pair(
                        listOf(
                            PointF(left, top),
                            PointF(right, top),
                            PointF(right, bottom),
                            PointF(left, bottom)
                        ),
                        true
                    )
                } else {
                    // Fallback to standard manual crop frame if no clear boundary contrast exists
                    Pair(defaultCropCorners(), false)
                }
            }.getOrDefault(Pair(defaultCropCorners(), false))
        }

    fun defaultCropCorners(): List<PointF> = listOf(
        PointF(0.06f, 0.06f),
        PointF(0.94f, 0.06f),
        PointF(0.94f, 0.94f),
        PointF(0.06f, 0.94f)
    )

    /**
     * Applies 4-corner perspective correction (homography via Matrix.setPolyToPoly) and rotation.
     */
    suspend fun cropAndPerspectiveTransform(
        source: Bitmap,
        normalizedCorners: List<PointF>,
        rotationDegrees: Int
    ): Bitmap = withContext(Dispatchers.Default) {
        val w = source.width.toFloat()
        val h = source.height.toFloat()

        val corners = if (normalizedCorners.size == 4) normalizedCorners else defaultCropCorners()
        val tl = PointF(corners[0].x.coerceIn(0f, 1f) * w, corners[0].y.coerceIn(0f, 1f) * h)
        val tr = PointF(corners[1].x.coerceIn(0f, 1f) * w, corners[1].y.coerceIn(0f, 1f) * h)
        val br = PointF(corners[2].x.coerceIn(0f, 1f) * w, corners[2].y.coerceIn(0f, 1f) * h)
        val bl = PointF(corners[3].x.coerceIn(0f, 1f) * w, corners[3].y.coerceIn(0f, 1f) * h)

        val topWidth = hypot(tr.x - tl.x, tr.y - tl.y)
        val bottomWidth = hypot(br.x - bl.x, br.y - bl.y)
        val leftHeight = hypot(bl.x - tl.x, bl.y - tl.y)
        val rightHeight = hypot(br.x - tr.x, br.y - tr.y)

        val targetW = max(topWidth, bottomWidth).toInt().coerceIn(200, 2200)
        val targetH = max(leftHeight, rightHeight).toInt().coerceIn(200, 2800)

        val warped = runCatching {
            val outBitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            val srcPts = floatArrayOf(
                tl.x, tl.y,
                tr.x, tr.y,
                br.x, br.y,
                bl.x, bl.y
            )
            val dstPts = floatArrayOf(
                0f, 0f,
                targetW.toFloat(), 0f,
                targetW.toFloat(), targetH.toFloat(),
                0f, targetH.toFloat()
            )
            val polyMatrix = Matrix()
            val success = polyMatrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4)
            if (success) {
                val canvas = Canvas(outBitmap)
                canvas.drawColor(Color.WHITE)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(source, polyMatrix, paint)
                outBitmap
            } else {
                // Fallback bounding rect crop
                val minX = min(min(tl.x, tr.x), min(bl.x, br.x)).toInt().coerceIn(0, source.width - 10)
                val minY = min(min(tl.y, tr.y), min(bl.y, br.y)).toInt().coerceIn(0, source.height - 10)
                val maxX = max(max(tl.x, tr.x), max(bl.x, br.x)).toInt().coerceIn(minX + 10, source.width)
                val maxY = max(max(tl.y, tr.y), max(bl.y, br.y)).toInt().coerceIn(minY + 10, source.height)
                Bitmap.createBitmap(source, minX, minY, maxX - minX, maxY - minY)
            }
        }.getOrElse { source }

        val normalizedRot = ((rotationDegrees % 360) + 360) % 360
        if (normalizedRot == 0) {
            warped
        } else {
            val rotMatrix = Matrix().apply { postRotate(normalizedRot.toFloat()) }
            val rotated = Bitmap.createBitmap(warped, 0, 0, warped.width, warped.height, rotMatrix, true)
            if (rotated != warped && warped != source) warped.recycle()
            rotated
        }
    }

    /**
     * Applies one of the 6 document filters:
     * Original, Auto Enhance, Grayscale, Black & White, Document, Color.
     */
    suspend fun applyFilter(source: Bitmap, filter: ScanFilter): Bitmap =
        withContext(Dispatchers.Default) {
            if (filter == ScanFilter.ORIGINAL) {
                return@withContext source.copy(Bitmap.Config.ARGB_8888, false)
            }

            val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

            when (filter) {
                ScanFilter.ORIGINAL -> {
                    canvas.drawBitmap(source, 0f, 0f, paint)
                }

                ScanFilter.AUTO_ENHANCE -> {
                    // Contrast 1.28x, brightness offset +8
                    val contrast = 1.28f
                    val translate = (-0.5f * contrast + 0.5f) * 255f + 8f
                    val cm = ColorMatrix(
                        floatArrayOf(
                            contrast, 0f, 0f, 0f, translate,
                            0f, contrast, 0f, 0f, translate,
                            0f, 0f, contrast, 0f, translate,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                    paint.colorFilter = ColorMatrixColorFilter(cm)
                    canvas.drawBitmap(source, 0f, 0f, paint)
                }

                ScanFilter.GRAYSCALE -> {
                    val cm = ColorMatrix().apply { setSaturation(0f) }
                    paint.colorFilter = ColorMatrixColorFilter(cm)
                    canvas.drawBitmap(source, 0f, 0f, paint)
                }

                ScanFilter.BLACK_AND_WHITE -> {
                    // High-contrast monochrome threshold matrix for crisp text
                    val gray = ColorMatrix().apply { setSaturation(0f) }
                    val thresholdContrast = 2.6f
                    val offset = -195f
                    val bwMatrix = ColorMatrix(
                        floatArrayOf(
                            thresholdContrast, 0f, 0f, 0f, offset,
                            0f, thresholdContrast, 0f, 0f, offset,
                            0f, 0f, thresholdContrast, 0f, offset,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                    gray.postConcat(bwMatrix)
                    paint.colorFilter = ColorMatrixColorFilter(gray)
                    canvas.drawBitmap(source, 0f, 0f, paint)
                }

                ScanFilter.DOCUMENT -> {
                    // Crisp white paper background with sharp ink contrast
                    val sat = ColorMatrix().apply { setSaturation(0.25f) }
                    val contrast = 1.55f
                    val translate = (-0.5f * contrast + 0.5f) * 255f + 18f
                    val docMatrix = ColorMatrix(
                        floatArrayOf(
                            contrast, 0f, 0f, 0f, translate,
                            0f, contrast, 0f, 0f, translate,
                            0f, 0f, contrast, 0f, translate,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                    sat.postConcat(docMatrix)
                    paint.colorFilter = ColorMatrixColorFilter(sat)
                    canvas.drawBitmap(source, 0f, 0f, paint)
                }

                ScanFilter.COLOR -> {
                    // Vivid Color: boost saturation + moderate contrast
                    val sat = ColorMatrix().apply { setSaturation(1.42f) }
                    val contrast = 1.16f
                    val translate = (-0.5f * contrast + 0.5f) * 255f
                    val contrastMatrix = ColorMatrix(
                        floatArrayOf(
                            contrast, 0f, 0f, 0f, translate,
                            0f, contrast, 0f, 0f, translate,
                            0f, 0f, contrast, 0f, translate,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                    sat.postConcat(contrastMatrix)
                    paint.colorFilter = ColorMatrixColorFilter(sat)
                    canvas.drawBitmap(source, 0f, 0f, paint)
                }
            }

            out
        }

    /**
     * Full pipeline for a scanned page: loads original image, applies perspective crop + rotation + filter,
     * and writes the processed image to temp scan storage.
     */
    suspend fun processScannedPage(
        context: Context,
        originalPath: String,
        corners: List<PointF>,
        rotationDegrees: Int,
        filter: ScanFilter
    ): String = withContext(Dispatchers.IO) {
        val raw = loadBitmapSafely(originalPath, 2048) ?: return@withContext originalPath
        val cropped = cropAndPerspectiveTransform(raw, corners, rotationDegrees)
        val filtered = applyFilter(cropped, filter)

        val outFile = File(
            FileStorageService.getTempScansDir(context),
            "proc_${System.currentTimeMillis()}_${filter.name.lowercase()}.jpg"
        )
        FileOutputStream(outFile).use { out ->
            filtered.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        if (filtered != cropped) filtered.recycle()
        if (cropped != raw) cropped.recycle()
        raw.recycle()

        outFile.absolutePath
    }

    /**
     * Generates a realistic printable document bitmap on a wooden desk background so the user can test
     * Camera capture, Automatic Edge Detection, Perspective Crop, Image Filters, and English + Hindi ML Kit OCR
     * even when running inside a cloud emulator without physical paper in front of the camera.
     */
    suspend fun createRealisticDocumentCaptureFile(
        context: Context,
        pageNumber: Int
    ): File = withContext(Dispatchers.IO) {
        val width = 1080
        val height = 1440
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        // Warm desk surface around the paper so edge detection finds the bright paper rectangle
        canvas.drawColor(Color.rgb(92, 78, 66))

        val paperRect = RectF(95f, 110f, width - 95f, height - 110f)
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(90, 0, 0, 0)
        }
        canvas.drawRoundRect(
            RectF(paperRect.left + 12f, paperRect.top + 16f, paperRect.right + 12f, paperRect.bottom + 16f),
            12f, 12f, shadowPaint
        )

        val paperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(252, 251, 247)
        }
        canvas.drawRoundRect(paperRect, 8f, 8f, paperPaint)

        // Header banner
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(103, 80, 216)
        }
        canvas.drawRect(paperRect.left, paperRect.top, paperRect.right, paperRect.top + 28f, accentPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(25, 24, 39)
            textSize = 44f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(103, 80, 216)
            textSize = 28f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(40, 40, 55)
            textSize = 27f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        var y = paperRect.top + 110f
        val leftX = paperRect.left + 64f

        canvas.drawText("DOCUSCAN OFFICIAL RECORD #$pageNumber", leftX, y, titlePaint)
        y += 52f
        canvas.drawText("Invoice & Bilingual Verification Certificate", leftX, y, subtitlePaint)
        y += 65f

        val lines = listOf(
            "Document ID: DSC-2026-00$pageNumber",
            "Date Issued: December 08, 2026",
            "Status: Verified Official Document",
            "",
            "1. EXECUTIVE SUMMARY (ENGLISH)",
            "This document certifies that all scanned pages",
            "are processed 100% locally on your Android device.",
            "Perspective correction, adaptive filters, and",
            "ML Kit OCR text recognition operate offline.",
            "",
            "2. हिंदी पाठ सत्यापन (HINDI OCR SECTION)",
            "नमस्ते! यह दस्तावेज़ डॉक्यूस्कैन पीडीएफ टूलकिट",
            "द्वारा स्कैन किया गया है। सभी फाइलें सुरक्षित रूप",
            "से आपके फोन में संग्रहीत हैं।",
            "",
            "3. FINANCIAL SUMMARY",
            "Enterprise Toolkit License:      $240.00",
            "Cloud Storage Fee:                $0.00 (Offline)",
            "Total Amount Paid:               $240.00",
            "",
            "Authorized Signature:  A. Sharma"
        )

        for (line in lines) {
            canvas.drawText(line, leftX, y, bodyPaint)
            y += 42f
        }

        val outFile = File(
            FileStorageService.getTempScansDir(context),
            "scan_capture_${System.currentTimeMillis()}_p$pageNumber.jpg"
        )
        FileOutputStream(outFile).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        bmp.recycle()
        outFile
    }
}
