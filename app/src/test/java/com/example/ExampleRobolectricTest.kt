package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.DocuScanDatabase
import com.example.data.model.DocCategory
import com.example.data.model.DocFileType
import com.example.data.model.DocumentEntity
import com.example.data.model.ImageQualityPreset
import com.example.data.model.PdfMargin
import com.example.data.model.PdfOrientation
import com.example.data.model.PdfPageSize
import com.example.data.model.ScanFilter
import com.example.services.ImageProcessingService
import com.example.services.PdfProcessingService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `verify app name is DocuScan`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("DocuScan", appName)
    }

    @Test
    fun `verify image filters and perspective crop pipeline`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sampleFile = ImageProcessingService.createRealisticDocumentCaptureFile(context, 1)
        assertTrue("Sample scan image should exist", sampleFile.exists() && sampleFile.length() > 0)

        val bmp = ImageProcessingService.loadBitmapSafely(sampleFile.absolutePath, 1024)
        assertNotNull("Loaded bitmap should not be null", bmp)

        val (corners, _) = ImageProcessingService.detectDocumentEdges(bmp!!)
        assertEquals(4, corners.size)

        val warped = ImageProcessingService.cropAndPerspectiveTransform(
            source = bmp,
            normalizedCorners = listOf(
                PointF(0.05f, 0.05f),
                PointF(0.95f, 0.05f),
                PointF(0.95f, 0.95f),
                PointF(0.05f, 0.95f)
            ),
            rotationDegrees = 90
        )
        assertTrue(warped.width > 100 && warped.height > 100)

        ScanFilter.entries.forEach { filter ->
            val filtered = ImageProcessingService.applyFilter(warped, filter)
            assertEquals(warped.width, filtered.width)
            assertEquals(warped.height, filtered.height)
            filtered.recycle()
        }
        warped.recycle()
        bmp.recycle()
    }

    @Test
    fun `verify real image-to-pdf and txt-to-pdf generation`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val page1 = ImageProcessingService.createRealisticDocumentCaptureFile(context, 1)
        val page2 = ImageProcessingService.createRealisticDocumentCaptureFile(context, 2)

        val pdfResult = PdfProcessingService.imagesToPdf(
            context = context,
            imagePaths = listOf(page1.absolutePath, page2.absolutePath),
            outputFileName = "Test_MultiPage_Scan.pdf",
            pageSize = PdfPageSize.A4,
            orientation = PdfOrientation.PORTRAIT,
            margin = PdfMargin.NORMAL,
            qualityPreset = ImageQualityPreset.HIGH
        ).getOrThrow()

        assertTrue("Generated PDF must exist and have non-zero size", pdfResult.file.exists() && pdfResult.file.length() > 500)
        assertEquals(2, pdfResult.pageCount)

        val txtPdf = PdfProcessingService.textToPdf(
            context = context,
            title = "Unit Test Document",
            textContent = "Line 1: DocuScan PDF Toolkit.\nLine 2: Real TXT to PDF generation test.",
            outputFileName = "Txt_Output.pdf",
            pageSize = PdfPageSize.LETTER
        ).getOrThrow()

        assertTrue(txtPdf.file.exists() && txtPdf.file.length() > 200)
        assertEquals(1, txtPdf.pageCount)
    }

    @Test
    fun `verify page range parser and validation for Split PDF`() {
        val validRanges = PdfProcessingService.parsePageSpecification(
            spec = "1-2, 3-4",
            totalPages = 4,
            mergeIntoSingleFile = false
        )
        assertTrue(validRanges.isSuccess)
        assertEquals(listOf(listOf(1, 2), listOf(3, 4)), validRanges.getOrNull())

        val validSelected = PdfProcessingService.parsePageSpecification(
            spec = "1, 3, 4",
            totalPages = 4,
            mergeIntoSingleFile = true
        )
        assertTrue(validSelected.isSuccess)
        assertEquals(listOf(listOf(1, 3, 4)), validSelected.getOrNull())

        val outOfBounds = PdfProcessingService.parsePageSpecification(
            spec = "1-8",
            totalPages = 4,
            mergeIntoSingleFile = false
        )
        assertFalse("Range exceeding totalPages must fail validation", outOfBounds.isSuccess)
    }

    @Test
    fun `verify Room SQLite document CRUD operations`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, DocuScanDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dao = db.dao()

        val id = dao.insertDocument(
            DocumentEntity(
                fileName = "Contract_2026.pdf",
                filePath = "/tmp/Contract_2026.pdf",
                fileSize = 48120L,
                pageCount = 3,
                category = DocCategory.SCANNED.name,
                fileType = DocFileType.PDF.name,
                folderName = "Work"
            )
        )

        dao.setStarred(id, true)
        dao.renameDocument(id, "Contract_Signed_2026.pdf")
        dao.moveDocumentToFolder(id, "Invoice")

        val loaded = dao.getDocumentById(id)
        assertNotNull(loaded)
        assertEquals("Contract_Signed_2026.pdf", loaded?.fileName)
        assertEquals("Invoice", loaded?.folderName)
        assertTrue(loaded?.isStarred == true)

        dao.deleteDocumentById(id)
        assertEquals(0, dao.getAllDocuments().first().size)
        db.close()
    }
}
