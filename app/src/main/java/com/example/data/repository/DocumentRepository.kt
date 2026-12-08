package com.example.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.data.local.DocuScanDao
import com.example.data.local.SettingsDataStore
import com.example.data.model.DocCategory
import com.example.data.model.DocFileType
import com.example.data.model.DocumentEntity
import com.example.data.model.OperationHistoryEntity
import com.example.services.FileStorageService
import com.example.services.PdfProcessingService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class DocumentRepository(
    private val dao: DocuScanDao,
    private val settingsDataStore: SettingsDataStore
) {
    val allDocuments: Flow<List<DocumentEntity>> = dao.getAllDocuments()
    val allHistory: Flow<List<OperationHistoryEntity>> = dao.getAllHistory()

    suspend fun getDocumentById(id: Long): DocumentEntity? = dao.getDocumentById(id)

    suspend fun addDocument(
        file: File,
        pageCount: Int,
        category: DocCategory,
        fileType: DocFileType = DocFileType.PDF,
        thumbnailPath: String? = null,
        folderName: String = "General",
        extractedTextPreview: String? = null,
        logToolType: String? = null,
        logDetails: String? = null
    ): DocumentEntity = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val entity = DocumentEntity(
            fileName = file.name,
            filePath = file.absolutePath,
            thumbnailPath = thumbnailPath,
            fileSize = file.length(),
            pageCount = pageCount,
            category = category.name,
            fileType = fileType.name,
            folderName = folderName,
            isStarred = false,
            extractedTextPreview = extractedTextPreview,
            createdAt = now,
            modifiedAt = now
        )
        val newId = dao.insertDocument(entity)
        val savedEntity = entity.copy(id = newId)

        if (logToolType != null) {
            dao.insertHistory(
                OperationHistoryEntity(
                    toolType = logToolType,
                    title = file.name,
                    details = logDetails ?: "${FileStorageService.formatFileSize(file.length())} • $pageCount page(s)",
                    outputDocumentId = newId,
                    outputFilePath = file.absolutePath,
                    timestamp = now
                )
            )
        }
        savedEntity
    }

    suspend fun logOperation(
        toolType: String,
        title: String,
        details: String,
        outputDocId: Long? = null,
        outputPath: String? = null
    ) {
        dao.insertHistory(
            OperationHistoryEntity(
                toolType = toolType,
                title = title,
                details = details,
                outputDocumentId = outputDocId,
                outputFilePath = outputPath
            )
        )
    }

    suspend fun renameDocument(context: Context, doc: DocumentEntity, newRawName: String): Boolean =
        withContext(Dispatchers.IO) {
            val ext = doc.fileName.substringAfterLast('.', "pdf")
            val sanitizedName = FileStorageService.sanitizeFileName(newRawName, ext)
            val oldFile = File(doc.filePath)
            val newFile = if (oldFile.exists()) {
                val target = File(oldFile.parentFile, sanitizedName)
                if (oldFile.renameTo(target)) target else oldFile
            } else {
                oldFile
            }
            val updated = doc.copy(
                fileName = newFile.name,
                filePath = newFile.absolutePath,
                modifiedAt = System.currentTimeMillis()
            )
            dao.updateDocument(updated)
            true
        }

    suspend fun toggleStar(doc: DocumentEntity) {
        dao.setStarred(doc.id, !doc.isStarred)
    }

    suspend fun moveDocumentToFolder(doc: DocumentEntity, folderName: String) {
        dao.moveDocumentToFolder(doc.id, folderName)
    }

    suspend fun deleteDocument(doc: DocumentEntity) = withContext(Dispatchers.IO) {
        runCatching { File(doc.filePath).delete() }
        doc.thumbnailPath?.let { runCatching { File(it).delete() } }
        dao.deleteDocumentById(doc.id)
    }

    suspend fun clearAllHistory() {
        dao.clearAllHistory()
    }

    /**
     * Seeds 3 genuine multi-page PDF documents and 1 OCR text file on first launch
     * so the user can immediately test PDF Reader, Merge, Split, Compress, and bilingual English/Hindi OCR.
     */
    suspend fun ensureSampleDocumentsSeeded(context: Context) = withContext(Dispatchers.IO) {
        val currentSettings = settingsDataStore.settingsFlow.first()
        if (currentSettings.hasSeededSamples || dao.getDocumentCount() > 0) return@withContext

        // 1. Multi-page Enterprise Invoice PDF (3 pages, rich bitmap header so compression saves real bytes)
        val invoiceFile = createSamplePdfOnDisk(
            context = context,
            fileName = "Enterprise_Invoice_Q4_2026.pdf",
            title = "TAX INVOICE & SERVICE STATEMENT",
            subtitle = "Invoice #INV-2026-8841 • Issued Dec 2026",
            accentColor = Color.rgb(103, 80, 216),
            includeHighResBanner = true,
            pages = listOf(
                listOf(
                    "Billed To: Apex Global Logistics Ltd.",
                    "Project: Enterprise Document Digitization Suite",
                    "",
                    "Itemized Breakdown:",
                    "1. High-Speed OCR Processing License (50 Seats)     $1,250.00",
                    "2. Archival PDF/A Conversion & Indexing               $640.00",
                    "3. On-Device Security & Encryption Module             $410.00",
                    "",
                    "Subtotal:                                           $2,300.00",
                    "Tax (0% Exempt Export):                                 $0.00",
                    "Total Due:                                          $2,300.00",
                    "",
                    "Payment Terms: Net 30 Days via Wire Transfer"
                ),
                listOf(
                    "PAGE 2: SERVICE LEVEL AGREEMENT (SLA)",
                    "",
                    "All document scanning, perspective correction, PDF splitting,",
                    "merging, and compression execute 100% locally on the client",
                    "Android device with zero external cloud upload.",
                    "",
                    "Compliance Certifications:",
                    "• ISO/IEC 27001 Local Data Privacy Standard",
                    "• Zero-Telemetry Offline Processing Guarantee",
                    "• Automated Temporary Cache Wipe Support"
                ),
                listOf(
                    "PAGE 3: AUTHORIZATION & SIGN-OFF",
                    "",
                    "Approved By: Victoria Chen, VP of Operations",
                    "Verification Stamp: VERIFIED-DOCUSCAN-2026",
                    "Thank you for choosing DocuScan Professional Toolkit."
                )
            )
        )
        val invoiceThumb = PdfProcessingService.generatePdfThumbnail(context, invoiceFile)
        val invEntity = addDocument(
            file = invoiceFile,
            pageCount = 3,
            category = DocCategory.SCANNED,
            fileType = DocFileType.PDF,
            thumbnailPath = invoiceThumb,
            folderName = "Invoice",
            logToolType = "Scan Document",
            logDetails = "Scanned 3 pages • Auto Enhance filter"
        )
        dao.setStarred(invEntity.id, true)

        // 2. Bilingual Certificate PDF (2 pages with English & Hindi Devanagari text for OCR testing)
        val certFile = createSamplePdfOnDisk(
            context = context,
            fileName = "Bilingual_Certificate_Hindi_EN.pdf",
            title = "CERTIFICATE OF EXCELLENCE / प्रमाण पत्र",
            subtitle = "Bilingual English & Hindi OCR Ready Document",
            accentColor = Color.rgb(36, 168, 121),
            includeHighResBanner = true,
            pages = listOf(
                listOf(
                    "OFFICIAL BILINGUAL RECORD (ENGLISH & HINDI)",
                    "",
                    "This certifies that DocuScan PDF Toolkit provides",
                    "on-device Optical Character Recognition (OCR)",
                    "for both English (Latin) and Hindi (Devanagari).",
                    "",
                    "हिंदी अनुभाग (Hindi Section):",
                    "नमस्ते! यह प्रमाणित किया जाता है कि डॉक्यूस्कैन",
                    "एप्लिकेशन बिना इंटरनेट के हिंदी और अंग्रेजी पाठ",
                    "को सटीक रूप से पहचान सकता है।",
                    "",
                    "Certificate Code: CERT-HI-EN-2026"
                ),
                listOf(
                    "PAGE 2: VERIFICATION NOTES",
                    "",
                    "Open the OCR Text tool and select this PDF",
                    "with 'Hindi (Devanagari + English)' selected",
                    "to extract both scripts locally using ML Kit."
                )
            )
        )
        val certThumb = PdfProcessingService.generatePdfThumbnail(context, certFile)
        addDocument(
            file = certFile,
            pageCount = 2,
            category = DocCategory.IMPORTED_PDF,
            fileType = DocFileType.PDF,
            thumbnailPath = certThumb,
            folderName = "Certificate",
            logToolType = "Import PDF",
            logDetails = "Imported 2-page bilingual English/Hindi PDF"
        )

        // 3. Project Architecture Report PDF (4 pages - great for Split PDF and Merge PDF testing)
        val workFile = createSamplePdfOnDisk(
            context = context,
            fileName = "Product_Architecture_Brief_v2.pdf",
            title = "SYSTEM ARCHITECTURE & ROADMAP",
            subtitle = "Q1 Engineering Specification • 4 Pages",
            accentColor = Color.rgb(2, 119, 189),
            includeHighResBanner = true,
            pages = listOf(
                listOf(
                    "SECTION 1: EXECUTIVE OVERVIEW",
                    "This 4-page engineering brief is ready for testing",
                    "Split PDF (custom ranges 1-2, 3-4 or individual pages),",
                    "Merge PDF, and PDF Compression."
                ),
                listOf(
                    "SECTION 2: IMAGE PIPELINE",
                    "• Sobel Edge Detection & 4-Point Perspective Warp",
                    "• 6 Real-Time ColorMatrix Document Filters",
                    "• Configurable A4, US Letter & Original Page Sizes"
                ),
                listOf(
                    "SECTION 3: PDF ENGINE",
                    "• Multi-PDF Merge with Drag Reordering",
                    "• Range-Validated PDF Splitting",
                    "• Downsampled JPEG Stream PDF Compression"
                ),
                listOf(
                    "SECTION 4: ON-DEVICE PRIVACY",
                    "• 100% Local Processing in Private App Storage",
                    "• Room SQLite Metadata & History Tracking"
                )
            )
        )
        val workThumb = PdfProcessingService.generatePdfThumbnail(context, workFile)
        addDocument(
            file = workFile,
            pageCount = 4,
            category = DocCategory.SCANNED,
            fileType = DocFileType.PDF,
            thumbnailPath = workThumb,
            folderName = "Work",
            logToolType = "Image to PDF",
            logDetails = "Converted 4 pages (A4 Portrait, High Quality)"
        )

        settingsDataStore.markSeeded()
    }

    private fun createSamplePdfOnDisk(
        context: Context,
        fileName: String,
        title: String,
        subtitle: String,
        accentColor: Int,
        includeHighResBanner: Boolean,
        pages: List<List<String>>
    ): File {
        val file = FileStorageService.createUniqueDocFile(context, fileName, "pdf")
        val pageW = 595
        val pageH = 842
        val scale = 2.0f
        val bmpW = (pageW * scale).toInt()
        val bmpH = (pageH * scale).toInt()
        val encodedPages = mutableListOf<com.example.services.EncodedPdfPageSpec>()

        pages.forEachIndexed { index, lines ->
            val pageBmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(pageBmp)
            canvas.drawColor(Color.WHITE)

            if (includeHighResBanner) {
                val bannerH = (115f * scale).toInt()
                val bannerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor }
                canvas.drawRect(0f, 0f, bmpW.toFloat(), bannerH.toFloat(), bannerPaint)

                val decorPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                for (gx in 0 until bmpW step 24) {
                    for (gy in 0 until bannerH step 24) {
                        decorPaint.color = Color.argb(38, (gx * 7) % 255, (gy * 11) % 255, 255)
                        canvas.drawCircle(gx.toFloat(), gy.toFloat(), 8f, decorPaint)
                    }
                }
                val bannerTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = 21f * scale
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val bannerSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(230, 255, 255, 255)
                    textSize = 13f * scale
                }
                canvas.drawText(title, 32f * scale, 52f * scale, bannerTitlePaint)
                canvas.drawText("$subtitle • Page ${index + 1} of ${pages.size}", 32f * scale, 82f * scale, bannerSubPaint)
            }

            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(30, 30, 46)
                textSize = 15f * scale
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(25, 24, 39)
                textSize = 16.5f * scale
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }

            var y = 175f * scale
            for (line in lines) {
                val paintToUse = if (line == line.uppercase() && line.length > 4) boldPaint else bodyPaint
                canvas.drawText(line, 48f * scale, y, paintToUse)
                y += 28f * scale
            }

            val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(133, 131, 151)
                textSize = 11f * scale
            }
            canvas.drawText(
                "DocuScan PDF Toolkit • Page ${index + 1} of ${pages.size} • Offline Verified",
                48f * scale,
                (pageH - 36f) * scale,
                footerPaint
            )

            val jpegBytes = java.io.ByteArrayOutputStream().use { bos ->
                pageBmp.compress(Bitmap.CompressFormat.JPEG, 94, bos)
                bos.toByteArray()
            }
            pageBmp.recycle()

            encodedPages.add(
                com.example.services.EncodedPdfPageSpec(
                    jpegBytes = jpegBytes,
                    bitmapWidthPx = bmpW,
                    bitmapHeightPx = bmpH,
                    pageWidthPt = pageW,
                    pageHeightPt = pageH,
                    drawRectPt = RectF(0f, 0f, pageW.toFloat(), pageH.toFloat())
                )
            )
        }

        PdfProcessingService.writeJpegPagesToPdf14(file, encodedPages)
        return file
    }
}
