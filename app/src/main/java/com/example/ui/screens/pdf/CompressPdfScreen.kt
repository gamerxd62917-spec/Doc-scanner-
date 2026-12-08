package com.example.ui.screens.pdf

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.CompressionMode
import com.example.data.model.DocCategory
import com.example.data.model.DocFileType
import com.example.data.model.DocumentEntity
import com.example.services.FileStorageService
import com.example.services.PdfCompressionResult
import com.example.services.PdfProcessingService
import com.example.ui.components.ProcessingProgressDialog
import com.example.ui.viewmodel.DocuScanViewModel
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompressPdfScreen(
    viewModel: DocuScanViewModel,
    preselectedDocId: Long? = null,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val allDocs by viewModel.documents.collectAsState()
    val userSettings by viewModel.settings.collectAsState()

    var selectedPath by remember { mutableStateOf<String?>(null) }
    var selectedName by remember { mutableStateOf("") }
    var originalSizeBytes by remember { mutableLongStateOf(0L) }
    var pageCount by remember { mutableIntStateOf(0) }

    var selectedMode by remember(userSettings.defaultCompressionMode) {
        mutableStateOf(userSettings.defaultCompressionMode)
    }
    var outputFileName by remember { mutableStateOf("Compressed_Document") }
    var showLibraryPicker by remember { mutableStateOf(false) }

    var isCompressing by remember { mutableStateOf(false) }
    var curPage by remember { mutableIntStateOf(0) }
    var totPage by remember { mutableIntStateOf(0) }

    var compressionResult by remember { mutableStateOf<PdfCompressionResult?>(null) }
    var savedCompressedDoc by remember { mutableStateOf<DocumentEntity?>(null) }

    fun loadSourcePdf(path: String, name: String) {
        val file = File(path)
        if (!file.exists()) return
        val count = PdfProcessingService.getPdfPageCount(path)
        if (count <= 0) {
            viewModel.showToast("Selected PDF cannot be read.")
            return
        }
        selectedPath = path
        selectedName = name
        originalSizeBytes = file.length()
        pageCount = count
        outputFileName = "${name.substringBeforeLast('.')}_compressed"
        compressionResult = null
        savedCompressedDoc = null
    }

    LaunchedEffect(preselectedDocId, allDocs) {
        if (selectedPath == null) {
            val initial = if (preselectedDocId != null) {
                allDocs.find { it.id == preselectedDocId }
            } else {
                allDocs.firstOrNull { it.fileType == DocFileType.PDF.name }
            }
            if (initial != null && File(initial.filePath).exists()) {
                loadSourcePdf(initial.filePath, initial.fileName)
            }
        }
    }

    val safLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val temp = FileStorageService.copyUriToTempFile(context, uri, "compress_src")
                if (temp != null) {
                    val name = FileStorageService.getDisplayName(context, uri) ?: temp.name
                    loadSourcePdf(temp.absolutePath, name)
                }
            }
        }
    }

    if (isCompressing) {
        ProcessingProgressDialog(
            title = "Compressing PDF",
            subtitle = "Downsampling & optimizing PDF streams (${selectedMode.label})",
            currentStep = curPage,
            totalSteps = totPage
        )
    }

    if (showLibraryPicker) {
        val pdfDocs = allDocs.filter { it.fileType == DocFileType.PDF.name && File(it.filePath).exists() }
        AlertDialog(
            onDismissRequest = { showLibraryPicker = false },
            title = { Text("Select PDF to Compress") },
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
                                    showLibraryPicker = false
                                    loadSourcePdf(doc.filePath, doc.fileName)
                                }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = Color(0xFFE35B68))
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(doc.fileName, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text(
                                    "${FileStorageService.formatFileSize(doc.fileSize)} • ${doc.pageCount} pages",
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
                            text = "Compress PDF",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Reduce file size while preserving readability",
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { showLibraryPicker = true },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.LibraryBooks, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("From Library")
                }
                OutlinedButton(
                    onClick = { safLauncher.launch(arrayOf("application/pdf")) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Device Storage")
                }
            }

            if (selectedPath != null) {
                // Selected File Info Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.PictureAsPdf,
                            contentDescription = null,
                            tint = Color(0xFFE35B68),
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = selectedName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Original Size: ${FileStorageService.formatFileSize(originalSizeBytes)} • $pageCount page(s)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // 3 Compression Modes Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Select Compression Quality",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )

                        CompressionMode.entries.forEach { mode ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { selectedMode = mode }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = selectedMode == mode,
                                    onClick = { selectedMode = mode }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = mode.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = outputFileName,
                            onValueChange = { outputFileName = it },
                            label = { Text("Compressed Output Filename") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Button(
                    onClick = {
                        val path = selectedPath ?: return@Button
                        scope.launch {
                            isCompressing = true
                            curPage = 0
                            totPage = pageCount
                            val res = PdfProcessingService.compressPdf(
                                context = context,
                                sourcePdfPath = path,
                                outputFileName = outputFileName.ifBlank { "Compressed_PDF" },
                                mode = selectedMode
                            ) { cur, tot ->
                                curPage = cur
                                totPage = tot
                            }
                            isCompressing = false
                            res.onSuccess { comp ->
                                compressionResult = comp
                                val saved = viewModel.repository.addDocument(
                                    file = comp.outputFile,
                                    pageCount = comp.pageCount,
                                    category = DocCategory.COMPRESSED_PDF,
                                    fileType = DocFileType.PDF,
                                    thumbnailPath = comp.thumbnailPath,
                                    folderName = userSettings.defaultFolder,
                                    logToolType = "Compress PDF",
                                    logDetails = if (comp.couldNotReduceFurther) {
                                        "Already optimal (${FileStorageService.formatFileSize(comp.compressedSizeBytes)})"
                                    } else {
                                        "${FileStorageService.formatFileSize(comp.originalSizeBytes)} → ${FileStorageService.formatFileSize(comp.compressedSizeBytes)} (${comp.percentageSaved}% saved)"
                                    }
                                )
                                savedCompressedDoc = saved
                            }.onFailure { err ->
                                viewModel.showToast("Compression failed: ${err.localizedMessage}")
                            }
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("compress_execute_btn")
                ) {
                    Icon(Icons.Default.Compress, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Compress PDF Now", fontWeight = FontWeight.Bold)
                }

                // Result Summary Card
                val result = compressionResult
                if (result != null) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (result.couldNotReduceFurther) Icons.Default.Info else Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = if (result.couldNotReduceFurther) MaterialTheme.colorScheme.primary else Color(0xFF24A879)
                                )
                                Text(
                                    text = if (result.couldNotReduceFurther)
                                        "PDF Already Maximally Compact"
                                    else
                                        "Compression Complete (${result.percentageSaved}% Saved!)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            if (result.couldNotReduceFurther) {
                                Text(
                                    text = "This PDF already uses minimal stream overhead and cannot be reduced further without degrading text clarity. The original optimal file size has been preserved.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text("Original Size", style = MaterialTheme.typography.labelSmall)
                                    Text(
                                        FileStorageService.formatFileSize(result.originalSizeBytes),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("Output Size", style = MaterialTheme.typography.labelSmall)
                                    Text(
                                        FileStorageService.formatFileSize(result.compressedSizeBytes),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF24A879)
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("Saved", style = MaterialTheme.typography.labelSmall)
                                    Surface(
                                        color = Color(0xFF24A879),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = "-${result.percentageSaved}%",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = {
                                        savedCompressedDoc?.let { viewModel.openDocument(it) }
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Open Compressed PDF")
                                }
                                OutlinedButton(
                                    onClick = {
                                        viewModel.requestSafExport(result.outputFile.absolutePath)
                                    },
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Save to Folder")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
