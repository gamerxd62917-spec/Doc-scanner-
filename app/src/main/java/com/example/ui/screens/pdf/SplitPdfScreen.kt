package com.example.ui.screens.pdf

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.runtime.mutableStateListOf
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
import com.example.data.model.DocumentEntity
import com.example.data.model.SplitMode
import com.example.services.FileStorageService
import com.example.services.PdfProcessingService
import com.example.ui.components.ProcessingProgressDialog
import com.example.ui.viewmodel.DocuScanViewModel
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SplitPdfScreen(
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
    var totalPages by remember { mutableIntStateOf(0) }
    val pageThumbnails = remember { mutableStateListOf<Bitmap>() }

    var splitMode by remember { mutableStateOf(SplitMode.CUSTOM_RANGES) }
    var rangeInput by remember { mutableStateOf("1-2") }
    var everyNInput by remember { mutableStateOf("2") }
    var baseOutputName by remember { mutableStateOf("Split_Output") }
    var validationError by remember { mutableStateOf<String?>(null) }
    var showLibraryDialog by remember { mutableStateOf(false) }

    var isSplitting by remember { mutableStateOf(false) }
    var curStep by remember { mutableIntStateOf(0) }
    var totStep by remember { mutableIntStateOf(0) }
    val generatedSplitDocs = remember { mutableStateListOf<DocumentEntity>() }

    fun loadSelectedPdf(path: String, displayName: String) {
        scope.launch {
            val count = PdfProcessingService.getPdfPageCount(path)
            if (count <= 0) {
                viewModel.showToast("Invalid or unreadable PDF file.")
                return@launch
            }
            selectedPath = path
            selectedName = displayName
            totalPages = count
            baseOutputName = displayName.substringBeforeLast('.')
            rangeInput = if (count >= 2) "1-${(count / 2).coerceAtLeast(1)}, ${(count / 2 + 1)}-$count" else "1"
            validationError = null
            generatedSplitDocs.clear()

            pageThumbnails.forEach { it.recycle() }
            pageThumbnails.clear()
            val previewLimit = count.coerceAtMost(8)
            for (i in 0 until previewLimit) {
                val bmp = PdfProcessingService.renderPdfPage(path, i, scaleFactor = 0.55f)
                if (bmp != null) pageThumbnails.add(bmp)
            }
        }
    }

    LaunchedEffect(preselectedDocId, allDocs) {
        if (selectedPath == null) {
            val initialDoc = if (preselectedDocId != null) {
                allDocs.find { it.id == preselectedDocId }
            } else {
                allDocs.firstOrNull { it.fileType == DocFileType.PDF.name && it.pageCount >= 2 }
                    ?: allDocs.firstOrNull { it.fileType == DocFileType.PDF.name }
            }
            if (initialDoc != null && File(initialDoc.filePath).exists()) {
                loadSelectedPdf(initialDoc.filePath, initialDoc.fileName)
            }
        }
    }

    val safLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val temp = FileStorageService.copyUriToTempFile(context, uri, "split_src")
                if (temp != null) {
                    val name = FileStorageService.getDisplayName(context, uri) ?: temp.name
                    loadSelectedPdf(temp.absolutePath, name)
                }
            }
        }
    }

    if (isSplitting) {
        ProcessingProgressDialog(
            title = "Splitting PDF",
            subtitle = "Creating output PDF files...",
            currentStep = curStep,
            totalSteps = totStep
        )
    }

    if (showLibraryDialog) {
        val pdfDocs = allDocs.filter { it.fileType == DocFileType.PDF.name && File(it.filePath).exists() }
        AlertDialog(
            onDismissRequest = { showLibraryDialog = false },
            title = { Text("Choose PDF to Split") },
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
                                    showLibraryDialog = false
                                    loadSelectedPdf(doc.filePath, doc.fileName)
                                }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.PictureAsPdf,
                                contentDescription = null,
                                tint = Color(0xFFE35B68)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(doc.fileName, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text(
                                    "${doc.pageCount} pages • ${FileStorageService.formatFileSize(doc.fileSize)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLibraryDialog = false }) { Text("Close") }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Split PDF",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Extract page ranges or split pages individually",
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
            // Source selector buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { showLibraryDialog = true },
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
                // Selected PDF Overview Card + Page Previews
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
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.PictureAsPdf,
                                contentDescription = null,
                                tint = Color(0xFFE35B68),
                                modifier = Modifier.size(32.dp)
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
                                    text = "Total Pages: $totalPages",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        if (pageThumbnails.isNotEmpty()) {
                            Text(
                                text = "Page Previews",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                pageThumbnails.forEachIndexed { idx, bmp ->
                                    Box(
                                        modifier = Modifier
                                            .size(width = 72.dp, height = 96.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .border(
                                                1.dp,
                                                MaterialTheme.colorScheme.outline,
                                                RoundedCornerShape(10.dp)
                                            )
                                    ) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "Page ${idx + 1}",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Surface(
                                            color = MaterialTheme.colorScheme.primary,
                                            shape = RoundedCornerShape(topStart = 8.dp),
                                            modifier = Modifier.align(Alignment.BottomEnd)
                                        ) {
                                            Text(
                                                text = "P.${idx + 1}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Split Mode Selection Card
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
                            text = "Select Split Mode",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )

                        SplitMode.entries.forEach { mode ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        splitMode = mode
                                        validationError = null
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = splitMode == mode,
                                    onClick = {
                                        splitMode = mode
                                        validationError = null
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = mode.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        if (splitMode == SplitMode.CUSTOM_RANGES || splitMode == SplitMode.SELECTED_PAGES) {
                            OutlinedTextField(
                                value = rangeInput,
                                onValueChange = {
                                    rangeInput = it
                                    validationError = null
                                },
                                label = {
                                    Text(
                                        if (splitMode == SplitMode.CUSTOM_RANGES)
                                            "Page Ranges (e.g., 1-2, 3-$totalPages)"
                                        else
                                            "Selected Pages (e.g., 1, 2, $totalPages)"
                                    )
                                },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("split_range_input")
                            )
                        } else if (splitMode == SplitMode.EVERY_N_PAGES) {
                            OutlinedTextField(
                                value = everyNInput,
                                onValueChange = {
                                    everyNInput = it
                                    validationError = null
                                },
                                label = { Text("Pages per split file (N)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        OutlinedTextField(
                            value = baseOutputName,
                            onValueChange = { baseOutputName = it },
                            label = { Text("Base Output Filename") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (validationError != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Warning,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                    Text(
                                        text = validationError ?: "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = {
                        val path = selectedPath ?: return@Button
                        val everyN = everyNInput.toIntOrNull() ?: 0
                        scope.launch {
                            isSplitting = true
                            curStep = 0
                            totStep = 1
                            val res = PdfProcessingService.splitPdf(
                                context = context,
                                sourcePdfPath = path,
                                baseOutputName = baseOutputName.ifBlank { "Split_Doc" },
                                splitMode = splitMode,
                                rangeInput = rangeInput,
                                everyNPages = everyN
                            ) { cur, tot ->
                                curStep = cur
                                totStep = tot
                            }
                            isSplitting = false
                            res.onSuccess { files ->
                                generatedSplitDocs.clear()
                                files.forEach { item ->
                                    val doc = viewModel.repository.addDocument(
                                        file = item.file,
                                        pageCount = item.pageCount,
                                        category = DocCategory.SPLIT_PDF,
                                        fileType = DocFileType.PDF,
                                        thumbnailPath = item.thumbnailPath,
                                        folderName = userSettings.defaultFolder,
                                        logToolType = "Split PDF",
                                        logDetails = "Split from $selectedName (${item.pageCount} page(s))"
                                    )
                                    generatedSplitDocs.add(doc)
                                }
                                viewModel.showToast("Created ${files.size} split PDF file(s)")
                            }.onFailure { err ->
                                validationError = err.localizedMessage ?: "Invalid page range."
                            }
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("split_execute_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.CallSplit, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Split PDF Now", fontWeight = FontWeight.Bold)
                }

                if (generatedSplitDocs.isNotEmpty()) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = Color(0xFF24A879)
                                )
                                Text(
                                    text = "Generated ${generatedSplitDocs.size} Output File(s)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            generatedSplitDocs.forEach { doc ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surface)
                                        .clickable { viewModel.openDocument(doc) }
                                        .padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = doc.fileName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${doc.pageCount} page(s) • ${FileStorageService.formatFileSize(doc.fileSize)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    TextButton(onClick = { viewModel.openDocument(doc) }) {
                                        Text("Open")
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
