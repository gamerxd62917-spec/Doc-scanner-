package com.example.ui.screens.ocr

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.DocCategory
import com.example.data.model.DocFileType
import com.example.data.model.OcrLanguage
import com.example.services.FileStorageService
import com.example.services.ImageProcessingService
import com.example.services.OcrService
import com.example.services.PdfProcessingService
import com.example.ui.components.ProcessingProgressDialog
import com.example.ui.viewmodel.DocuScanViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class OcrSourceType {
    IMAGE_FILE,
    PDF_FILE,
    TXT_FILE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OcrScreen(
    viewModel: DocuScanViewModel,
    preselectedDocId: Long? = null,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val allDocs by viewModel.documents.collectAsState()
    val userSettings by viewModel.settings.collectAsState()

    var selectedLanguage by remember(userSettings.defaultOcrLanguage) {
        mutableStateOf(userSettings.defaultOcrLanguage)
    }

    var sourcePath by remember { mutableStateOf<String?>(null) }
    var sourceName by remember { mutableStateOf("") }
    var sourceType by remember { mutableStateOf(OcrSourceType.PDF_FILE) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }

    var extractedText by remember { mutableStateOf("") }
    var blocksRecognized by remember { mutableIntStateOf(0) }
    var pagesProcessed by remember { mutableIntStateOf(0) }
    var outputName by remember {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
        mutableStateOf("OCR_Extracted_$stamp")
    }

    var showLibraryPicker by remember { mutableStateOf(false) }
    var isProcessing by remember { mutableStateOf(false) }
    var curPage by remember { mutableIntStateOf(0) }
    var totPage by remember { mutableIntStateOf(0) }

    fun loadSource(path: String, name: String, type: OcrSourceType) {
        scope.launch {
            sourcePath = path
            sourceName = name
            sourceType = type
            outputName = "${name.substringBeforeLast('.')}_OCR"

            if (type == OcrSourceType.TXT_FILE) {
                val txt = withContext(Dispatchers.IO) {
                    runCatching { File(path).readText() }.getOrDefault("")
                }
                extractedText = txt
                previewBitmap = null
            } else if (type == OcrSourceType.IMAGE_FILE) {
                previewBitmap = ImageProcessingService.loadBitmapSafely(path, 1400)
            } else {
                previewBitmap = PdfProcessingService.renderPdfPage(path, 0, scaleFactor = 1.4f)
            }
        }
    }

    fun executeOcr() {
        val path = sourcePath ?: return
        scope.launch {
            isProcessing = true
            curPage = 0
            totPage = 0

            val result = when (sourceType) {
                OcrSourceType.IMAGE_FILE -> {
                    OcrService.extractTextFromImageFile(path, selectedLanguage)
                }
                OcrSourceType.PDF_FILE -> {
                    OcrService.extractTextFromPdf(path, selectedLanguage) { cur, tot ->
                        curPage = cur
                        totPage = tot
                    }
                }
                OcrSourceType.TXT_FILE -> {
                    val txt = withContext(Dispatchers.IO) { runCatching { File(path).readText() }.getOrDefault("") }
                    Result.success(
                        com.example.services.OcrResult(
                            fullText = txt,
                            blockCount = txt.lines().size,
                            pageCountProcessed = 1,
                            languageUsed = selectedLanguage
                        )
                    )
                }
            }

            isProcessing = false
            result.onSuccess { ocrRes ->
                extractedText = ocrRes.fullText.ifBlank {
                    "No readable text was detected on this page. Try adjusting image contrast or switching OCR language."
                }
                blocksRecognized = ocrRes.blockCount
                pagesProcessed = ocrRes.pageCountProcessed
                viewModel.repository.logOperation(
                    toolType = "OCR Text",
                    title = sourceName,
                    details = "Extracted ${ocrRes.blockCount} text block(s) across ${ocrRes.pageCountProcessed} page(s) (${selectedLanguage.label})"
                )
            }.onFailure { err ->
                viewModel.showToast("OCR Error: ${err.localizedMessage}")
            }
        }
    }

    LaunchedEffect(preselectedDocId, allDocs) {
        if (sourcePath == null) {
            val initialDoc = if (preselectedDocId != null) {
                allDocs.find { it.id == preselectedDocId }
            } else {
                // Prefer the bilingual Hindi/English certificate PDF if available
                allDocs.find { it.fileName.contains("Bilingual", ignoreCase = true) }
                    ?: allDocs.firstOrNull()
            }
            if (initialDoc != null && File(initialDoc.filePath).exists()) {
                val type = if (initialDoc.fileType == DocFileType.TXT.name) {
                    OcrSourceType.TXT_FILE
                } else {
                    OcrSourceType.PDF_FILE
                }
                if (initialDoc.fileName.contains("Hindi", ignoreCase = true)) {
                    selectedLanguage = OcrLanguage.HINDI
                }
                loadSource(initialDoc.filePath, initialDoc.fileName, type)
            }
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val file = FileStorageService.copyUriToTempFile(context, uri, "ocr_img")
                if (file != null) {
                    val name = FileStorageService.getDisplayName(context, uri) ?: file.name
                    loadSource(file.absolutePath, name, OcrSourceType.IMAGE_FILE)
                }
            }
        }
    }

    if (isProcessing) {
        ProcessingProgressDialog(
            title = "ML Kit On-Device OCR",
            subtitle = "Recognizing ${selectedLanguage.label} text locally...",
            currentStep = curPage,
            totalSteps = totPage
        )
    }

    if (showLibraryPicker) {
        AlertDialog(
            onDismissRequest = { showLibraryPicker = false },
            title = { Text("Select Document for OCR") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    allDocs.filter { File(it.filePath).exists() }.forEach { doc ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    showLibraryPicker = false
                                    val type = if (doc.fileType == DocFileType.TXT.name) {
                                        OcrSourceType.TXT_FILE
                                    } else {
                                        OcrSourceType.PDF_FILE
                                    }
                                    loadSource(doc.filePath, doc.fileName, type)
                                }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (doc.fileType == DocFileType.PDF.name) Icons.Default.PictureAsPdf else Icons.Default.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(doc.fileName, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text(
                                    "${doc.pageCount} page(s) • ${FileStorageService.formatFileSize(doc.fileSize)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLibraryPicker = false }) { Text("Close") }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "OCR Text Extraction",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "On-Device Google ML Kit (English & Hindi)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Source selection buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        imagePicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Gallery")
                }

                OutlinedButton(
                    onClick = { showLibraryPicker = true },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.LibraryBooks, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("PDF Library")
                }

                OutlinedButton(
                    onClick = {
                        scope.launch {
                            val bilingualImg = ImageProcessingService.createRealisticDocumentCaptureFile(context, 1)
                            selectedLanguage = OcrLanguage.HINDI
                            loadSource(bilingualImg.absolutePath, "Bilingual_EN_Hindi_Scan.jpg", OcrSourceType.IMAGE_FILE)
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("ocr_sample_bilingual_btn")
                ) {
                    Text("EN/HI Demo")
                }
            }

            // Language Selection Chips (English vs Hindi/Devanagari)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Default.Translate,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Recognition Script / Language",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OcrLanguage.entries.forEach { lang ->
                            FilterChip(
                                selected = selectedLanguage == lang,
                                onClick = { selectedLanguage = lang },
                                label = { Text(lang.label) }
                            )
                        }
                    }
                }
            }

            // Image / Document Preview Card + Extract Text Button
            if (sourcePath != null) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = sourceName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = sourceType.name.substringBefore('_'),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        if (previewBitmap != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(210.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    bitmap = previewBitmap!!.asImageBitmap(),
                                    contentDescription = "Document preview for OCR",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(8.dp)
                                )
                            }
                        }

                        Button(
                            onClick = { executeOcr() },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("ocr_extract_btn")
                        ) {
                            Icon(Icons.Default.DocumentScanner, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Extract Text (${selectedLanguage.label})",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Extracted Text Editor & Action Buttons (Copy, Share, Save as TXT, Save as PDF)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Extracted Text Editor",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (extractedText.isNotBlank()) {
                            val wordCount = extractedText.split(Regex("\\s+")).count { it.isNotBlank() }
                            Text(
                                text = "$wordCount words • $blocksRecognized blocks",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    OutlinedTextField(
                        value = extractedText,
                        onValueChange = { extractedText = it },
                        placeholder = {
                            Text("Tap 'Extract Text' above to run on-device ML Kit OCR on your image or PDF pages...")
                        },
                        minLines = 7,
                        maxLines = 15,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ocr_result_editor")
                    )

                    OutlinedTextField(
                        value = outputName,
                        onValueChange = { outputName = it },
                        label = { Text("Save Filename") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (extractedText.isBlank()) return@OutlinedButton
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("DocuScan OCR", extractedText))
                                viewModel.showToast("Copied extracted text to clipboard")
                            },
                            enabled = extractedText.isNotBlank(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ocr_copy_btn")
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Copy")
                        }

                        OutlinedButton(
                            onClick = {
                                if (extractedText.isBlank()) return@OutlinedButton
                                FileStorageService.shareText(context, outputName, extractedText)
                            },
                            enabled = extractedText.isNotBlank(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Share")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                if (extractedText.isBlank()) return@Button
                                scope.launch {
                                    val txtFile = withContext(Dispatchers.IO) {
                                        val file = FileStorageService.createUniqueDocFile(
                                            context,
                                            outputName.ifBlank { "OCR_Text" },
                                            "txt"
                                        )
                                        file.writeText(extractedText)
                                        file
                                    }
                                    viewModel.repository.addDocument(
                                        file = txtFile,
                                        pageCount = 1,
                                        category = DocCategory.OCR_TEXT,
                                        fileType = DocFileType.TXT,
                                        folderName = userSettings.defaultFolder,
                                        extractedTextPreview = extractedText.take(250),
                                        logToolType = "Save OCR TXT",
                                        logDetails = "Saved OCR text as ${txtFile.name}"
                                    )
                                    viewModel.showToast("Saved ${txtFile.name} to Documents")
                                }
                            },
                            enabled = extractedText.isNotBlank(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ocr_save_txt_btn")
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Save as TXT")
                        }

                        Button(
                            onClick = {
                                if (extractedText.isBlank()) return@Button
                                scope.launch {
                                    val pdfRes = PdfProcessingService.textToPdf(
                                        context = context,
                                        title = outputName,
                                        textContent = extractedText,
                                        outputFileName = outputName.ifBlank { "OCR_Document" },
                                        pageSize = userSettings.defaultPageSize
                                    )
                                    pdfRes.onSuccess { gen ->
                                        val doc = viewModel.repository.addDocument(
                                            file = gen.file,
                                            pageCount = gen.pageCount,
                                            category = DocCategory.OCR_TEXT,
                                            fileType = DocFileType.PDF,
                                            thumbnailPath = gen.thumbnailPath,
                                            folderName = userSettings.defaultFolder,
                                            extractedTextPreview = extractedText.take(250),
                                            logToolType = "Export OCR PDF",
                                            logDetails = "Exported OCR text to ${gen.file.name}"
                                        )
                                        viewModel.showToast("Exported ${doc.fileName}")
                                        viewModel.openDocument(doc)
                                    }
                                }
                            },
                            enabled = extractedText.isNotBlank(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Export PDF")
                        }
                    }
                }
            }
        }
    }
}
