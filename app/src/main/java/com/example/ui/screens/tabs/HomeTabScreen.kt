package com.example.ui.screens.tabs

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.DocumentEntity
import com.example.services.FileStorageService
import com.example.ui.components.DocumentDetailsDialog
import com.example.ui.components.DocumentItemCard
import com.example.ui.components.EmptyStateView
import com.example.ui.components.MoveFolderDialog
import com.example.ui.components.QuickToolCard
import com.example.ui.components.RenameDocumentDialog
import com.example.ui.theme.AccentCompress
import com.example.ui.theme.AccentConvert
import com.example.ui.theme.AccentImageToPdf
import com.example.ui.theme.AccentMerge
import com.example.ui.theme.AccentOcr
import com.example.ui.theme.AccentReader
import com.example.ui.theme.AccentScan
import com.example.ui.theme.AccentSplit
import com.example.ui.viewmodel.ActiveScreen
import com.example.ui.viewmodel.DocuScanViewModel
import com.example.ui.viewmodel.MainTab

@Composable
fun HomeTabScreen(
    viewModel: DocuScanViewModel,
    contentPadding: PaddingValues
) {
    val context = LocalContext.current
    val documents by viewModel.documents.collectAsState()

    var showSearchBar by remember { mutableStateOf(false) }
    var homeSearchQuery by remember { mutableStateOf("") }

    var docToRename by remember { mutableStateOf<DocumentEntity?>(null) }
    var docToMove by remember { mutableStateOf<DocumentEntity?>(null) }
    var docDetails by remember { mutableStateOf<DocumentEntity?>(null) }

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

    val recentDocs = remember(documents, homeSearchQuery) {
        if (homeSearchQuery.isBlank()) {
            documents.take(8)
        } else {
            documents.filter {
                it.fileName.contains(homeSearchQuery, ignoreCase = true) ||
                    it.folderName.contains(homeSearchQuery, ignoreCase = true)
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .testTag("home_tab_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // 1. Header: DocuScan logo, Greeting "Good morning", Search icon, Settings icon, Offline badge
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(0xFF6750D8), Color(0xFF8A75E8))
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.DocumentScanner,
                                contentDescription = "DocuScan Logo",
                                tint = Color.White,
                                modifier = Modifier.size(25.dp)
                            )
                        }

                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "DocuScan",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = "PRO",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Good morning",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = { showSearchBar = !showSearchBar },
                            modifier = Modifier.testTag("home_search_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search documents",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        IconButton(
                            onClick = { viewModel.selectTab(MainTab.SETTINGS) },
                            modifier = Modifier.testTag("home_settings_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "Settings",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .clickable { viewModel.selectTab(MainTab.SETTINGS) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.VerifiedUser,
                                contentDescription = "Offline Protected Profile",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = showSearchBar) {
                    OutlinedTextField(
                        value = homeSearchQuery,
                        onValueChange = { homeSearchQuery = it },
                        placeholder = { Text("Search documents by name or folder...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (homeSearchQuery.isNotEmpty()) {
                                IconButton(onClick = { homeSearchQuery = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_search_input")
                    )
                }
            }
        }

        // 2. Hero Section: Large Scan Document Card
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .clickable { viewModel.navigateTo(ActiveScreen.Scanner) }
                    .testTag("hero_scan_card"),
                shape = RoundedCornerShape(24.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFF5A43C6),
                                    Color(0xFF6750D8),
                                    Color(0xFF8A75E8)
                                )
                            )
                        )
                ) {
                    // Subtle Hero Illustration Background
                    Image(
                        painter = painterResource(id = R.drawable.img_hero_scanner_1796698182900),
                        contentDescription = "Camera scanner illustration",
                        contentScale = ContentScale.Crop,
                        alpha = 0.24f,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(178.dp)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                color = Color.White.copy(alpha = 0.18f),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Text(
                                    text = "AI-Edge & Perspective Scanner",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }

                            Text(
                                text = "Scan your documents in seconds",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )

                            Button(
                                onClick = { viewModel.navigateTo(ActiveScreen.Scanner) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White,
                                    contentColor = Color(0xFF6750D8)
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.testTag("start_scanning_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CameraAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Start Scanning",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color.White.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.DocumentScanner,
                                contentDescription = "Scanner",
                                tint = Color.White,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }
                }
            }
        }

        // 3. Quick Tools Grid (All 8 Required Tools)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Quick PDF & Scanner Tools",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = { viewModel.selectTab(MainTab.TOOLS) }) {
                        Text("All Tools")
                    }
                }

                // Row 1: Scan Document | Image to PDF
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    QuickToolCard(
                        title = "Scan Document",
                        subtitle = "Camera, crop & filters",
                        icon = Icons.Default.CameraAlt,
                        accentColor = AccentScan,
                        onClick = { viewModel.navigateTo(ActiveScreen.Scanner) },
                        modifier = Modifier.weight(1f),
                        testTag = "quick_tool_scan"
                    )
                    QuickToolCard(
                        title = "Image to PDF",
                        subtitle = "JPG, PNG, WEBP to PDF",
                        icon = Icons.Default.AddPhotoAlternate,
                        accentColor = AccentImageToPdf,
                        onClick = { viewModel.navigateTo(ActiveScreen.ImageToPdf) },
                        modifier = Modifier.weight(1f),
                        testTag = "quick_tool_img2pdf"
                    )
                }

                // Row 2: Merge PDF | Split PDF
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    QuickToolCard(
                        title = "Merge PDF",
                        subtitle = "Combine multiple PDFs",
                        icon = Icons.AutoMirrored.Filled.MergeType,
                        accentColor = AccentMerge,
                        onClick = { viewModel.navigateTo(ActiveScreen.MergePdf()) },
                        modifier = Modifier.weight(1f),
                        testTag = "quick_tool_merge"
                    )
                    QuickToolCard(
                        title = "Split PDF",
                        subtitle = "Extract ranges & pages",
                        icon = Icons.AutoMirrored.Filled.CallSplit,
                        accentColor = AccentSplit,
                        onClick = { viewModel.navigateTo(ActiveScreen.SplitPdf()) },
                        modifier = Modifier.weight(1f),
                        testTag = "quick_tool_split"
                    )
                }

                // Row 3: OCR Text | Compress PDF
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    QuickToolCard(
                        title = "OCR Text",
                        subtitle = "English & Hindi ML Kit",
                        icon = Icons.Default.DocumentScanner,
                        accentColor = AccentOcr,
                        onClick = { viewModel.navigateTo(ActiveScreen.OcrText()) },
                        modifier = Modifier.weight(1f),
                        testTag = "quick_tool_ocr"
                    )
                    QuickToolCard(
                        title = "Compress PDF",
                        subtitle = "Reduce PDF file size",
                        icon = Icons.Default.Compress,
                        accentColor = AccentCompress,
                        onClick = { viewModel.navigateTo(ActiveScreen.CompressPdf()) },
                        modifier = Modifier.weight(1f),
                        testTag = "quick_tool_compress"
                    )
                }

                // Row 4: PDF Reader | Convert PDF
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    QuickToolCard(
                        title = "PDF Reader",
                        subtitle = "View, zoom & search",
                        icon = Icons.Default.MenuBook,
                        accentColor = AccentReader,
                        onClick = { viewModel.navigateTo(ActiveScreen.PdfReader()) },
                        modifier = Modifier.weight(1f),
                        testTag = "quick_tool_reader"
                    )
                    QuickToolCard(
                        title = "Convert PDF",
                        subtitle = "TXT↔PDF & PDF→Images",
                        icon = Icons.Default.SwapHoriz,
                        accentColor = AccentConvert,
                        onClick = { viewModel.navigateTo(ActiveScreen.ConvertPdf()) },
                        modifier = Modifier.weight(1f),
                        testTag = "quick_tool_convert"
                    )
                }
            }
        }

        // 4. Smart Folders Strip (Invoice, Certificate, Work, General)
        item {
            val folderDefs = listOf(
                Triple("Invoice", Color(0xFFE35B68), documents.count { it.folderName == "Invoice" }),
                Triple("Certificate", Color(0xFF24A879), documents.count { it.folderName == "Certificate" }),
                Triple("Work", Color(0xFF6750D8), documents.count { it.folderName == "Work" }),
                Triple("General", Color(0xFF0277BD), documents.count { it.folderName == "General" })
            )
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "My Folders",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    folderDefs.forEach { (folderName, color, count) ->
                        Card(
                            modifier = Modifier
                                .width(138.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    viewModel.setFolderFilter(folderName)
                                    viewModel.selectTab(MainTab.DOCUMENTS)
                                },
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(color.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Default.Folder,
                                        contentDescription = folderName,
                                        tint = color,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = folderName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "$count items",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. Recent Documents Section Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Recent Documents (${recentDocs.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                TextButton(
                    onClick = {
                        viewModel.setFolderFilter(null)
                        viewModel.selectTab(MainTab.DOCUMENTS)
                    }
                ) {
                    Text("View All")
                }
            }
        }

        if (recentDocs.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Default.PictureAsPdf,
                    title = "No Documents Found",
                    subtitle = "Start scanning a document or convert images to create your first PDF.",
                    actionLabel = "Scan Document",
                    onAction = { viewModel.navigateTo(ActiveScreen.Scanner) }
                )
            }
        } else {
            items(recentDocs, key = { it.id }) { doc ->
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
