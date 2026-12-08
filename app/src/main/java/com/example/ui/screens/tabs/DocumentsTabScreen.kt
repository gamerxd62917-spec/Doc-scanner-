package com.example.ui.screens.tabs

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.DocCategory
import com.example.data.model.DocFileType
import com.example.data.model.DocSortOption
import com.example.data.model.DocumentEntity
import com.example.services.FileStorageService
import com.example.ui.components.DocumentDetailsDialog
import com.example.ui.components.DocumentItemCard
import com.example.ui.components.EmptyStateView
import com.example.ui.components.MoveFolderDialog
import com.example.ui.components.RenameDocumentDialog
import com.example.ui.viewmodel.ActiveScreen
import com.example.ui.viewmodel.DocuScanViewModel

@Composable
fun DocumentsTabScreen(
    viewModel: DocuScanViewModel,
    contentPadding: PaddingValues
) {
    val context = LocalContext.current
    val documents by viewModel.documents.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val categoryFilter by viewModel.selectedCategoryFilter.collectAsState()
    val folderFilter by viewModel.selectedFolderFilter.collectAsState()
    val sortOption by viewModel.sortOption.collectAsState()

    var sortMenuExpanded by remember { mutableStateOf(false) }
    var docToRename by remember { mutableStateOf<DocumentEntity?>(null) }
    var docToMove by remember { mutableStateOf<DocumentEntity?>(null) }
    var docDetails by remember { mutableStateOf<DocumentEntity?>(null) }

    val importPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importExternalPdf(uri, openImmediately = false)
        }
    }

    if (docToRename != null) {
        RenameDocumentDialog(
            document = docToRename!!,
            onDismiss = { docToRename = null },
            onConfirm = { newName ->
                viewModel.renameDocument(docToRename!!, newName)
                docToRename = null
            }
        )
    }

    if (docToMove != null) {
        MoveFolderDialog(
            document = docToMove!!,
            onDismiss = { docToMove = null },
            onConfirm = { folder ->
                viewModel.moveDocumentToFolder(docToMove!!, folder)
                docToMove = null
            }
        )
    }

    if (docDetails != null) {
        DocumentDetailsDialog(
            document = docDetails!!,
            onDismiss = { docDetails = null }
        )
    }

    val categoryTabs = listOf(
        "ALL" to "All Documents",
        "RECENT" to "Recent",
        "SCANNED" to "Scanned",
        "IMPORTED" to "Imported PDFs",
        "OCR" to "OCR Text Files",
        "STARRED" to "Starred"
    )
    val folders = listOf("General", "Invoice", "Certificate", "Work", "Receipts")

    val filteredAndSorted = remember(documents, searchQuery, categoryFilter, folderFilter, sortOption) {
        documents.filter { doc ->
            val matchesQuery = searchQuery.isBlank() ||
                doc.fileName.contains(searchQuery, ignoreCase = true) ||
                doc.folderName.contains(searchQuery, ignoreCase = true) ||
                (doc.extractedTextPreview?.contains(searchQuery, ignoreCase = true) == true)

            val matchesFolder = folderFilter == null || doc.folderName.equals(folderFilter, ignoreCase = true)

            val matchesCategory = when (categoryFilter) {
                "ALL", "RECENT" -> true
                "SCANNED" -> doc.category == DocCategory.SCANNED.name || doc.category == DocCategory.IMAGE_TO_PDF.name
                "IMPORTED" -> doc.category == DocCategory.IMPORTED_PDF.name ||
                    doc.category == DocCategory.MERGED_PDF.name ||
                    doc.category == DocCategory.SPLIT_PDF.name ||
                    doc.category == DocCategory.COMPRESSED_PDF.name
                "OCR" -> doc.category == DocCategory.OCR_TEXT.name || doc.fileType == DocFileType.TXT.name
                "STARRED" -> doc.isStarred
                else -> true
            }

            matchesQuery && matchesFolder && matchesCategory
        }.let { list ->
            when (sortOption) {
                DocSortOption.DATE_DESC -> list.sortedByDescending { it.modifiedAt }
                DocSortOption.NAME_ASC -> list.sortedBy { it.fileName.lowercase() }
                DocSortOption.SIZE_DESC -> list.sortedByDescending { it.fileSize }
                DocSortOption.TYPE_ASC -> list.sortedBy { it.fileType }
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .testTag("documents_tab_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Document Manager",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${filteredAndSorted.size} document(s) • Sorted by ${sortOption.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = { importPdfLauncher.launch(arrayOf("application/pdf")) },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Import")
                    }

                    Box {
                        IconButton(
                            onClick = { sortMenuExpanded = true },
                            modifier = Modifier.testTag("documents_sort_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort documents")
                        }
                        DropdownMenu(
                            expanded = sortMenuExpanded,
                            onDismissRequest = { sortMenuExpanded = false }
                        ) {
                            DocSortOption.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text("Sort by ${option.label}") },
                                    onClick = {
                                        viewModel.setSortOption(option)
                                        sortMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Search Input
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { viewModel.setSearchQuery(it) },
                placeholder = { Text("Search file name, folder, or OCR text...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.setSearchQuery("") }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("documents_search_field")
            )
        }

        // Category Filter Chips (All, Recent, Scanned, Imported PDFs, OCR Text Files, Starred)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categoryTabs.forEach { (key, label) ->
                    FilterChip(
                        selected = categoryFilter == key && folderFilter == null,
                        onClick = { viewModel.setCategoryFilter(key) },
                        label = { Text(label) }
                    )
                }
            }
        }

        // Folder Filter Chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = folderFilter == null,
                    onClick = { viewModel.setFolderFilter(null) },
                    label = { Text("All Folders") }
                )
                folders.forEach { folder ->
                    FilterChip(
                        selected = folderFilter == folder,
                        onClick = { viewModel.setFolderFilter(folder) },
                        label = { Text(folder) },
                        leadingIcon = {
                            Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    )
                }
            }
        }

        if (filteredAndSorted.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Default.PictureAsPdf,
                    title = "No Matching Documents",
                    subtitle = "Try clearing your search or category filter, or scan a new document.",
                    actionLabel = "Scan Document",
                    onAction = { viewModel.navigateTo(ActiveScreen.Scanner) }
                )
            }
        } else {
            items(filteredAndSorted, key = { it.id }) { doc ->
                DocumentItemCard(
                    document = doc,
                    onOpen = { viewModel.openDocument(doc) },
                    onToggleStar = { viewModel.toggleStar(doc) },
                    onRenameRequest = { docToRename = doc },
                    onMoveFolderRequest = { docToMove = doc },
                    onShare = {
                        val mime = if (doc.fileType == "PDF") "application/pdf" else "text/plain"
                        FileStorageService.shareFile(context, doc.filePath, mime)
                    },
                    onExportToDevice = { viewModel.requestSafExport(doc.filePath) },
                    onOpenExternal = {
                        val mime = if (doc.fileType == "PDF") "application/pdf" else "text/plain"
                        FileStorageService.openWithExternalApp(context, doc.filePath, mime)
                    },
                    onViewDetails = { docDetails = doc },
                    onDelete = { viewModel.deleteDocument(doc) }
                )
            }
        }
    }
}
