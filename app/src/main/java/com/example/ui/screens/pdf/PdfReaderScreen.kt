package com.example.ui.screens.pdf

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.DocFileType
import com.example.data.model.DocumentEntity
import com.example.data.model.OcrLanguage
import com.example.services.FileStorageService
import com.example.services.OcrService
import com.example.services.PdfProcessingService
import com.example.ui.components.RenameDocumentDialog
import com.example.ui.viewmodel.ActiveScreen
import com.example.ui.viewmodel.DocuScanViewModel
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfReaderScreen(
    viewModel: DocuScanViewModel,
    documentId: Long? = null,
    directFilePath: String? = null,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val allDocs by viewModel.documents.collectAsState()

    var currentDoc by remember { mutableStateOf<DocumentEntity?>(null) }
    var currentFilePath by remember { mutableStateOf(directFilePath) }
    var currentFileName by remember {
        mutableStateOf(directFilePath?.let { File(it).name } ?: "PDF Reader")
    }
    var totalPages by remember { mutableIntStateOf(0) }
    val pageCache = remember { mutableStateMapOf<Int, Bitmap>() }

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var isFullScreen by remember { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searchStatusText by remember { mutableStateOf<String?>(null) }
    var isSearchingText by remember { mutableStateOf(false) }

    var showMoreMenu by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showLibraryPicker by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val currentVisiblePage by remember {
        derivedStateOf { (listState.firstVisibleItemIndex + 1).coerceIn(1, totalPages.coerceAtLeast(1)) }
    }

    val transformableState = rememberTransformableState { zoomChange, offsetChange, _ ->
        val nextScale = (zoomScale * zoomChange).coerceIn(1f, 3.0f)
        zoomScale = nextScale
        panOffset = if (nextScale > 1.02f) {
            Offset(
                x = (panOffset.x + offsetChange.x).coerceIn(-600f, 600f),
                y = (panOffset.y + offsetChange.y).coerceIn(-600f, 600f)
            )
        } else {
            Offset.Zero
        }
    }

    fun openPdfPath(path: String, docEntity: DocumentEntity?) {
        val count = PdfProcessingService.getPdfPageCount(path)
        if (count <= 0) {
            viewModel.showToast("Unable to open PDF file")
            return
        }
        pageCache.clear()
        currentDoc = docEntity
        currentFilePath = path
        currentFileName = docEntity?.fileName ?: File(path).name
        totalPages = count
        zoomScale = 1f
        panOffset = Offset.Zero
        searchStatusText = null
    }

    LaunchedEffect(documentId, directFilePath, allDocs) {
        if (currentFilePath == null) {
            val matchedDoc = when {
                documentId != null -> allDocs.find { it.id == documentId }
                directFilePath != null -> allDocs.find { it.filePath == directFilePath }
                else -> allDocs.firstOrNull { it.fileType == DocFileType.PDF.name }
            }
            val pathToOpen = matchedDoc?.filePath ?: directFilePath
            if (pathToOpen != null && File(pathToOpen).exists()) {
                openPdfPath(pathToOpen, matchedDoc)
            }
        } else {
            val count = PdfProcessingService.getPdfPageCount(currentFilePath!!)
            if (count > 0 && totalPages == 0) {
                val matchedDoc = allDocs.find { it.id == documentId || it.filePath == currentFilePath }
                openPdfPath(currentFilePath!!, matchedDoc)
            }
        }
    }

    val safPdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importExternalPdf(uri, openImmediately = true)
        }
    }

    if (showRenameDialog && currentDoc != null) {
        RenameDocumentDialog(
            document = currentDoc!!,
            onDismiss = { showRenameDialog = false },
            onConfirm = { newName ->
                viewModel.renameDocument(currentDoc!!, newName)
                currentFileName = FileStorageService.sanitizeFileName(newName, "pdf")
                showRenameDialog = false
            }
        )
    }

    if (showLibraryPicker) {
        val pdfDocs = allDocs.filter { it.fileType == DocFileType.PDF.name && File(it.filePath).exists() }
        AlertDialog(
            onDismissRequest = { showLibraryPicker = false },
            title = { Text("Open PDF from Library") },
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
                                    openPdfPath(doc.filePath, doc)
                                }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = Color(0xFFE35B68))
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
                TextButton(onClick = { showLibraryPicker = false }) { Text("Close") }
            }
        )
    }

    Scaffold(
        topBar = {
            if (!isFullScreen) {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = currentFileName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (totalPages > 0) {
                                Text(
                                    text = "Page $currentVisiblePage of $totalPages • ${(zoomScale * 100).toInt()}% Zoom",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        IconButton(onClick = { showSearchBar = !showSearchBar }) {
                            Icon(Icons.Default.Search, contentDescription = "Search text in PDF")
                        }
                        IconButton(onClick = { isFullScreen = true }) {
                            Icon(Icons.Default.Fullscreen, contentDescription = "Full-screen mode")
                        }
                        IconButton(
                            onClick = {
                                currentFilePath?.let { FileStorageService.shareFile(context, it) }
                            }
                        ) {
                            Icon(Icons.Default.Share, contentDescription = "Share PDF")
                        }
                        Box {
                            IconButton(onClick = { showMoreMenu = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = "More options")
                            }
                            DropdownMenu(
                                expanded = showMoreMenu,
                                onDismissRequest = { showMoreMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Open Another PDF from Library") },
                                    leadingIcon = { Icon(Icons.Default.LibraryBooks, contentDescription = null) },
                                    onClick = {
                                        showMoreMenu = false
                                        showLibraryPicker = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Import PDF from Device") },
                                    leadingIcon = { Icon(Icons.Default.FolderOpen, contentDescription = null) },
                                    onClick = {
                                        showMoreMenu = false
                                        safPdfPicker.launch(arrayOf("application/pdf"))
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Extract Text (OCR)") },
                                    leadingIcon = { Icon(Icons.Default.DocumentScanner, contentDescription = null) },
                                    onClick = {
                                        showMoreMenu = false
                                        viewModel.navigateTo(ActiveScreen.OcrText(currentDoc?.id))
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Save to Device Folder") },
                                    leadingIcon = { Icon(Icons.Default.FileDownload, contentDescription = null) },
                                    onClick = {
                                        showMoreMenu = false
                                        currentFilePath?.let { viewModel.requestSafExport(it) }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Open with External App") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                                    onClick = {
                                        showMoreMenu = false
                                        currentFilePath?.let { FileStorageService.openWithExternalApp(context, it) }
                                    }
                                )
                                if (currentDoc != null) {
                                    DropdownMenuItem(
                                        text = { Text("Rename PDF") },
                                        leadingIcon = { Icon(Icons.Default.DriveFileRenameOutline, contentDescription = null) },
                                        onClick = {
                                            showMoreMenu = false
                                            showRenameDialog = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Delete PDF", color = MaterialTheme.colorScheme.error) },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Default.DeleteOutline,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        },
                                        onClick = {
                                            showMoreMenu = false
                                            currentDoc?.let {
                                                viewModel.deleteDocument(it)
                                                onBack()
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(if (isFullScreen) PaddingValues(0.dp) else innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Optional on-device OCR search bar across PDF pages
                if (showSearchBar && !isFullScreen && currentFilePath != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    placeholder = { Text("Search text inside PDF pages...") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(
                                    onClick = {
                                        val path = currentFilePath ?: return@OutlinedButton
                                        if (searchQuery.isBlank()) return@OutlinedButton
                                        scope.launch {
                                            isSearchingText = true
                                            searchStatusText = "Scanning pages for '${searchQuery.trim()}'..."
                                            var matchedPage: Int? = null
                                            for (p in 0 until totalPages) {
                                                val bmp = pageCache[p]
                                                    ?: PdfProcessingService.renderPdfPage(path, p, 1.5f)
                                                if (bmp != null) {
                                                    val ocr = OcrService.extractTextFromBitmap(
                                                        bmp,
                                                        OcrLanguage.ENGLISH
                                                    ).getOrNull()
                                                    if (ocr != null && ocr.fullText.contains(searchQuery.trim(), ignoreCase = true)) {
                                                        matchedPage = p
                                                        break
                                                    }
                                                }
                                            }
                                            isSearchingText = false
                                            if (matchedPage != null) {
                                                searchStatusText = "Found match on Page ${matchedPage + 1}"
                                                listState.animateScrollToItem(matchedPage)
                                            } else {
                                                searchStatusText = "No match found for '${searchQuery.trim()}'"
                                            }
                                        }
                                    },
                                    enabled = !isSearchingText && searchQuery.isNotBlank()
                                ) {
                                    Text(if (isSearchingText) "..." else "Find")
                                }
                                IconButton(onClick = { showSearchBar = false }) {
                                    Icon(Icons.Default.Close, contentDescription = "Close search")
                                }
                            }
                            if (searchStatusText != null) {
                                Text(
                                    text = searchStatusText!!,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                // Main PDF Pages Scroll View with Zoom & Pan
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .transformable(state = transformableState)
                ) {
                    if (totalPages > 0 && currentFilePath != null) {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = zoomScale
                                    scaleY = zoomScale
                                    translationX = panOffset.x
                                    translationY = panOffset.y
                                }
                                .testTag("pdf_reader_pages_list")
                        ) {
                            items(totalPages) { pageIdx ->
                                PdfPageRenderCard(
                                    filePath = currentFilePath!!,
                                    pageIndex = pageIdx,
                                    totalPages = totalPages,
                                    pageCache = pageCache
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(32.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                Icons.Default.PictureAsPdf,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(56.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Select a PDF to View",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(onClick = { showLibraryPicker = true }) {
                                    Text("App Library")
                                }
                                OutlinedButton(onClick = { safPdfPicker.launch(arrayOf("application/pdf")) }) {
                                    Text("Device Storage")
                                }
                            }
                        }
                    }
                }

                // Bottom Page Navigation & Zoom Bar
                if (totalPages > 0) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 4.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            // Zoom Out / Zoom In Controls
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        zoomScale = (zoomScale - 0.25f).coerceAtLeast(1f)
                                        if (zoomScale <= 1.02f) panOffset = Offset.Zero
                                    },
                                    enabled = zoomScale > 1.0f
                                ) {
                                    Icon(Icons.Default.ZoomOut, contentDescription = "Zoom out")
                                }
                                Text(
                                    text = "${(zoomScale * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                IconButton(
                                    onClick = {
                                        zoomScale = (zoomScale + 0.25f).coerceAtMost(3.0f)
                                    },
                                    enabled = zoomScale < 3.0f
                                ) {
                                    Icon(Icons.Default.ZoomIn, contentDescription = "Zoom in")
                                }
                            }

                            if (totalPages > 1) {
                                Slider(
                                    value = currentVisiblePage.toFloat(),
                                    onValueChange = { target ->
                                        val pageIdx = (target.toInt() - 1).coerceIn(0, totalPages - 1)
                                        scope.launch { listState.scrollToItem(pageIdx) }
                                    },
                                    valueRange = 1f..totalPages.toFloat(),
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = 10.dp)
                                )
                            }

                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = "$currentVisiblePage / $totalPages",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Floating Exit Fullscreen Button when in Fullscreen mode
            if (isFullScreen) {
                IconButton(
                    onClick = { isFullScreen = false },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(16.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f))
                ) {
                    Icon(
                        Icons.Default.FullscreenExit,
                        contentDescription = "Exit full-screen",
                        tint = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfPageRenderCard(
    filePath: String,
    pageIndex: Int,
    totalPages: Int,
    pageCache: MutableMap<Int, Bitmap>
) {
    var bitmap by remember(filePath, pageIndex) { mutableStateOf(pageCache[pageIndex]) }

    LaunchedEffect(filePath, pageIndex) {
        if (bitmap == null) {
            val rendered = PdfProcessingService.renderPdfPage(filePath, pageIndex, scaleFactor = 1.75f)
            if (rendered != null) {
                pageCache[pageIndex] = rendered
                bitmap = rendered
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(480.dp),
            contentAlignment = Alignment.Center
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap!!.asImageBitmap(),
                    contentDescription = "Page ${pageIndex + 1}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                CircularProgressIndicator()
            }

            Surface(
                color = Color.Black.copy(alpha = 0.6f),
                shape = RoundedCornerShape(topStart = 10.dp),
                modifier = Modifier.align(Alignment.BottomEnd)
            ) {
                Text(
                    text = "Page ${pageIndex + 1} of $totalPages",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}
