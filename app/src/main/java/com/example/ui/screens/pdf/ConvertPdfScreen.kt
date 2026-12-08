package com.example.ui.screens.pdf

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.DocCategory
import com.example.data.model.DocFileType
import com.example.services.FileStorageService
import com.example.services.PdfProcessingService
import com.example.ui.components.ProcessingProgressDialog
import com.example.ui.viewmodel.ActiveScreen
import com.example.ui.viewmodel.DocuScanViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConvertPdfScreen(
    viewModel: DocuScanViewModel,
    initialMode: Int = 0,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val allDocs by viewModel.documents.collectAsState()
    val userSettings by viewModel.settings.collectAsState()

    // 0 = TXT to PDF, 1 = PDF to Images, 2 = Quick links to Image-to-PDF & PDF-to-Text (OCR)
    var activeTab by remember { mutableIntStateOf(initialMode) }

    // TXT to PDF states
    var txtTitle by remember { mutableStateOf("Executive Meeting Notes") }
    var txtContent by remember {
        mutableStateOf(
            "DocuScan TXT to PDF Conversion\n\n" +
                "1. Overview\n" +
                "You can type, paste, or import any .txt file from your device and convert it into a multi-page A4 or US Letter PDF document.\n\n" +
                "2. Key Features\n" +
                "• Automatic word wrapping and multi-page pagination\n" +
                "• Offline-first processing in private storage\n" +
                "• Standard PDF output readable by any PDF viewer"
        )
    }
    var txtOutputName by remember { mutableStateOf("Converted_Text_Document") }

    // PDF to Images states
    var selectedPdfPath by remember {
        mutableStateOf(allDocs.firstOrNull { it.fileType == DocFileType.PDF.name }?.filePath)
    }
    var selectedPdfName by remember {
        mutableStateOf(allDocs.firstOrNull { it.fileType == DocFileType.PDF.name }?.fileName ?: "")
    }
    var showPdfPicker by remember { mutableStateOf(false) }
    val exportedImageFiles = remember { mutableStateListOf<File>() }

    var isProcessing by remember { mutableStateOf(false) }
    var curStep by remember { mutableIntStateOf(0) }
    var totStep by remember { mutableIntStateOf(0) }

    val txtFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val content = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull()
                }
                if (!content.isNullOrBlank()) {
                    txtContent = content
                    val name = FileStorageService.getDisplayName(context, uri)?.substringBeforeLast('.')
                    if (!name.isNullOrBlank()) {
                        txtTitle = name
                        txtOutputName = "${name}_PDF"
                    }
                } else {
                    viewModel.showToast("Selected text file was empty or unreadable.")
                }
            }
        }
    }

    if (isProcessing) {
        ProcessingProgressDialog(
            title = "Converting Document",
            subtitle = "Processing conversion...",
            currentStep = curStep,
            totalSteps = totStep
        )
    }

    if (showPdfPicker) {
        val pdfDocs = allDocs.filter { it.fileType == DocFileType.PDF.name && File(it.filePath).exists() }
        AlertDialog(
            onDismissRequest = { showPdfPicker = false },
            title = { Text("Select PDF to Convert to Images") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    pdfDocs.forEach { doc ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    selectedPdfPath = doc.filePath
                                    selectedPdfName = doc.fileName
                                    exportedImageFiles.clear()
                                    showPdfPicker = false
                                }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = Color(0xFFE35B68))
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(doc.fileName, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text(
                                    "${doc.pageCount} pages",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPdfPicker = false }) { Text("Close") }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Convert PDF Toolkit",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "TXT to PDF • PDF to Images • Image to PDF • PDF to Text",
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
            // Conversion Tool Selector Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    label = { Text("TXT to PDF") },
                    leadingIcon = { Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
                FilterChip(
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    label = { Text("PDF to Images") },
                    leadingIcon = { Icon(Icons.Default.Collections, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
                FilterChip(
                    selected = false,
                    onClick = { viewModel.navigateTo(ActiveScreen.ImageToPdf) },
                    label = { Text("Image to PDF →") },
                    leadingIcon = { Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
                FilterChip(
                    selected = false,
                    onClick = { viewModel.navigateTo(ActiveScreen.OcrText()) },
                    label = { Text("PDF to Text (OCR) →") },
                    leadingIcon = { Icon(Icons.Default.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
            }

            if (activeTab == 0) {
                // TXT to PDF Converter
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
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
                                text = "Convert Plain Text (TXT) to PDF",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            OutlinedButton(
                                onClick = { txtFilePicker.launch(arrayOf("text/plain")) }
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Import .TXT")
                            }
                        }

                        OutlinedTextField(
                            value = txtTitle,
                            onValueChange = { txtTitle = it },
                            label = { Text("Document Header Title") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = txtContent,
                            onValueChange = { txtContent = it },
                            label = { Text("Text Content") },
                            minLines = 7,
                            maxLines = 14,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("txt_to_pdf_input")
                        )

                        OutlinedTextField(
                            value = txtOutputName,
                            onValueChange = { txtOutputName = it },
                            label = { Text("Output PDF Filename") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Button(
                            onClick = {
                                scope.launch {
                                    isProcessing = true
                                    curStep = 0
                                    totStep = 0
                                    val res = PdfProcessingService.textToPdf(
                                        context = context,
                                        title = txtTitle,
                                        textContent = txtContent,
                                        outputFileName = txtOutputName.ifBlank { "Text_Document" },
                                        pageSize = userSettings.defaultPageSize
                                    )
                                    isProcessing = false
                                    res.onSuccess { generated ->
                                        val saved = viewModel.repository.addDocument(
                                            file = generated.file,
                                            pageCount = generated.pageCount,
                                            category = DocCategory.CONVERTED,
                                            fileType = DocFileType.PDF,
                                            thumbnailPath = generated.thumbnailPath,
                                            folderName = userSettings.defaultFolder,
                                            logToolType = "TXT to PDF",
                                            logDetails = "Converted text to ${generated.pageCount}-page PDF"
                                        )
                                        viewModel.showToast("Created ${saved.fileName}")
                                        viewModel.openDocument(saved)
                                    }.onFailure { err ->
                                        viewModel.showToast("Failed: ${err.localizedMessage}")
                                    }
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("txt_to_pdf_convert_btn")
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Convert TXT to PDF", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                // PDF to Images Converter
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Convert PDF Pages to JPG Images",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (selectedPdfName.isNotBlank()) "Selected: $selectedPdfName" else "Select a PDF file",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            OutlinedButton(onClick = { showPdfPicker = true }) {
                                Icon(Icons.Default.LibraryBooks, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Change PDF")
                            }
                        }

                        Button(
                            onClick = {
                                val path = selectedPdfPath ?: return@Button
                                scope.launch {
                                    isProcessing = true
                                    curStep = 0
                                    totStep = PdfProcessingService.getPdfPageCount(path).coerceAtLeast(1)
                                    val res = PdfProcessingService.pdfToImages(
                                        context = context,
                                        sourcePdfPath = path,
                                        baseName = selectedPdfName.ifBlank { "PDF_Page" }
                                    ) { cur, tot ->
                                        curStep = cur
                                        totStep = tot
                                    }
                                    isProcessing = false
                                    res.onSuccess { files ->
                                        exportedImageFiles.clear()
                                        exportedImageFiles.addAll(files)
                                        viewModel.repository.logOperation(
                                            toolType = "PDF to Images",
                                            title = selectedPdfName,
                                            details = "Exported ${files.size} high-res JPG page image(s)"
                                        )
                                        viewModel.showToast("Exported ${files.size} page image(s)")
                                    }.onFailure { err ->
                                        viewModel.showToast("Error: ${err.localizedMessage}")
                                    }
                                }
                            },
                            enabled = selectedPdfPath != null,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("pdf_to_images_btn")
                        ) {
                            Icon(Icons.Default.Collections, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Render PDF Pages to Images", fontWeight = FontWeight.Bold)
                        }

                        if (exportedImageFiles.isNotEmpty()) {
                            Text(
                                text = "Rendered Page Images (${exportedImageFiles.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            exportedImageFiles.forEachIndexed { idx, imgFile ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    AsyncImage(
                                        model = imgFile,
                                        contentDescription = imgFile.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Page ${idx + 1}: ${imgFile.name}", fontWeight = FontWeight.Medium)
                                        Text(
                                            FileStorageService.formatFileSize(imgFile.length()),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            FileStorageService.shareFile(context, imgFile.absolutePath, "image/jpeg")
                                        }
                                    ) {
                                        Icon(Icons.Default.Share, contentDescription = "Share image")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
