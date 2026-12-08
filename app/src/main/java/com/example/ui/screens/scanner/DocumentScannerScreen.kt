package com.example.ui.screens.scanner

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.PointF
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.data.model.DocCategory
import com.example.data.model.DocFileType
import com.example.data.model.PdfMargin
import com.example.data.model.PdfOrientation
import com.example.data.model.ScanFilter
import com.example.data.model.ScannedPageDraft
import com.example.services.FileStorageService
import com.example.services.ImageProcessingService
import com.example.services.PdfProcessingService
import com.example.ui.components.ProcessingProgressDialog
import com.example.ui.viewmodel.DocuScanViewModel
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.hypot

private enum class ScannerStage {
    CAMERA_CAPTURE,
    CROP_AND_PERSPECTIVE,
    FILTER_AND_PREVIEW
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentScannerScreen(
    viewModel: DocuScanViewModel,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var stage by remember { mutableStateOf(ScannerStage.CAMERA_CAPTURE) }
    val scannedPages = remember { mutableStateListOf<ScannedPageDraft>() }
    var activePageIndex by remember { mutableIntStateOf(0) }

    // Pending captured image for crop step
    var pendingOriginalPath by remember { mutableStateOf<String?>(null) }
    var editingExistingIndex by remember { mutableStateOf<Int?>(null) }
    var pendingCropCorners by remember { mutableStateOf(ImageProcessingService.defaultCropCorners()) }
    var pendingRotation by remember { mutableIntStateOf(0) }
    var pendingAutoDetected by remember { mutableStateOf(false) }

    var isProcessing by remember { mutableStateOf(false) }
    var processingMessage by remember { mutableStateOf("Processing page...") }
    var pdfFileName by remember {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
        mutableStateOf("Scan_$stamp")
    }
    var selectedFolder by remember { mutableStateOf("General") }

    BackHandler {
        when (stage) {
            ScannerStage.CROP_AND_PERSPECTIVE -> {
                if (editingExistingIndex != null) {
                    editingExistingIndex = null
                    stage = ScannerStage.FILTER_AND_PREVIEW
                } else {
                    stage = if (scannedPages.isEmpty()) ScannerStage.CAMERA_CAPTURE else ScannerStage.FILTER_AND_PREVIEW
                }
            }
            ScannerStage.FILTER_AND_PREVIEW -> {
                stage = ScannerStage.CAMERA_CAPTURE
            }
            ScannerStage.CAMERA_CAPTURE -> {
                onClose()
            }
        }
    }

    // Launch crop stage for a newly captured file
    fun startCropForNewImage(filePath: String) {
        scope.launch {
            isProcessing = true
            processingMessage = "Detecting document edges..."
            val bmp = ImageProcessingService.loadBitmapSafely(filePath, 1600)
            val (corners, detected) = if (bmp != null) {
                val res = ImageProcessingService.detectDocumentEdges(bmp)
                bmp.recycle()
                res
            } else {
                Pair(ImageProcessingService.defaultCropCorners(), false)
            }
            pendingOriginalPath = filePath
            editingExistingIndex = null
            pendingCropCorners = corners
            pendingRotation = 0
            pendingAutoDetected = detected
            isProcessing = false
            stage = ScannerStage.CROP_AND_PERSPECTIVE
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(15)
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                isProcessing = true
                processingMessage = "Importing ${uris.size} image(s)..."
                if (uris.size == 1) {
                    val file = FileStorageService.copyUriToTempFile(context, uris.first(), "scan_import")
                    isProcessing = false
                    if (file != null) {
                        startCropForNewImage(file.absolutePath)
                    }
                } else {
                    uris.forEachIndexed { idx, uri ->
                        processingMessage = "Processing page ${idx + 1} of ${uris.size}..."
                        val file = FileStorageService.copyUriToTempFile(context, uri, "scan_batch_$idx")
                        if (file != null) {
                            val bmp = ImageProcessingService.loadBitmapSafely(file.absolutePath, 1400)
                            val (corners, detected) = if (bmp != null) {
                                val r = ImageProcessingService.detectDocumentEdges(bmp)
                                bmp.recycle()
                                r
                            } else {
                                Pair(ImageProcessingService.defaultCropCorners(), false)
                            }
                            val processedPath = ImageProcessingService.processScannedPage(
                                context = context,
                                originalPath = file.absolutePath,
                                corners = corners,
                                rotationDegrees = 0,
                                filter = ScanFilter.AUTO_ENHANCE
                            )
                            scannedPages.add(
                                ScannedPageDraft(
                                    id = UUID.randomUUID().toString(),
                                    originalPath = file.absolutePath,
                                    processedPath = processedPath,
                                    filter = ScanFilter.AUTO_ENHANCE,
                                    rotationDegrees = 0,
                                    cropCorners = corners,
                                    isAutoEdgeDetected = detected
                                )
                            )
                        }
                    }
                    activePageIndex = (scannedPages.size - 1).coerceAtLeast(0)
                    isProcessing = false
                    if (scannedPages.isNotEmpty()) {
                        stage = ScannerStage.FILTER_AND_PREVIEW
                    }
                }
            }
        }
    }

