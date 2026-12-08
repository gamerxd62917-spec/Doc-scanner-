package com.example.ui.screens.pdf

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RotateRight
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
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.DocCategory
import com.example.data.model.DocFileType
import com.example.data.model.ImageQualityPreset
import com.example.data.model.PdfMargin
import com.example.data.model.PdfOrientation
import com.example.data.model.PdfPageSize
import com.example.services.FileStorageService
import com.example.services.ImageProcessingService
import com.example.services.PdfProcessingService
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ProcessingProgressDialog
import com.example.ui.viewmodel.DocuScanViewModel
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageToPdfScreen(
    viewModel: DocuScanViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val userSettings by viewModel.settings.collectAsState()

    val selectedImagePaths = remember { mutableStateListOf<String>() }
    val imageRotations = remember { mutableStateMapOf<String, Int>() }

    var selectedPageSize by remember(userSettings.defaultPageSize) {
        mutableStateOf(userSettings.defaultPageSize)
    }
    var selectedOrientation by remember { mutableStateOf(PdfOrientation.PORTRAIT) }
    var selectedMargin by remember { mutableStateOf(PdfMargin.NORMAL) }
    var selectedQuality by remember(userSettings.defaultImageQuality) {
        mutableStateOf(userSettings.defaultImageQuality)
    }
    var customFileName by remember {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
        mutableStateOf("Images_to_PDF_$stamp")
    }

    var isGenerating by remember { mutableStateOf(false) }
    var curProgress by remember { mutableIntStateOf(0) }
    var totalProgress by remember { mutableIntStateOf(0) }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(20)
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                uris.forEachIndexed { idx, uri ->
                    val file = FileStorageService.copyUriToTempFile(context, uri, "img2pdf_$idx")
                    if (file != null) {
                        selectedImagePaths.add(file.absolutePath)
                    }
                }
            }
        }
    }

    if (isGenerating) {
        ProcessingProgressDialog(
            title = "Generating PDF",
            subtitle = "Converting images to ${selectedPageSize.label} PDF",
            currentStep = curProgress,
            totalSteps = totalProgress
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Image to PDF",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "JPG, JPEG, PNG & WEBP supported",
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
            // Action buttons to select images from gallery or add a sample page
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        imagePickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("img2pdf_pick_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.AddPhotoAlternate, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Select Images")
                }

                OutlinedButton(
                    onClick = {
                        scope.launch {
                            val sample = ImageProcessingService.createRealisticDocumentCaptureFile(
                                context,
                                selectedImagePaths.size + 1
                            )
                            selectedImagePaths.add(sample.absolutePath)
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("img2pdf_add_sample_btn")
                ) {
                    Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Sample Page")
                }
            }

            if (selectedImagePaths.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Default.AddPhotoAlternate,
                    title = "No Images Selected Yet",
                    subtitle = "Select multiple JPG, PNG, or WEBP photos from your device gallery or add a sample page to convert into a multi-page PDF.",
                    actionLabel = "Browse Gallery Images",
                    onAction = {
                        imagePickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                )
            } else {
                Text(
                    text = "Selected Pages (${selectedImagePaths.size}) • Reorder or Rotate",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    selectedImagePaths.forEachIndexed { index, path ->
                        val file = File(path)
                        val rot = imageRotations[path] ?: 0
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                                ) {
                                    AsyncImage(
                                        model = file,
                                        contentDescription = file.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .rotate(rot.toFloat())
                                    )
                                    Surface(
                                        color = MaterialTheme.colorScheme.primary,
                                        shape = RoundedCornerShape(bottomEnd = 8.dp),
                                        modifier = Modifier.align(Alignment.TopStart)
                                    ) {
                                        Text(
                                            text = "#${index + 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = file.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${FileStorageService.formatFileSize(file.length())} • Rotation: ${rot}°",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        imageRotations[path] = ((imageRotations[path] ?: 0) + 90) % 360
                                    }
                                ) {
                                    Icon(Icons.Default.RotateRight, contentDescription = "Rotate 90°")
                                }

                                IconButton(
                                    onClick = {
                                        if (index > 0) {
                                            val item = selectedImagePaths.removeAt(index)
                                            selectedImagePaths.add(index - 1, item)
                                        }
                                    },
                                    enabled = index > 0
                                ) {
                                    Icon(Icons.Default.ArrowUpward, contentDescription = "Move Up")
                                }

                                IconButton(
                                    onClick = {
                                        if (index < selectedImagePaths.lastIndex) {
                                            val item = selectedImagePaths.removeAt(index)
                                            selectedImagePaths.add(index + 1, item)
                                        }
                                    },
                                    enabled = index < selectedImagePaths.lastIndex
                                ) {
                                    Icon(Icons.Default.ArrowDownward, contentDescription = "Move Down")
                                }

                                IconButton(
                                    onClick = {
                                        selectedImagePaths.removeAt(index)
                                        imageRotations.remove(path)
                                    }
                                ) {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        contentDescription = "Remove image",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // PDF Layout & Quality Settings Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "PDF Configuration",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    OutlinedTextField(
                        value = customFileName,
                        onValueChange = { customFileName = it },
                        label = { Text("Custom PDF Filename") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Page Size
                    Text("Page Size", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PdfPageSize.entries.forEach { size ->
                            FilterChip(
                                selected = selectedPageSize == size,
                                onClick = { selectedPageSize = size },
                                label = { Text(size.label) }
                            )
                        }
                    }

                    // Orientation
                    Text("Page Orientation", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PdfOrientation.entries.forEach { orientation ->
                            FilterChip(
                                selected = selectedOrientation == orientation,
                                onClick = { selectedOrientation = orientation },
                                label = { Text(orientation.label) }
                            )
                        }
                    }

                    // Margins
                    Text("Page Margins", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PdfMargin.entries.forEach { margin ->
                            FilterChip(
                                selected = selectedMargin == margin,
                                onClick = { selectedMargin = margin },
                                label = { Text(margin.label) }
                            )
                        }
                    }

                    // Image Quality
                    Text("Image Quality", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ImageQualityPreset.entries.forEach { quality ->
                            FilterChip(
                                selected = selectedQuality == quality,
                                onClick = { selectedQuality = quality },
                                label = { Text(quality.label) }
                            )
                        }
                    }
                }
            }

            Button(
                onClick = {
                    if (selectedImagePaths.isEmpty()) {
                        viewModel.showToast("Please select at least 1 image first")
                        return@Button
                    }
                    scope.launch {
                        isGenerating = true
                        curProgress = 0
                        totalProgress = selectedImagePaths.size
                        val res = PdfProcessingService.imagesToPdf(
                            context = context,
                            imagePaths = selectedImagePaths.toList(),
                            outputFileName = customFileName.ifBlank { "Image_to_PDF" },
                            pageSize = selectedPageSize,
                            orientation = selectedOrientation,
                            margin = selectedMargin,
                            qualityPreset = selectedQuality,
                            rotationsDegrees = imageRotations.toMap()
                        ) { cur, tot ->
                            curProgress = cur
                            totalProgress = tot
                        }
                        isGenerating = false
                        res.onSuccess { generated ->
                            val saved = viewModel.repository.addDocument(
                                file = generated.file,
                                pageCount = generated.pageCount,
                                category = DocCategory.IMAGE_TO_PDF,
                                fileType = DocFileType.PDF,
                                thumbnailPath = generated.thumbnailPath,
                                folderName = userSettings.defaultFolder,
                                logToolType = "Image to PDF",
                                logDetails = "Converted ${generated.pageCount} image(s) • ${selectedPageSize.name} ${selectedOrientation.label}"
                            )
                            viewModel.showToast("Created ${saved.fileName}")
                            viewModel.openDocument(saved)
                        }.onFailure { err ->
                            viewModel.showToast("Error: ${err.localizedMessage}")
                        }
                    }
                },
                enabled = selectedImagePaths.isNotEmpty(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("img2pdf_generate_btn")
            ) {
                Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Generate PDF (${selectedImagePaths.size} Pages)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
