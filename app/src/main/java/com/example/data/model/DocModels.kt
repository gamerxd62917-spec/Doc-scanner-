package com.example.data.model

import android.graphics.PointF
import androidx.room.Entity
import androidx.room.PrimaryKey

enum class DocCategory(val label: String) {
    SCANNED("Scanned"),
    IMPORTED_PDF("Imported PDF"),
    IMAGE_TO_PDF("Image to PDF"),
    MERGED_PDF("Merged PDF"),
    SPLIT_PDF("Split PDF"),
    COMPRESSED_PDF("Compressed"),
    OCR_TEXT("OCR Text"),
    CONVERTED("Converted")
}

enum class DocFileType(val badge: String, val extension: String) {
    PDF("PDF", "pdf"),
    TXT("TXT", "txt"),
    IMAGE("IMG", "jpg")
}

enum class PdfPageSize(val label: String, val widthPt: Int, val heightPt: Int) {
    A4("A4 (210 × 297 mm)", 595, 842),
    LETTER("US Letter (8.5 × 11 in)", 612, 792),
    ORIGINAL("Original Image Size", 0, 0)
}

enum class PdfOrientation(val label: String) {
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape")
}

enum class PdfMargin(val label: String, val paddingPt: Int) {
    NONE("No Margin", 0),
    SMALL("Small (12 pt)", 12),
    NORMAL("Normal (28 pt)", 28),
    LARGE("Large (48 pt)", 48)
}

enum class ImageQualityPreset(val label: String, val jpegQuality: Int, val maxDimensionPx: Int) {
    LOW("Low (Fast / Compact)", 55, 1200),
    MEDIUM("Medium (Balanced)", 75, 1600),
    HIGH("High (Recommended)", 88, 2200),
    ORIGINAL("Maximum (Lossless Scale)", 96, 3000)
}

enum class CompressionMode(
    val label: String,
    val subtitle: String,
    val renderScale: Float,
    val jpegQuality: Int
) {
    LOW(
        label = "Low Compression",
        subtitle = "High visual quality, moderate file size reduction (~150 DPI)",
        renderScale = 1.35f,
        jpegQuality = 78
    ),
    RECOMMENDED(
        label = "Recommended Compression",
        subtitle = "Optimal balance of sharp text & smaller file size (~110 DPI)",
        renderScale = 1.0f,
        jpegQuality = 60
    ),
    HIGH(
        label = "High Compression",
        subtitle = "Maximum size reduction for email & archival (~75 DPI)",
        renderScale = 0.72f,
        jpegQuality = 42
    )
}

enum class ScanFilter(val label: String) {
    ORIGINAL("Original"),
    AUTO_ENHANCE("Auto Enhance"),
    DOCUMENT("Document"),
    BLACK_AND_WHITE("B&W Crisp"),
    GRAYSCALE("Grayscale"),
    COLOR("Vivid Color")
}

enum class OcrLanguage(val label: String, val code: String) {
    ENGLISH("English (Latin)", "en"),
    HINDI("Hindi (Devanagari + English)", "hi")
}

enum class DocSortOption(val label: String) {
    DATE_DESC("Date Modified"),
    NAME_ASC("Name (A–Z)"),
    SIZE_DESC("File Size"),
    TYPE_ASC("File Type")
}

enum class SplitMode(val label: String, val description: String) {
    ALL_PAGES("Split All Pages Individually", "Creates a separate 1-page PDF for every page"),
    CUSTOM_RANGES("Custom Page Ranges", "e.g. 1-3, 4-6 (each range becomes a PDF)"),
    SELECTED_PAGES("Extract Selected Pages", "e.g. 1, 3, 5 into a single extracted PDF"),
    EVERY_N_PAGES("Split Every N Pages", "Chunk document into fixed N-page files")
}

@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileName: String,
    val filePath: String,
    val thumbnailPath: String? = null,
    val fileSize: Long,
    val pageCount: Int = 1,
    val category: String = DocCategory.SCANNED.name,
    val fileType: String = DocFileType.PDF.name,
    val folderName: String = "General",
    val isStarred: Boolean = false,
    val extractedTextPreview: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val modifiedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "operation_history")
data class OperationHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val toolType: String,
    val title: String,
    val details: String,
    val outputDocumentId: Long? = null,
    val outputFilePath: String? = null,
    val status: String = "SUCCESS",
    val timestamp: Long = System.currentTimeMillis()
)

data class ScannedPageDraft(
    val id: String,
    val originalPath: String,
    val processedPath: String,
    val filter: ScanFilter = ScanFilter.AUTO_ENHANCE,
    val rotationDegrees: Int = 0,
    // Normalized corner points (0f..1f) in clockwise order: top-left, top-right, bottom-right, bottom-left
    val cropCorners: List<PointF> = listOf(
        PointF(0.05f, 0.05f),
        PointF(0.95f, 0.05f),
        PointF(0.95f, 0.95f),
        PointF(0.05f, 0.95f)
    ),
    val isAutoEdgeDetected: Boolean = false
)

data class PdfInputFileItem(
    val id: String,
    val displayName: String,
    val localPath: String,
    val fileSize: Long,
    val pageCount: Int,
    val thumbnailPath: String? = null
)
