package com.example.ui.screens.pdf

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.DocCategory
import com.example.data.model.DocFileType
import com.example.data.model.PdfInputFileItem
import com.example.services.FileStorageService
import com.example.services.PdfProcessingService
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ProcessingProgressDialog
import com.example.ui.viewmodel.ActiveScreen
import com.example.ui.viewmodel.DocuScanViewModel
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MergePdfScreen(
    viewModel: DocuScanViewModel,
    preselectedDocId: Long? = null,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val allDocs by viewModel.documents.collectAsState()
    val userSettings by viewModel.settings.collectAsState()

    val selectedFiles = remember { mutableStateListOf<PdfInputFileItem>() }
    var showLibraryPicker by remember { mutableStateOf(false) }

    var outputFileName by remember {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
        mutableStateOf("Merged_Document_$stamp")
    }

    var isMerging by remember { mutableStateOf(false) }
    var currentPageProgress by remember { mutableIntStateOf(0) }
    var totalPageProgress by remember { mutableIntStateOf(0) }

    LaunchedEffect(preselectedDocId, allDocs) {
        if (preselectedDocId != null && selectedFiles.isEmpty()) {
            allDocs.find { it.id == preselectedDocId }?.let { doc ->
                selectedFiles.add(
                    PdfInputFileItem(
                        id = UUID.randomUUID().toString(),
                        displayName = doc.fileName,
                        localPath = doc.filePath,
                        fileSize = doc.fileSize,
                        pageCount = doc.pageCount,
                        thumbnailPath = doc.thumbnailPath
                    )
                )
            }
        }
    }

    val externalPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                uris.forEachIndexed { idx, uri ->
                    val tempFile = FileStorageService.copyUriToTempFile(context, uri, "merge_in_$idx")
                    if (tempFile != null) {
                        val pageCount = PdfProcessingService.getPdfPageCount(tempFile.absolutePath)
                        if (pageCount > 0) {
                            val displayName = FileStorageService.getDisplayName(context, uri) ?: tempFile.name
                            val thumb = PdfProcessingService.generatePdfThumbnail(context, tempFile)
                            selectedFiles.add(
                                PdfInputFileItem(
                                    id = UUID.randomUUID().toString(),
                                    displayName = displayName,
                                    localPath = tempFile.absolutePath,
                                    fileSize = tempFile.length(),
                                    pageCount = pageCount,
                                    thumbnailPath = thumb
                                )
                            )
                        } else {
                            tempFile.delete()
                            viewModel.showToast("Skipped invalid or corrupted PDF file")
                        }
                    }
                }
            }
        }
    }

    if (isMerging) {
        ProcessingProgressDialog(
            title = "Merging PDFs",
            subtitle = "Combining pages into $outputFileName.pdf",
            currentStep = currentPageProgress,
            totalSteps = totalPageProgress
        )
    }

    if (showLibraryPicker) {
        val pdfLibraryDocs = allDocs.filter { it.fileType == DocFileType.PDF.name && File(it.filePath).exists() }
        val checkedIds = remember { mutableStateListOf<Long>() }

        AlertDialog(
            onDismissRequest = { showLibraryPicker = false },
            title = { Text("Select PDFs from DocuScan Library") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (pdfLibraryDocs.isEmpty()) {
                        Text("No PDFs in library yet. Import from device storage instead.")
                    } else {
                        pdfLibraryDocs.forEach { doc ->
                            val isChecked = checkedIds.contains(doc.id)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        if (isChecked) checkedIds.remove(doc.id) else checkedIds.add(doc.id)
                                    }
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = {
                                        if (it) checkedIds.add(doc.id) else checkedIds.remove(doc.id)
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = doc.fileName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${doc.pageCount} pages • ${FileStorageService.formatFileSize(doc.fileSize)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        pdfLibraryDocs.filter { checkedIds.contains(it.id) }.forEach { doc ->
                            selectedFiles.add(
                                PdfInputFileItem(
                                    id = UUID.randomUUID().toString(),
                                    displayName = doc.fileName,
                                    localPath = doc.filePath,
                                    fileSize = doc.fileSize,
                                    pageCount = doc.pageCount,
                                    thumbnailPath = doc.thumbnailPath
                                )
                            )
                        }
                        showLibraryPicker = false
                    }
                ) {
                    Text("Add Selected (${checkedIds.size})")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLibraryPicker = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Merge PDF",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Combine multiple PDFs in custom order",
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
            // Add PDF Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { showLibraryPicker = true },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("merge_add_library_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("From Library")
                }

                OutlinedButton(
                    onClick = { externalPdfLauncher.launch(arrayOf("application/pdf")) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("merge_add_device_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Device Storage")
                }
            }

            if (selectedFiles.isEmpty()) {
                EmptyStateView(
                    icon = Icons.AutoMirrored.Filled.MergeType,
                    title = "Select 2 or More PDFs to Merge",
                    subtitle = "Pick PDFs from your DocuScan Library or browse your device storage, reorder them, and combine them into one unified PDF.",
                    actionLabel = "Select from App Library",
                    onAction = { showLibraryPicker = true }
                )
            } else {
                val totalPages = selectedFiles.sumOf { it.pageCount }
                val totalSize = selectedFiles.sumOf { it.fileSize }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${selectedFiles.size} Files Selected ($totalPages Total Pages)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = FileStorageService.formatFileSize(totalSize),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    selectedFiles.forEachIndexed { index, item ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 48.dp, height = 60.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (item.thumbnailPath != null && File(item.thumbnailPath).exists()) {
                                        AsyncImage(
                                            model = File(item.thumbnailPath),
                                            contentDescription = item.displayName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(
                                            Icons.Default.PictureAsPdf,
                                            contentDescription = null,
                                            tint = Color(0xFFE35B68)
                                        )
                                    }
                                    Surface(
                                        color = MaterialTheme.colorScheme.primary,
                                        shape = RoundedCornerShape(bottomEnd = 6.dp),
                                        modifier = Modifier.align(Alignment.TopStart)
                                    ) {
                                        Text(
                                            text = "${index + 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${item.pageCount} pages • ${FileStorageService.formatFileSize(item.fileSize)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        viewModel.navigateTo(
                                            ActiveScreen.PdfReader(directFilePath = item.localPath)
                                        )
                                    }
                                ) {
                                    Icon(Icons.Default.Visibility, contentDescription = "Preview PDF")
                                }

                                IconButton(
                                    onClick = {
                                        if (index > 0) {
                                            val moved = selectedFiles.removeAt(index)
                                            selectedFiles.add(index - 1, moved)
                                        }
                                    },
                                    enabled = index > 0
                                ) {
                                    Icon(Icons.Default.ArrowUpward, contentDescription = "Move Up")
                                }

                                IconButton(
                                    onClick = {
                                        if (index < selectedFiles.lastIndex) {
                                            val moved = selectedFiles.removeAt(index)
                                            selectedFiles.add(index + 1, moved)
                                        }
                                    },
                                    enabled = index < selectedFiles.lastIndex
                                ) {
                                    Icon(Icons.Default.ArrowDownward, contentDescription = "Move Down")
                                }

                                IconButton(
                                    onClick = { selectedFiles.removeAt(index) }
                                ) {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        contentDescription = "Remove file",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = outputFileName,
                onValueChange = { outputFileName = it },
                label = { Text("Output Merged PDF Filename") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    if (selectedFiles.size < 2) {
                        viewModel.showToast("Please select at least 2 PDF files to merge")
                        return@Button
                    }
                    scope.launch {
                        isMerging = true
                        currentPageProgress = 0
                        totalPageProgress = selectedFiles.sumOf { it.pageCount }
                        val result = PdfProcessingService.mergePdfs(
                            context = context,
                            inputPdfPaths = selectedFiles.map { it.localPath },
                            outputFileName = outputFileName.ifBlank { "Merged_Document" }
                        ) { cur, tot ->
                            currentPageProgress = cur
                            totalPageProgress = tot
                        }
                        isMerging = false
                        result.onSuccess { merged ->
                            val saved = viewModel.repository.addDocument(
                                file = merged.file,
                                pageCount = merged.pageCount,
                                category = DocCategory.MERGED_PDF,
                                fileType = DocFileType.PDF,
                                thumbnailPath = merged.thumbnailPath,
                                folderName = userSettings.defaultFolder,
                                logToolType = "Merge PDF",
                                logDetails = "Merged ${selectedFiles.size} PDFs (${merged.pageCount} total pages)"
                            )
                            viewModel.showToast("Merged into ${saved.fileName}")
                            viewModel.openDocument(saved)
                        }.onFailure { err ->
                            viewModel.showToast("Merge failed: ${err.localizedMessage}")
                        }
                    }
                },
                enabled = selectedFiles.size >= 2,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("merge_execute_btn")
            ) {
                Icon(Icons.AutoMirrored.Filled.MergeType, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Merge ${selectedFiles.size} PDFs Now",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
