package com.example.services

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.example.data.model.CompressionMode
import com.example.data.model.ImageQualityPreset
import com.example.data.model.PdfMargin
import com.example.data.model.PdfOrientation
import com.example.data.model.PdfPageSize
import com.example.data.model.SplitMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

data class PdfGenerationResult(
    val file: File,
    val pageCount: Int,
    val thumbnailPath: String?
)

data class PdfCompressionResult(
    val outputFile: File,
    val originalSizeBytes: Long,
    val compressedSizeBytes: Long,
    val pageCount: Int,
    val percentageSaved: Int,
    val couldNotReduceFurther: Boolean,
    val thumbnailPath: String?
)

data class EncodedPdfPageSpec(
    val jpegBytes: ByteArray,
    val bitmapWidthPx: Int,
    val bitmapHeightPx: Int,
    val pageWidthPt: Int,
    val pageHeightPt: Int,
    val drawRectPt: RectF
)

object PdfProcessingService {

    /**
     * Inspects a PDF file and returns its real page count using Android's PdfRenderer,
     * with a header parser fallback for JVM unit tests where native PdfRenderer is unshadowed.
     */
    fun getPdfPageCount(filePath: String): Int {
        val file = File(filePath)
        if (!file.exists() || file.length() == 0L) return -1
        val nativeCount = runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    renderer.pageCount
                }
            }
        }.getOrDefault(-1)

        if (nativeCount > 0) return nativeCount

        // Fallback for JVM test environments where native libpdfium is not loaded
        return runCatching {
            val headText = file.inputStream().use { input ->
                val buf = ByteArray(min(file.length(), 4096L).toInt())
                input.read(buf)
                String(buf, Charsets.ISO_8859_1)
            }
            if (!headText.startsWith("%PDF-")) return@runCatching -1
            val match = Regex("/Count\\s+(\\d+)").find(headText)
            match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1
        }.getOrDefault(-1)
    }

    /**
     * Renders a single page of a PDF file to a Bitmap for previewing, reading, or OCR.
     */
    suspend fun renderPdfPage(
        filePath: String,
        pageIndex: Int,
        scaleFactor: Float = 1.6f
    ): Bitmap? = withContext(Dispatchers.IO) {
        val file = File(filePath)
        if (!file.exists()) return@withContext null
        runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (pageIndex < 0 || pageIndex >= renderer.pageCount) return@use null
                    renderer.openPage(pageIndex).use { page ->
                        val width = (page.width * scaleFactor).toInt().coerceIn(200, 2400)
                        val height = (page.height * scaleFactor).toInt().coerceIn(200, 3200)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(bitmap)
                        canvas.drawColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap
                    }
                }
            }
        }.getOrNull()
    }

    /**
     * Generates a thumbnail JPEG from page 0 of a PDF file and saves it to the thumbnails directory.
     */
    suspend fun generatePdfThumbnail(context: Context, pdfFile: File): String? =
        withContext(Dispatchers.IO) {
            val bitmap = renderPdfPage(pdfFile.absolutePath, 0, scaleFactor = 0.85f) ?: return@withContext null
            runCatching {
                val thumbFile = File(
                    FileStorageService.getThumbnailsDir(context),
                    "thumb_${pdfFile.nameWithoutExtension}_${System.currentTimeMillis()}.jpg"
                )
                FileOutputStream(thumbFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
                }
                bitmap.recycle()
                thumbFile.absolutePath
            }.getOrNull()
        }

    /**
     * Writes a standard ISO 32000-1 / PDF 1.4 document embedding compressed JPEG streams (/DCTDecode).
     * Compatible with Android PdfRenderer, Adobe Acrobat, Google Drive PDF Viewer, and JVM tests.
     */
    fun writeJpegPagesToPdf14(
        outputFile: File,
        pages: List<EncodedPdfPageSpec>
    ) {
        require(pages.isNotEmpty()) { "Cannot write a PDF with 0 pages." }

        val bos = ByteArrayOutputStream()
        val offsets = mutableMapOf<Int, Int>()

        fun writeAscii(str: String) {
            bos.write(str.toByteArray(Charsets.ISO_8859_1))
        }

        // PDF 1.4 Header with binary marker comment
        writeAscii("%PDF-1.4\n%\u00E2\u00E3\u00CF\u00D3\n")

        // Object 1: Catalog
        offsets[1] = bos.size()
        writeAscii("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")

        // Object 2: Pages root
        val pageObjIds = pages.indices.map { idx -> 3 + idx * 3 }
        val kidsArray = pageObjIds.joinToString(" ") { "$it 0 R" }
        offsets[2] = bos.size()
        writeAscii("2 0 obj\n<< /Type /Pages /Kids [ $kidsArray ] /Count ${pages.size} >>\nendobj\n")

        // Each page uses 3 objects: Page (3 + i*3), ContentStream (4 + i*3), ImageXObject (5 + i*3)
        pages.forEachIndexed { idx, spec ->
            val pageObjId = 3 + idx * 3
            val contentObjId = 4 + idx * 3
            val imageObjId = 5 + idx * 3

            val drawW = spec.drawRectPt.width()
            val drawH = spec.drawRectPt.height()
            val pdfLeft = spec.drawRectPt.left
            // PDF coordinate system has origin (0,0) at bottom-left
            val pdfBottom = spec.pageHeightPt - spec.drawRectPt.top - drawH

            val contentStream = String.format(
                Locale.US,
                "q\n1 1 1 rg\n0 0 %d %d re f\n%.2f 0 0 %.2f %.2f %.2f cm\n/Im0 Do\nQ\n",
                spec.pageWidthPt,
                spec.pageHeightPt,
                drawW,
                drawH,
                pdfLeft,
                pdfBottom
            )
            val contentBytes = contentStream.toByteArray(Charsets.ISO_8859_1)

            // Page Object
            offsets[pageObjId] = bos.size()
            writeAscii(
                "$pageObjId 0 obj\n" +
                    "<< /Type /Page /Parent 2 0 R /MediaBox [ 0 0 ${spec.pageWidthPt} ${spec.pageHeightPt} ] " +
                    "/Resources << /XObject << /Im0 $imageObjId 0 R >> >> " +
                    "/Contents $contentObjId 0 R >>\n" +
                    "endobj\n"
            )

            // Content Stream Object
            offsets[contentObjId] = bos.size()
            writeAscii("$contentObjId 0 obj\n<< /Length ${contentBytes.size} >>\nstream\n")
            bos.write(contentBytes)
            writeAscii("\nendstream\nendobj\n")

            // JPEG Image XObject (/DCTDecode)
            offsets[imageObjId] = bos.size()
            writeAscii(
                "$imageObjId 0 obj\n" +
                    "<< /Type /XObject /Subtype /Image " +
                    "/Width ${spec.bitmapWidthPx} /Height ${spec.bitmapHeightPx} " +
                    "/ColorSpace /DeviceRGB /BitsPerComponent 8 " +
                    "/Filter /DCTDecode /Length ${spec.jpegBytes.size} >>\n" +
                    "stream\n"
            )
            bos.write(spec.jpegBytes)
            writeAscii("\nendstream\nendobj\n")
        }

        val totalObjects = 2 + pages.size * 3
        val xrefOffset = bos.size()
        writeAscii("xref\n0 ${totalObjects + 1}\n")
        writeAscii("0000000000 65535 f \n")
        for (objId in 1..totalObjects) {
            val offset = offsets[objId] ?: 0
            writeAscii(String.format(Locale.US, "%010d 00000 n \n", offset))
        }

        writeAscii(
            "trailer\n" +
                "<< /Size ${totalObjects + 1} /Root 1 0 R >>\n" +
                "startxref\n" +
                "$xrefOffset\n" +
                "%%EOF\n"
        )

        FileOutputStream(outputFile).use { out ->
            bos.writeTo(out)
        }
    }

    /**
     * Converts multiple image files into a real PDF file with configurable page size,
     * orientation, margins, and image quality.
     */
    suspend fun imagesToPdf(
        context: Context,
        imagePaths: List<String>,
        outputFileName: String,
        pageSize: PdfPageSize = PdfPageSize.A4,
        orientation: PdfOrientation = PdfOrientation.PORTRAIT,
        margin: PdfMargin = PdfMargin.NORMAL,
        qualityPreset: ImageQualityPreset = ImageQualityPreset.HIGH,
        rotationsDegrees: Map<String, Int> = emptyMap(),
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Result<PdfGenerationResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(imagePaths.isNotEmpty()) { "Please select at least one image." }

            val outputFile = FileStorageService.createUniqueDocFile(context, outputFileName, "pdf")
            val encodedPages = mutableListOf<EncodedPdfPageSpec>()

            imagePaths.forEachIndexed { index, path ->
                onProgress(index + 1, imagePaths.size)
                val loaded = ImageProcessingService.loadBitmapSafely(path, qualityPreset.maxDimensionPx)
                    ?: return@forEachIndexed

                val extraRot = rotationsDegrees[path] ?: 0
                val rotatedBitmap = if (extraRot % 360 != 0) {
                    val m = android.graphics.Matrix().apply { postRotate(extraRot.toFloat()) }
                    val r = Bitmap.createBitmap(loaded, 0, 0, loaded.width, loaded.height, m, true)
                    if (r != loaded) loaded.recycle()
                    r
                } else {
                    loaded
                }

                val bmpW = rotatedBitmap.width
                val bmpH = rotatedBitmap.height

                val compressedBytes = ByteArrayOutputStream().use { bos ->
                    rotatedBitmap.compress(Bitmap.CompressFormat.JPEG, qualityPreset.jpegQuality, bos)
                    bos.toByteArray()
                }
                rotatedBitmap.recycle()

                val (pageW, pageH) = resolvePageDimensions(
                    pageSize = pageSize,
                    orientation = orientation,
                    imageW = bmpW,
                    imageH = bmpH
                )

                val pad = margin.paddingPt.toFloat()
                val availW = (pageW - pad * 2f).coerceAtLeast(40f)
                val availH = (pageH - pad * 2f).coerceAtLeast(40f)

                val scale = min(availW / bmpW.toFloat(), availH / bmpH.toFloat())
                val drawW = bmpW * scale
                val drawH = bmpH * scale
                val left = pad + (availW - drawW) / 2f
                val top = pad + (availH - drawH) / 2f

                encodedPages.add(
                    EncodedPdfPageSpec(
                        jpegBytes = compressedBytes,
                        bitmapWidthPx = bmpW,
                        bitmapHeightPx = bmpH,
                        pageWidthPt = pageW,
                        pageHeightPt = pageH,
                        drawRectPt = RectF(left, top, left + drawW, top + drawH)
                    )
                )
            }

            require(encodedPages.isNotEmpty()) { "No valid images could be converted." }

            writeJpegPagesToPdf14(outputFile, encodedPages)

            val thumb = generatePdfThumbnail(context, outputFile) ?: imagePaths.firstOrNull()
            PdfGenerationResult(
                file = outputFile,
                pageCount = encodedPages.size,
                thumbnailPath = thumb
            )
        }
    }

    private fun resolvePageDimensions(
        pageSize: PdfPageSize,
        orientation: PdfOrientation,
        imageW: Int,
        imageH: Int
    ): Pair<Int, Int> {
        if (pageSize == PdfPageSize.ORIGINAL) {
            val maxSide = max(imageW, imageH).toFloat().coerceAtLeast(1f)
            val scale = if (maxSide > 960f) 960f / maxSide else 1f
            val w = (imageW * scale).toInt().coerceAtLeast(200)
            val h = (imageH * scale).toInt().coerceAtLeast(200)
            return if (orientation == PdfOrientation.LANDSCAPE && h > w) Pair(h, w) else Pair(w, h)
        }

        val baseW = pageSize.widthPt
        val baseH = pageSize.heightPt
        return if (orientation == PdfOrientation.PORTRAIT) {
            Pair(baseW, baseH)
        } else {
            Pair(baseH, baseW)
        }
    }

    /**
     * Merges multiple local PDF files into a single PDF file in the exact user-specified order.
     */
    suspend fun mergePdfs(
        context: Context,
        inputPdfPaths: List<String>,
        outputFileName: String,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Result<PdfGenerationResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(inputPdfPaths.size >= 2) { "Please select at least 2 PDF files to merge." }

            var totalPagesToMerge = 0
            for (path in inputPdfPaths) {
                val count = getPdfPageCount(path)
                require(count > 0) {
                    "File '${File(path).name}' is incompatible, password-protected, or corrupted."
                }
                totalPagesToMerge += count
            }

            val outputFile = FileStorageService.createUniqueDocFile(context, outputFileName, "pdf")
            val encodedPages = mutableListOf<EncodedPdfPageSpec>()
            var globalPageNumber = 0

            for (path in inputPdfPaths) {
                val file = File(path)
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        for (pageIdx in 0 until renderer.pageCount) {
                            globalPageNumber++
                            onProgress(globalPageNumber, totalPagesToMerge)

                            renderer.openPage(pageIdx).use { srcPage ->
                                val srcW = srcPage.width.coerceAtLeast(200)
                                val srcH = srcPage.height.coerceAtLeast(200)

                                val renderW = (srcW * 1.5f).toInt().coerceAtMost(1800)
                                val renderH = (srcH * 1.5f).toInt().coerceAtMost(2400)
                                val bmp = Bitmap.createBitmap(renderW, renderH, Bitmap.Config.ARGB_8888)
                                val bmpCanvas = Canvas(bmp)
                                bmpCanvas.drawColor(Color.WHITE)
                                srcPage.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)

                                val jpegBytes = ByteArrayOutputStream().use { bos ->
                                    bmp.compress(Bitmap.CompressFormat.JPEG, 86, bos)
                                    bos.toByteArray()
                                }
                                bmp.recycle()

                                encodedPages.add(
                                    EncodedPdfPageSpec(
                                        jpegBytes = jpegBytes,
                                        bitmapWidthPx = renderW,
                                        bitmapHeightPx = renderH,
                                        pageWidthPt = srcW,
                                        pageHeightPt = srcH,
                                        drawRectPt = RectF(0f, 0f, srcW.toFloat(), srcH.toFloat())
                                    )
                                )
                            }
                        }
                    }
                }
            }

            writeJpegPagesToPdf14(outputFile, encodedPages)

            val thumb = generatePdfThumbnail(context, outputFile)
            PdfGenerationResult(
                file = outputFile,
                pageCount = encodedPages.size,
                thumbnailPath = thumb
            )
        }
    }

    /**
     * Parses and validates page range syntax such as "1-5, 6-10" or "1, 3, 5".
     * Returns 1-based page groups.
     */
    fun parsePageSpecification(
        spec: String,
        totalPages: Int,
        mergeIntoSingleFile: Boolean
    ): Result<List<List<Int>>> = runCatching {
        require(totalPages > 0) { "The selected PDF has no pages." }
        val cleaned = spec.trim()
        require(cleaned.isNotEmpty()) { "Please enter page numbers or ranges (e.g., 1-$totalPages or 1,3)." }

        val tokens = cleaned.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        require(tokens.isNotEmpty()) { "Invalid page specification format." }

        val groups = mutableListOf<List<Int>>()
        for (token in tokens) {
            if (token.contains("-")) {
                val parts = token.split("-").map { it.trim() }
                require(parts.size == 2) { "Invalid range '$token'. Expected format like 1-3." }
                val start = parts[0].toIntOrNull()
                    ?: throw IllegalArgumentException("Invalid page number '${parts[0]}' in '$token'.")
                val end = parts[1].toIntOrNull()
                    ?: throw IllegalArgumentException("Invalid page number '${parts[1]}' in '$token'.")
                require(start in 1..totalPages && end in 1..totalPages) {
                    "Range '$token' is out of bounds. Document has $totalPages pages (valid: 1–$totalPages)."
                }
                require(start <= end) {
                    "Invalid range '$token': start page ($start) must be <= end page ($end)."
                }
                groups.add((start..end).toList())
            } else {
                val pageNum = token.toIntOrNull()
                    ?: throw IllegalArgumentException("'$token' is not a valid page number.")
                require(pageNum in 1..totalPages) {
                    "Page $pageNum is out of bounds. Document has $totalPages pages (valid: 1–$totalPages)."
                }
                groups.add(listOf(pageNum))
            }
        }

        if (mergeIntoSingleFile) {
            val combined = groups.flatten().distinct()
            listOf(combined)
        } else {
            groups
        }
    }

    /**
     * Splits a PDF according to SplitMode and returns all generated PDF files.
     */
    suspend fun splitPdf(
        context: Context,
        sourcePdfPath: String,
        baseOutputName: String,
        splitMode: SplitMode,
        rangeInput: String = "",
        everyNPages: Int = 2,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Result<List<PdfGenerationResult>> = withContext(Dispatchers.IO) {
        runCatching {
            val sourceFile = File(sourcePdfPath)
            require(sourceFile.exists()) { "Source PDF file not found." }
            val totalPages = getPdfPageCount(sourcePdfPath)
            require(totalPages > 0) { "Source PDF could not be opened." }

            val pageGroups: List<List<Int>> = when (splitMode) {
                SplitMode.ALL_PAGES -> (1..totalPages).map { listOf(it) }
                SplitMode.CUSTOM_RANGES -> parsePageSpecification(
                    spec = rangeInput,
                    totalPages = totalPages,
                    mergeIntoSingleFile = false
                ).getOrThrow()
                SplitMode.SELECTED_PAGES -> parsePageSpecification(
                    spec = rangeInput,
                    totalPages = totalPages,
                    mergeIntoSingleFile = true
                ).getOrThrow()
                SplitMode.EVERY_N_PAGES -> {
                    require(everyNPages in 1..totalPages) {
                        "Pages per split ($everyNPages) must be between 1 and $totalPages."
                    }
                    (1..totalPages).chunked(everyNPages)
                }
            }

            val results = mutableListOf<PdfGenerationResult>()
            val cleanBase = baseOutputName.substringBeforeLast('.')

            ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    pageGroups.forEachIndexed { groupIdx, pageNumbers ->
                        onProgress(groupIdx + 1, pageGroups.size)

                        val suffix = when {
                            pageNumbers.size == 1 -> "page_${pageNumbers.first()}"
                            else -> "pages_${pageNumbers.first()}_to_${pageNumbers.last()}"
                        }
                        val outFile = FileStorageService.createUniqueDocFile(
                            context,
                            "${cleanBase}_$suffix.pdf",
                            "pdf"
                        )

                        val encodedPages = mutableListOf<EncodedPdfPageSpec>()
                        pageNumbers.forEach { oneBasedPage ->
                            renderer.openPage(oneBasedPage - 1).use { srcPage ->
                                val w = srcPage.width.coerceAtLeast(200)
                                val h = srcPage.height.coerceAtLeast(200)
                                val renderW = (w * 1.5f).toInt().coerceAtMost(1800)
                                val renderH = (h * 1.5f).toInt().coerceAtMost(2400)

                                val bmp = Bitmap.createBitmap(renderW, renderH, Bitmap.Config.ARGB_8888)
                                val canvas = Canvas(bmp)
                                canvas.drawColor(Color.WHITE)
                                srcPage.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)

                                val jpegBytes = ByteArrayOutputStream().use { bos ->
                                    bmp.compress(Bitmap.CompressFormat.JPEG, 86, bos)
                                    bos.toByteArray()
                                }
                                bmp.recycle()

                                encodedPages.add(
                                    EncodedPdfPageSpec(
                                        jpegBytes = jpegBytes,
                                        bitmapWidthPx = renderW,
                                        bitmapHeightPx = renderH,
                                        pageWidthPt = w,
                                        pageHeightPt = h,
                                        drawRectPt = RectF(0f, 0f, w.toFloat(), h.toFloat())
                                    )
                                )
                            }
                        }

                        writeJpegPagesToPdf14(outFile, encodedPages)

                        val thumb = generatePdfThumbnail(context, outFile)
                        results.add(
                            PdfGenerationResult(
                                file = outFile,
                                pageCount = pageNumbers.size,
                                thumbnailPath = thumb
                            )
                        )
                    }
                }
            }

            results
        }
    }

    /**
     * Real PDF compression using image downsampling and direct /DCTDecode JPEG stream embedding.
     */
    suspend fun compressPdf(
        context: Context,
        sourcePdfPath: String,
        outputFileName: String,
        mode: CompressionMode,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Result<PdfCompressionResult> = withContext(Dispatchers.IO) {
        runCatching {
            val sourceFile = File(sourcePdfPath)
            require(sourceFile.exists() && sourceFile.length() > 0) { "Source PDF file is missing or empty." }
            val originalSize = sourceFile.length()

            val totalPages = getPdfPageCount(sourcePdfPath)
            require(totalPages > 0) { "Unable to read PDF pages for compression." }

            val candidateFile = File(
                FileStorageService.getTempScansDir(context),
                "compressed_candidate_${System.currentTimeMillis()}.pdf"
            )

            val encodedPages = mutableListOf<EncodedPdfPageSpec>()
            ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    for (i in 0 until renderer.pageCount) {
                        onProgress(i + 1, renderer.pageCount)
                        renderer.openPage(i).use { srcPage ->
                            val origW = srcPage.width.coerceAtLeast(200)
                            val origH = srcPage.height.coerceAtLeast(200)

                            val targetW = (origW * mode.renderScale).toInt().coerceIn(180, 1500)
                            val targetH = (origH * mode.renderScale).toInt().coerceIn(220, 2000)

                            val rawBmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                            val rawCanvas = Canvas(rawBmp)
                            rawCanvas.drawColor(Color.WHITE)
                            srcPage.render(rawBmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                            val jpegBytes = ByteArrayOutputStream().use { bos ->
                                rawBmp.compress(Bitmap.CompressFormat.JPEG, mode.jpegQuality, bos)
                                bos.toByteArray()
                            }
                            rawBmp.recycle()

                            encodedPages.add(
                                EncodedPdfPageSpec(
                                    jpegBytes = jpegBytes,
                                    bitmapWidthPx = targetW,
                                    bitmapHeightPx = targetH,
                                    pageWidthPt = origW,
                                    pageHeightPt = origH,
                                    drawRectPt = RectF(0f, 0f, origW.toFloat(), origH.toFloat())
                                )
                            )
                        }
                    }
                }
            }

            writeJpegPagesToPdf14(candidateFile, encodedPages)

            val finalOutputFile = FileStorageService.createUniqueDocFile(context, outputFileName, "pdf")
            val candidateSize = candidateFile.length()

            val couldNotReduce: Boolean
            val finalSize: Long

            if (candidateSize in 1 until originalSize) {
                candidateFile.copyTo(finalOutputFile, overwrite = true)
                candidateFile.delete()
                finalSize = finalOutputFile.length()
                couldNotReduce = false
            } else {
                candidateFile.delete()
                sourceFile.copyTo(finalOutputFile, overwrite = true)
                finalSize = finalOutputFile.length()
                couldNotReduce = true
            }

            val savedPct = if (originalSize > 0 && finalSize < originalSize) {
                (((originalSize - finalSize).toDouble() / originalSize.toDouble()) * 100.0).toInt().coerceIn(1, 98)
            } else {
                0
            }

            val thumb = generatePdfThumbnail(context, finalOutputFile)
            PdfCompressionResult(
                outputFile = finalOutputFile,
                originalSizeBytes = originalSize,
                compressedSizeBytes = finalSize,
                pageCount = totalPages,
                percentageSaved = savedPct,
                couldNotReduceFurther = couldNotReduce,
                thumbnailPath = thumb
            )
        }
    }

    /**
     * Converts a plain text string (TXT) into a paginated, formatted PDF document.
     */
    suspend fun textToPdf(
        context: Context,
        title: String,
        textContent: String,
        outputFileName: String,
        pageSize: PdfPageSize = PdfPageSize.A4
    ): Result<PdfGenerationResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(textContent.isNotBlank()) { "Text content cannot be empty." }
            val pageW = if (pageSize == PdfPageSize.LETTER) 612 else 595
            val pageH = if (pageSize == PdfPageSize.LETTER) 792 else 842
            val scale = 2.0f
            val bmpW = (pageW * scale).toInt()
            val bmpH = (pageH * scale).toInt()
            val margin = 48f * scale
            val contentWidth = bmpW - margin * 2f

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(25, 24, 39)
                textSize = 18f * scale
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(42, 42, 58)
                textSize = 12.5f * scale
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(133, 131, 151)
                textSize = 10f * scale
            }

            val wrappedLines = mutableListOf<String>()
            for (paragraph in textContent.lines()) {
                if (paragraph.isBlank()) {
                    wrappedLines.add("")
                    continue
                }
                val words = paragraph.split(" ")
                var currentLine = ""
                for (word in words) {
                    val testLine = if (currentLine.isEmpty()) word else "$currentLine $word"
                    if (bodyPaint.measureText(testLine) <= contentWidth) {
                        currentLine = testLine
                    } else {
                        if (currentLine.isNotEmpty()) wrappedLines.add(currentLine)
                        currentLine = word
                    }
                }
                if (currentLine.isNotEmpty()) wrappedLines.add(currentLine)
            }

            val lineHeight = 20f * scale
            val outputFile = FileStorageService.createUniqueDocFile(context, outputFileName, "pdf")
            val encodedPages = mutableListOf<EncodedPdfPageSpec>()
            var pageNumber = 1
            var lineIdx = 0

            while (lineIdx < wrappedLines.size || pageNumber == 1) {
                val pageBmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(pageBmp)
                canvas.drawColor(Color.WHITE)

                var y = margin + 16f * scale
                if (pageNumber == 1 && title.isNotBlank()) {
                    canvas.drawText(title.take(55), margin, y, titlePaint)
                    y += 28f * scale
                }

                val maxY = bmpH - margin - 24f * scale
                while (lineIdx < wrappedLines.size && y <= maxY) {
                    canvas.drawText(wrappedLines[lineIdx], margin, y, bodyPaint)
                    y += lineHeight
                    lineIdx++
                }

                canvas.drawText(
                    "Page $pageNumber • Generated by DocuScan",
                    margin,
                    bmpH - 24f * scale,
                    footerPaint
                )

                val jpegBytes = ByteArrayOutputStream().use { bos ->
                    pageBmp.compress(Bitmap.CompressFormat.JPEG, 88, bos)
                    bos.toByteArray()
                }
                pageBmp.recycle()

                encodedPages.add(
                    EncodedPdfPageSpec(
                        jpegBytes = jpegBytes,
                        bitmapWidthPx = bmpW,
                        bitmapHeightPx = bmpH,
                        pageWidthPt = pageW,
                        pageHeightPt = pageH,
                        drawRectPt = RectF(0f, 0f, pageW.toFloat(), pageH.toFloat())
                    )
                )

                if (lineIdx >= wrappedLines.size) break
                pageNumber++
            }

            writeJpegPagesToPdf14(outputFile, encodedPages)

            val thumb = generatePdfThumbnail(context, outputFile)
            PdfGenerationResult(
                file = outputFile,
                pageCount = encodedPages.size,
                thumbnailPath = thumb
            )
        }
    }

    /**
     * Exports every page of a PDF file into high-resolution JPG images inside the managed documents directory.
     */
    suspend fun pdfToImages(
        context: Context,
        sourcePdfPath: String,
        baseName: String,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Result<List<File>> = withContext(Dispatchers.IO) {
        runCatching {
            val totalPages = getPdfPageCount(sourcePdfPath)
            require(totalPages > 0) { "Selected PDF has no readable pages." }
            val cleanBase = baseName.substringBeforeLast('.')
            val createdFiles = mutableListOf<File>()

            for (i in 0 until totalPages) {
                onProgress(i + 1, totalPages)
                val bmp = renderPdfPage(sourcePdfPath, i, scaleFactor = 1.8f)
                    ?: continue
                val imgFile = FileStorageService.createUniqueDocFile(
                    context,
                    "${cleanBase}_page_${i + 1}.jpg",
                    "jpg"
                )
                FileOutputStream(imgFile).use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }
                bmp.recycle()
                createdFiles.add(imgFile)
            }
            require(createdFiles.isNotEmpty()) { "Failed to render PDF pages to images." }
            createdFiles
        }
    }
}