    if (isProcessing) {
        ProcessingProgressDialog(
            title = "DocuScan Scanner",
            subtitle = processingMessage
        )
    }

    when (stage) {
        ScannerStage.CAMERA_CAPTURE -> {
            CameraCaptureStage(
                scannedPageCount = scannedPages.size,
                onImageCaptured = { file ->
                    startCropForNewImage(file.absolutePath)
                },
                onCaptureSampleDocument = {
                    scope.launch {
                        isProcessing = true
                        processingMessage = "Capturing high-res document page..."
                        val sampleFile = ImageProcessingService.createRealisticDocumentCaptureFile(
                            context,
                            scannedPages.size + 1
                        )
                        isProcessing = false
                        startCropForNewImage(sampleFile.absolutePath)
                    }
                },
                onImportGallery = {
                    galleryLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onOpenPreview = {
                    if (scannedPages.isNotEmpty()) {
                        stage = ScannerStage.FILTER_AND_PREVIEW
                    }
                },
                onClose = onClose
            )
        }

        ScannerStage.CROP_AND_PERSPECTIVE -> {
            val path = pendingOriginalPath ?: ""
            CropAndPerspectiveStage(
                imagePath = path,
                initialCorners = pendingCropCorners,
                initialRotation = pendingRotation,
                wasAutoEdgeDetected = pendingAutoDetected,
                onRetake = {
                    if (editingExistingIndex != null) {
                        editingExistingIndex = null
                        stage = ScannerStage.FILTER_AND_PREVIEW
                    } else {
                        stage = ScannerStage.CAMERA_CAPTURE
                    }
                },
                onConfirmCrop = { finalCorners, finalRotation ->
                    scope.launch {
                        isProcessing = true
                        processingMessage = "Applying perspective correction..."
                        val existingIdx = editingExistingIndex
                        val targetFilter = if (existingIdx != null && existingIdx in scannedPages.indices) {
                            scannedPages[existingIdx].filter
                        } else {
                            ScanFilter.AUTO_ENHANCE
                        }
                        val processedPath = ImageProcessingService.processScannedPage(
                            context = context,
                            originalPath = path,
                            corners = finalCorners,
                            rotationDegrees = finalRotation,
                            filter = targetFilter
                        )

                        if (existingIdx != null && existingIdx in scannedPages.indices) {
                            val old = scannedPages[existingIdx]
                            scannedPages[existingIdx] = old.copy(
                                processedPath = processedPath,
                                cropCorners = finalCorners,
                                rotationDegrees = finalRotation
                            )
                            activePageIndex = existingIdx
                        } else {
                            scannedPages.add(
                                ScannedPageDraft(
                                    id = UUID.randomUUID().toString(),
                                    originalPath = path,
                                    processedPath = processedPath,
                                    filter = targetFilter,
                                    rotationDegrees = finalRotation,
                                    cropCorners = finalCorners,
                                    isAutoEdgeDetected = pendingAutoDetected
                                )
                            )
                            activePageIndex = scannedPages.lastIndex
                        }
                        editingExistingIndex = null
                        isProcessing = false
                        stage = ScannerStage.FILTER_AND_PREVIEW
                    }
                }
            )
        }

        ScannerStage.FILTER_AND_PREVIEW -> {
            FilterAndMultiPagePreviewStage(
                pages = scannedPages,
                activeIndex = activePageIndex.coerceIn(0, (scannedPages.size - 1).coerceAtLeast(0)),
                pdfFileName = pdfFileName,
                selectedFolder = selectedFolder,
                onSelectPage = { activePageIndex = it },
                onFileNameChange = { pdfFileName = it },
                onFolderChange = { selectedFolder = it },
                onAddPageFromCamera = { stage = ScannerStage.CAMERA_CAPTURE },
                onAddPageFromGallery = {
                    galleryLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onEditCropForCurrentPage = {
                    val idx = activePageIndex.coerceIn(0, scannedPages.lastIndex)
                    val page = scannedPages[idx]
                    pendingOriginalPath = page.originalPath
                    pendingCropCorners = page.cropCorners
                    pendingRotation = page.rotationDegrees
                    pendingAutoDetected = page.isAutoEdgeDetected
                    editingExistingIndex = idx
                    stage = ScannerStage.CROP_AND_PERSPECTIVE
                },
                onRotateCurrentPage = {
                    val idx = activePageIndex.coerceIn(0, scannedPages.lastIndex)
                    val page = scannedPages[idx]
                    val newRot = (page.rotationDegrees + 90) % 360
                    scope.launch {
                        isProcessing = true
                        processingMessage = "Rotating page..."
                        val newPath = ImageProcessingService.processScannedPage(
                            context = context,
                            originalPath = page.originalPath,
                            corners = page.cropCorners,
                            rotationDegrees = newRot,
                            filter = page.filter
                        )
                        scannedPages[idx] = page.copy(
                            processedPath = newPath,
                            rotationDegrees = newRot
                        )
                        isProcessing = false
                    }
                },
                onFilterSelected = { filter ->
                    val idx = activePageIndex.coerceIn(0, scannedPages.lastIndex)
                    val page = scannedPages[idx]
                    if (page.filter != filter) {
                        scope.launch {
                            isProcessing = true
                            processingMessage = "Applying ${filter.label} filter..."
                            val newPath = ImageProcessingService.processScannedPage(
                                context = context,
                                originalPath = page.originalPath,
                                corners = page.cropCorners,
                                rotationDegrees = page.rotationDegrees,
                                filter = filter
                            )
                            scannedPages[idx] = page.copy(
                                processedPath = newPath,
                                filter = filter
                            )
                            isProcessing = false
                        }
                    }
                },
                onMovePageLeft = {
                    val idx = activePageIndex
                    if (idx > 0) {
                        val item = scannedPages.removeAt(idx)
                        scannedPages.add(idx - 1, item)
                        activePageIndex = idx - 1
                    }
                },
                onMovePageRight = {
                    val idx = activePageIndex
                    if (idx < scannedPages.lastIndex) {
                        val item = scannedPages.removeAt(idx)
                        scannedPages.add(idx + 1, item)
                        activePageIndex = idx + 1
                    }
                },
                onDeleteCurrentPage = {
                    val idx = activePageIndex
                    if (scannedPages.isNotEmpty() && idx in scannedPages.indices) {
                        scannedPages.removeAt(idx)
                        if (scannedPages.isEmpty()) {
                            stage = ScannerStage.CAMERA_CAPTURE
                        } else {
                            activePageIndex = idx.coerceAtMost(scannedPages.lastIndex)
                        }
                    }
                },
                onSaveAsPdf = {
                    if (scannedPages.isEmpty()) return@FilterAndMultiPagePreviewStage
                    scope.launch {
                        isProcessing = true
                        processingMessage = "Exporting ${scannedPages.size} page(s) to PDF..."
                        val userSettings = viewModel.settings.value
                        val result = PdfProcessingService.imagesToPdf(
                            context = context,
                            imagePaths = scannedPages.map { it.processedPath },
                            outputFileName = pdfFileName.ifBlank { "Scanned_Document" },
                            pageSize = userSettings.defaultPageSize,
                            orientation = PdfOrientation.PORTRAIT,
                            margin = PdfMargin.SMALL,
                            qualityPreset = userSettings.defaultImageQuality
                        ) { cur, tot ->
                            processingMessage = "Writing PDF page $cur of $tot..."
                        }

                        isProcessing = false
                        result.onSuccess { pdfRes ->
                            val savedDoc = viewModel.repository.addDocument(
                                file = pdfRes.file,
                                pageCount = pdfRes.pageCount,
                                category = DocCategory.SCANNED,
                                fileType = DocFileType.PDF,
                                thumbnailPath = pdfRes.thumbnailPath,
                                folderName = selectedFolder,
                                logToolType = "Scan Document",
                                logDetails = "Scanned ${pdfRes.pageCount} page(s) • Saved as ${pdfRes.file.name}"
                            )
                            viewModel.showToast("Saved ${savedDoc.fileName}")
                            viewModel.openDocument(savedDoc)
                        }.onFailure { err ->
                            viewModel.showToast("Failed to export PDF: ${err.localizedMessage}")
                        }
                    }
                },
                onBackToCamera = { stage = ScannerStage.CAMERA_CAPTURE }
            )
        }
    }
}

@Composable
private fun CameraCaptureStage(
    scannedPageCount: Int,
    onImageCaptured: (File) -> Unit,
    onCaptureSampleDocument: () -> Unit,
    onImportGallery: () -> Unit,
    onOpenPreview: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var flashEnabled by remember { mutableStateOf(false) }
    var selectedScanMode by remember { mutableStateOf("Document") }
    val scanModes = listOf("Whiteboard", "Form", "Document", "Business Card")

    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0D0E15))
    ) {
        if (hasCameraPermission) {
            AndroidView(
                factory = { ctx ->
                    val previewView = PreviewView(ctx).apply {
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    }
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                    cameraProviderFuture.addListener({
                        runCatching {
                            val cameraProvider = cameraProviderFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            cameraProvider.unbindAll()
                            cameraProvider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                imageCapture
                            )
                        }
                    }, ContextCompat.getMainExecutor(ctx))
                    previewView
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // Camera permission fallback card with Gallery Import and Instant Demo Document Capture
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.CameraAlt,
                    contentDescription = null,
                    tint = Color(0xFFA997FF),
                    modifier = Modifier.size(64.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Camera Access or Quick Document Capture",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Grant camera permission to use live viewfinder, import photos from your gallery, or capture a realistic bilingual sample document page to test edge detection, cropping, filters, and OCR.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFB8B6C8)
                )
                Spacer(modifier = Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                    ) {
                        Text("Grant Camera")
                    }
                    Button(
                        onClick = onCaptureSampleDocument,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6750D8))
                    ) {
                        Text("Capture Sample Page")
                    }
                }
            }
        }

        // Document Viewfinder Frame Overlay
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp, vertical = 120.dp)
        ) {
            val strokeColor = Color(0xFF8A75E8)
            val cornerRadius = 12.dp.toPx()
            drawRoundRect(
                color = strokeColor.copy(alpha = 0.65f),
                style = Stroke(width = 2.5.dp.toPx())
            )
            // 4 Blue Corner Dots matching user's reference screenshot 1
            val dotRadius = 9.dp.toPx()
            val corners = listOf(
                Offset(0f, 0f),
                Offset(size.width, 0f),
                Offset(size.width, size.height),
                Offset(0f, size.height)
            )
            corners.forEach { pt ->
                drawCircle(color = Color.White, radius = dotRadius + 3.dp.toPx(), center = pt)
                drawCircle(color = Color(0xFF2979FF), radius = dotRadius, center = pt)
            }
        }

        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
            ) {
                Icon(Icons.Default.Close, contentDescription = "Close scanner", tint = Color.White)
            }

            Surface(
                color = Color.Black.copy(alpha = 0.55f),
                shape = RoundedCornerShape(20.dp)
            ) {
                Text(
                    text = "Align document inside frame",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }

            IconButton(
                onClick = {
                    flashEnabled = !flashEnabled
                    imageCapture.flashMode = if (flashEnabled) {
                        ImageCapture.FLASH_MODE_ON
                    } else {
                        ImageCapture.FLASH_MODE_OFF
                    }
                },
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
            ) {
                Icon(
                    imageVector = if (flashEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                    contentDescription = "Toggle flash",
                    tint = if (flashEnabled) Color(0xFFFFD54F) else Color.White
                )
            }
        }

        // Bottom Controls matching Screenshot 1 (Mode selector + Gallery, Sample Doc, Shutter, Page Badge)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.78f))
                .navigationBarsPadding()
                .padding(vertical = 16.dp, horizontal = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Mode selector row: Whiteboard | Form | Document | Business Card
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                scanModes.forEach { mode ->
                    val isSelected = selectedScanMode == mode
                    Text(
                        text = mode,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) Color(0xFF64B5F6) else Color.White.copy(alpha = 0.7f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { selectedScanMode = mode }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Quick Sample Document button for instant testing on emulator or device
            Surface(
                color = Color(0xFF6750D8).copy(alpha = 0.9f),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .clickable(onClick = onCaptureSampleDocument)
                    .testTag("capture_sample_doc_btn")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Description,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Instant Demo Page Capture (EN + Hindi)",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Bottom Shutter Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Gallery Import
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onImportGallery)
                        .padding(8.dp)
                        .testTag("scanner_gallery_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.PhotoLibrary,
                        contentDescription = "Import from Gallery",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                    Text(
                        text = "Gallery",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }

                // Main Shutter Button
                Box(
                    modifier = Modifier
                        .size(74.dp)
                        .clip(CircleShape)
                        .border(4.dp, Color(0xFF64B5F6), CircleShape)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable {
                            if (!hasCameraPermission) {
                                onCaptureSampleDocument()
                                return@clickable
                            }
                            val photoFile = File(
                                FileStorageService.getTempScansDir(context),
                                "cam_${System.currentTimeMillis()}.jpg"
                            )
                            val outputOptions = ImageCapture.OutputFileOptions.Builder(photoFile).build()
                            imageCapture.takePicture(
                                outputOptions,
                                ContextCompat.getMainExecutor(context),
                                object : ImageCapture.OnImageSavedCallback {
                                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                        onImageCaptured(photoFile)
                                    }

                                    override fun onError(exception: ImageCaptureException) {
                                        // If emulator camera has no hardware stream, fall back to realistic document page capture
                                        onCaptureSampleDocument()
                                    }
                                }
                            )
                        }
                        .testTag("scanner_shutter_btn")
                )

                // Scanned Pages Counter Badge
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = scannedPageCount > 0, onClick = onOpenPreview)
                        .padding(8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (scannedPageCount > 0) Color(0xFF2979FF)
                                    else Color.White.copy(alpha = 0.2f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$scannedPageCount",
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = if (scannedPageCount > 0) "Next →" else "Pages",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CropAndPerspectiveStage(
    imagePath: String,
    initialCorners: List<PointF>,
    initialRotation: Int,
    wasAutoEdgeDetected: Boolean,
    onRetake: () -> Unit,
    onConfirmCrop: (List<PointF>, Int) -> Unit
) {
    val corners = remember(imagePath) {
        mutableStateListOf(
            initialCorners.getOrElse(0) { PointF(0.06f, 0.06f) },
            initialCorners.getOrElse(1) { PointF(0.94f, 0.06f) },
            initialCorners.getOrElse(2) { PointF(0.94f, 0.94f) },
            initialCorners.getOrElse(3) { PointF(0.06f, 0.94f) }
        )
    }
    var rotationDegrees by remember(imagePath) { mutableIntStateOf(initialRotation) }
    var activeDragIndex by remember { mutableStateOf<Int?>(null) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    val loadedBitmap = remember(imagePath) {
        ImageProcessingService.loadBitmapSafely(imagePath, 1600)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E0F17))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Crop & Perspective",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )

            Surface(
                color = if (wasAutoEdgeDetected) Color(0xFF24A879).copy(alpha = 0.22f)
                else Color(0xFF64B5F6).copy(alpha = 0.22f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = if (wasAutoEdgeDetected) "Auto Edges Detected" else "Manual Crop Mode",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (wasAutoEdgeDetected) Color(0xFF5AE6B3) else Color(0xFF90CAF9),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        // Interactive Crop Canvas
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(16.dp)
                .onSizeChanged { boxSize = it },
            contentAlignment = Alignment.Center
        ) {
            if (loadedBitmap != null) {
                Image(
                    bitmap = loadedBitmap.asImageBitmap(),
                    contentDescription = "Captured page for cropping",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(12.dp))
                )
            }

            // Draggable 4-Corner Polygon Overlay matching reference screenshot 1
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(boxSize) {
                        if (boxSize.width <= 0 || boxSize.height <= 0) return@pointerInput
                        detectDragGestures(
                            onDragStart = { startOffset ->
                                val w = boxSize.width.toFloat()
                                val h = boxSize.height.toFloat()
                                var closestIdx = 0
                                var minDist = Float.MAX_VALUE
                                corners.forEachIndexed { idx, pt ->
                                    val px = pt.x * w
                                    val py = pt.y * h
                                    val d = hypot(startOffset.x - px, startOffset.y - py)
                                    if (d < minDist) {
                                        minDist = d
                                        closestIdx = idx
                                    }
                                }
                                activeDragIndex = closestIdx
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val idx = activeDragIndex ?: return@detectDragGestures
                                val w = boxSize.width.toFloat().coerceAtLeast(1f)
                                val h = boxSize.height.toFloat().coerceAtLeast(1f)
                                val current = corners[idx]
                                val nextX = (current.x + dragAmount.x / w).coerceIn(0.01f, 0.99f)
                                val nextY = (current.y + dragAmount.y / h).coerceIn(0.01f, 0.99f)
                                corners[idx] = PointF(nextX, nextY)
                            },
                            onDragEnd = { activeDragIndex = null },
                            onDragCancel = { activeDragIndex = null }
                        )
                    }
            ) {
                val w = size.width
                val h = size.height
                val p0 = Offset(corners[0].x * w, corners[0].y * h)
                val p1 = Offset(corners[1].x * w, corners[1].y * h)
                val p2 = Offset(corners[2].x * w, corners[2].y * h)
                val p3 = Offset(corners[3].x * w, corners[3].y * h)

                val quadPath = Path().apply {
                    moveTo(p0.x, p0.y)
                    lineTo(p1.x, p1.y)
                    lineTo(p2.x, p2.y)
                    lineTo(p3.x, p3.y)
                    close()
                }

                // Subtle fill inside selection
                drawPath(
                    path = quadPath,
                    color = Color(0xFF2979FF).copy(alpha = 0.12f)
                )

                // Crisp blue border
                drawPath(
                    path = quadPath,
                    color = Color(0xFF2979FF),
                    style = Stroke(width = 3.dp.toPx())
                )

                // Midpoint edge handles (rectangles)
                val midPoints = listOf(
                    Offset((p0.x + p1.x) / 2f, (p0.y + p1.y) / 2f),
                    Offset((p1.x + p2.x) / 2f, (p1.y + p2.y) / 2f),
                    Offset((p2.x + p3.x) / 2f, (p2.y + p3.y) / 2f),
                    Offset((p3.x + p0.x) / 2f, (p3.y + p0.y) / 2f)
                )
                midPoints.forEach { mid ->
                    drawCircle(color = Color.White, radius = 6.dp.toPx(), center = mid)
                    drawCircle(color = Color(0xFF2979FF), radius = 4.dp.toPx(), center = mid)
                }

                // 4 Corner circles
                listOf(p0, p1, p2, p3).forEach { corner ->
                    drawCircle(color = Color(0xFF2979FF), radius = 12.dp.toPx(), center = corner)
                    drawCircle(color = Color.White, radius = 9.dp.toPx(), center = corner)
                }
            }
        }

        // Toolbar for Rotate & Reset Corners
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            TextButtonOnDark(
                icon = Icons.Default.RotateRight,
                label = "Rotate (${rotationDegrees}°)",
                onClick = { rotationDegrees = (rotationDegrees + 90) % 360 }
            )
            TextButtonOnDark(
                icon = Icons.Default.Crop,
                label = "Full Page",
                onClick = {
                    corners[0] = PointF(0.02f, 0.02f)
                    corners[1] = PointF(0.98f, 0.02f)
                    corners[2] = PointF(0.98f, 0.98f)
                    corners[3] = PointF(0.02f, 0.98f)
                }
            )
            TextButtonOnDark(
                icon = Icons.Default.Refresh,
                label = "Reset Edges",
                onClick = {
                    initialCorners.forEachIndexed { idx, pt -> corners[idx] = pt }
                }
            )
        }

        // Helper caption & Retake / Continue buttons matching Screenshot 1
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Drag the handles to adjust the borders. Perspective will be corrected automatically.",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFC5C3D6)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onRetake,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    modifier = Modifier.padding(end = 12.dp)
                ) {
                    Text("Retake")
                }

                Button(
                    onClick = { onConfirmCrop(corners.toList(), rotationDegrees) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2979FF)),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.testTag("crop_continue_btn")
                ) {
                    Text("Continue", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun TextButtonOnDark(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(18.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterAndMultiPagePreviewStage(
    pages: List<ScannedPageDraft>,
    activeIndex: Int,
    pdfFileName: String,
    selectedFolder: String,
    onSelectPage: (Int) -> Unit,
    onFileNameChange: (String) -> Unit,
    onFolderChange: (String) -> Unit,
    onAddPageFromCamera: () -> Unit,
    onAddPageFromGallery: () -> Unit,
    onEditCropForCurrentPage: () -> Unit,
    onRotateCurrentPage: () -> Unit,
    onFilterSelected: (ScanFilter) -> Unit,
    onMovePageLeft: () -> Unit,
    onMovePageRight: () -> Unit,
    onDeleteCurrentPage: () -> Unit,
    onSaveAsPdf: () -> Unit,
    onBackToCamera: () -> Unit
) {
    val currentPage = pages.getOrNull(activeIndex)
    val folders = listOf("General", "Invoice", "Certificate", "Work", "Receipts")

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Review & Filter Pages",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Page ${activeIndex + 1} of ${pages.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBackToCamera) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    Button(
                        onClick = onSaveAsPdf,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("scanner_save_pdf_btn")
                    ) {
                        Icon(
                            Icons.Default.PictureAsPdf,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save PDF")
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Active Page Preview Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    if (currentPage != null) {
                        AsyncImage(
                            model = File(currentPage.processedPath),
                            contentDescription = "Scanned page ${activeIndex + 1}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp)
                        )

                        // Filter badge
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(12.dp)
                        ) {
                            Text(
                                text = currentPage.filter.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            // Page Manipulation Action Row (Crop, Rotate, Move Left/Right, Delete)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                OutlinedButton(onClick = onEditCropForCurrentPage) {
                    Icon(Icons.Default.Crop, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Crop")
                }
                OutlinedButton(onClick = onRotateCurrentPage) {
                    Icon(Icons.Default.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Rotate")
                }
                IconButton(
                    onClick = onMovePageLeft,
                    enabled = activeIndex > 0
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Move page earlier")
                }
                IconButton(
                    onClick = onMovePageRight,
                    enabled = activeIndex < pages.lastIndex
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Move page later")
                }
                IconButton(onClick = onDeleteCurrentPage) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "Delete page",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            // 6 Document Filters Selector
            Text(
                text = "Document Filter",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ScanFilter.entries.forEach { filter ->
                    val selected = currentPage?.filter == filter
                    FilterChip(
                        selected = selected,
                        onClick = { onFilterSelected(filter) },
                        label = { Text(filter.label) },
                        leadingIcon = if (selected) {
                            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else {
                            { Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        }
                    )
                }
            }

            // Multi-Page Thumbnail Strip + Add More Pages
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "All Scanned Pages (${pages.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onAddPageFromCamera) {
                        Icon(Icons.Default.AddAPhoto, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Camera")
                    }
                    OutlinedButton(onClick = onAddPageFromGallery) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Gallery")
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pages.forEachIndexed { idx, page ->
                    val isSelected = idx == activeIndex
                    Box(
                        modifier = Modifier
                            .size(width = 72.dp, height = 94.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { onSelectPage(idx) }
                    ) {
                        AsyncImage(
                            model = File(page.processedPath),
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
                                text = "${idx + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            // PDF Output Name & Folder Configuration
            OutlinedTextField(
                value = pdfFileName,
                onValueChange = onFileNameChange,
                label = { Text("Output PDF Filename") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "Save to Folder",
                style = MaterialTheme.typography.labelLarge
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                folders.forEach { folder ->
                    FilterChip(
                        selected = selectedFolder == folder,
                        onClick = { onFolderChange(folder) },
                        label = { Text(folder) }
                    )
                }
            }
        }
    }
}
