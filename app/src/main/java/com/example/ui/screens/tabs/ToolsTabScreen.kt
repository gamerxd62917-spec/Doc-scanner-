package com.example.ui.screens.tabs

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.components.QuickToolCard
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

@Composable
fun ToolsTabScreen(
    viewModel: DocuScanViewModel,
    contentPadding: PaddingValues
) {
    val importPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importExternalPdf(uri, openImmediately = true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("tools_tab_screen"),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "PDF Toolkit & Scanner Suite",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "100% offline, local document processing with zero cloud uploads",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Category 1: Capture & OCR
        Text(
            text = "Scan & Text Extraction (OCR)",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            QuickToolCard(
                title = "Scan Document",
                subtitle = "Edge crop & 6 filters",
                icon = Icons.Default.CameraAlt,
                accentColor = AccentScan,
                onClick = { viewModel.navigateTo(ActiveScreen.Scanner) },
                modifier = Modifier.weight(1f)
            )
            QuickToolCard(
                title = "OCR Text (EN/HI)",
                subtitle = "ML Kit English & Hindi",
                icon = Icons.Default.DocumentScanner,
                accentColor = AccentOcr,
                onClick = { viewModel.navigateTo(ActiveScreen.OcrText()) },
                modifier = Modifier.weight(1f)
            )
        }

        // Category 2: Organize & Optimize PDFs
        Text(
            text = "Organize & Optimize PDFs",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            QuickToolCard(
                title = "Merge PDF",
                subtitle = "Combine multiple files",
                icon = Icons.AutoMirrored.Filled.MergeType,
                accentColor = AccentMerge,
                onClick = { viewModel.navigateTo(ActiveScreen.MergePdf()) },
                modifier = Modifier.weight(1f)
            )
            QuickToolCard(
                title = "Split PDF",
                subtitle = "Ranges & single pages",
                icon = Icons.AutoMirrored.Filled.CallSplit,
                accentColor = AccentSplit,
                onClick = { viewModel.navigateTo(ActiveScreen.SplitPdf()) },
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            QuickToolCard(
                title = "Compress PDF",
                subtitle = "Low, Recommended, High",
                icon = Icons.Default.Compress,
                accentColor = AccentCompress,
                onClick = { viewModel.navigateTo(ActiveScreen.CompressPdf()) },
                modifier = Modifier.weight(1f)
            )
            QuickToolCard(
                title = "PDF Reader",
                subtitle = "Zoom, search & share",
                icon = Icons.Default.MenuBook,
                accentColor = AccentReader,
                onClick = { viewModel.navigateTo(ActiveScreen.PdfReader()) },
                modifier = Modifier.weight(1f)
            )
        }

        // Category 3: PDF Conversion Tools
        Text(
            text = "PDF Conversion Tools",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            QuickToolCard(
                title = "Image to PDF",
                subtitle = "JPG, PNG, WEBP to PDF",
                icon = Icons.Default.AddPhotoAlternate,
                accentColor = AccentImageToPdf,
                onClick = { viewModel.navigateTo(ActiveScreen.ImageToPdf) },
                modifier = Modifier.weight(1f)
            )
            QuickToolCard(
                title = "TXT to PDF",
                subtitle = "Format plain text as PDF",
                icon = Icons.Default.Description,
                accentColor = AccentConvert,
                onClick = { viewModel.navigateTo(ActiveScreen.ConvertPdf(initialMode = 0)) },
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            QuickToolCard(
                title = "PDF to Images",
                subtitle = "Export pages as JPGs",
                icon = Icons.Default.Collections,
                accentColor = Color(0xFF00897B),
                onClick = { viewModel.navigateTo(ActiveScreen.ConvertPdf(initialMode = 1)) },
                modifier = Modifier.weight(1f)
            )
            QuickToolCard(
                title = "PDF to Text",
                subtitle = "Render & OCR PDF pages",
                icon = Icons.Default.Translate,
                accentColor = Color(0xFF5E35B1),
                onClick = { viewModel.navigateTo(ActiveScreen.OcrText()) },
                modifier = Modifier.weight(1f)
            )
        }

        // Category 4: Device Storage Import
        Text(
            text = "Storage Access Framework Import",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        QuickToolCard(
            title = "Import PDF from Device",
            subtitle = "Select any local PDF from Android storage into DocuScan",
            icon = Icons.Default.FileUpload,
            accentColor = Color(0xFF3949AB),
            onClick = { importPdfLauncher.launch(arrayOf("application/pdf")) },
            modifier = Modifier.fillMaxWidth()
        )
    }
}
