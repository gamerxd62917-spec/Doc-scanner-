package com.example

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.screens.ocr.OcrScreen
import com.example.ui.screens.pdf.CompressPdfScreen
import com.example.ui.screens.pdf.ConvertPdfScreen
import com.example.ui.screens.pdf.ImageToPdfScreen
import com.example.ui.screens.pdf.MergePdfScreen
import com.example.ui.screens.pdf.PdfReaderScreen
import com.example.ui.screens.pdf.SplitPdfScreen
import com.example.ui.screens.scanner.DocumentScannerScreen
import com.example.ui.screens.tabs.DocumentsTabScreen
import com.example.ui.screens.tabs.HistoryTabScreen
import com.example.ui.screens.tabs.HomeTabScreen
import com.example.ui.screens.tabs.SettingsTabScreen
import com.example.ui.screens.tabs.ToolsTabScreen
import com.example.ui.theme.DocuScanTheme
import com.example.ui.viewmodel.ActiveScreen
import com.example.ui.viewmodel.DocuScanViewModel
import com.example.ui.viewmodel.MainTab

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val docuScanViewModel: DocuScanViewModel = viewModel()
            val userSettings by docuScanViewModel.settings.collectAsState()

            DocuScanTheme(themeMode = userSettings.themeMode) {
                DocuScanRootApp(viewModel = docuScanViewModel)
            }
        }
    }
}

@Composable
fun DocuScanRootApp(viewModel: DocuScanViewModel) {
    val context = LocalContext.current
    val selectedTab by viewModel.selectedTab.collectAsState()
    val activeScreen by viewModel.activeScreen.collectAsState()
    val toastMessage by viewModel.toastMessage.collectAsState()
    val pendingExportFile by viewModel.pendingExportFile.collectAsState()

    val safCreateDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { targetUri ->
        viewModel.completeSafExport(targetUri)
    }

    LaunchedEffect(pendingExportFile) {
        val file = pendingExportFile
        if (file != null) {
            safCreateDocLauncher.launch(file.name)
        }
    }

    LaunchedEffect(toastMessage) {
        val msg = toastMessage
        if (msg != null) {
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            viewModel.clearToast()
        }
    }

    Crossfade(targetState = activeScreen, label = "root_screen_transition") { screen ->
        when (screen) {
            is ActiveScreen.MainTabs -> {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    floatingActionButton = {
                        if (selectedTab == MainTab.HOME || selectedTab == MainTab.DOCUMENTS) {
                            ExtendedFloatingActionButton(
                                onClick = { viewModel.navigateTo(ActiveScreen.Scanner) },
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                icon = {
                                    Icon(
                                        imageVector = Icons.Default.CameraAlt,
                                        contentDescription = "Scan"
                                    )
                                },
                                text = {
                                    Text(
                                        text = "Scan",
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                modifier = Modifier.testTag("main_fab_scan")
                            )
                        }
                    },
                    bottomBar = {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.testTag("bottom_nav_bar")
                        ) {
                            MainTab.entries.forEach { tab ->
                                val isSelected = selectedTab == tab
                                val icon = when (tab) {
                                    MainTab.HOME -> if (isSelected) Icons.Filled.Home else Icons.Outlined.Home
                                    MainTab.TOOLS -> if (isSelected) Icons.Filled.Build else Icons.Outlined.Build
                                    MainTab.DOCUMENTS -> if (isSelected) Icons.Filled.Folder else Icons.Outlined.Folder
                                    MainTab.HISTORY -> if (isSelected) Icons.Filled.History else Icons.Outlined.History
                                    MainTab.SETTINGS -> if (isSelected) Icons.Filled.Settings else Icons.Outlined.Settings
                                }
                                NavigationBarItem(
                                    selected = isSelected,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = { Icon(imageVector = icon, contentDescription = tab.title) },
                                    label = {
                                        Text(
                                            text = tab.title,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                    ),
                                    modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    when (selectedTab) {
                        MainTab.HOME -> HomeTabScreen(viewModel = viewModel, contentPadding = innerPadding)
                        MainTab.TOOLS -> ToolsTabScreen(viewModel = viewModel, contentPadding = innerPadding)
                        MainTab.DOCUMENTS -> DocumentsTabScreen(viewModel = viewModel, contentPadding = innerPadding)
                        MainTab.HISTORY -> HistoryTabScreen(viewModel = viewModel, contentPadding = innerPadding)
                        MainTab.SETTINGS -> SettingsTabScreen(viewModel = viewModel, contentPadding = innerPadding)
                    }
                }
            }

            is ActiveScreen.Scanner -> {
                DocumentScannerScreen(
                    viewModel = viewModel,
                    onClose = { viewModel.navigateBackToMain() }
                )
            }

            is ActiveScreen.ImageToPdf -> {
                ImageToPdfScreen(
                    viewModel = viewModel,
                    onBack = { viewModel.navigateBackToMain() }
                )
            }

            is ActiveScreen.MergePdf -> {
                MergePdfScreen(
                    viewModel = viewModel,
                    preselectedDocId = screen.preselectedDocId,
                    onBack = { viewModel.navigateBackToMain() }
                )
            }

            is ActiveScreen.SplitPdf -> {
                SplitPdfScreen(
                    viewModel = viewModel,
                    preselectedDocId = screen.preselectedDocId,
                    onBack = { viewModel.navigateBackToMain() }
                )
            }

            is ActiveScreen.OcrText -> {
                OcrScreen(
                    viewModel = viewModel,
                    preselectedDocId = screen.preselectedDocId,
                    onBack = { viewModel.navigateBackToMain() }
                )
            }

            is ActiveScreen.CompressPdf -> {
                CompressPdfScreen(
                    viewModel = viewModel,
                    preselectedDocId = screen.preselectedDocId,
                    onBack = { viewModel.navigateBackToMain() }
                )
            }

            is ActiveScreen.PdfReader -> {
                PdfReaderScreen(
                    viewModel = viewModel,
                    documentId = screen.documentId,
                    directFilePath = screen.directFilePath,
                    onBack = { viewModel.navigateBackToMain() }
                )
            }

            is ActiveScreen.ConvertPdf -> {
                ConvertPdfScreen(
                    viewModel = viewModel,
                    initialMode = screen.initialMode,
                    onBack = { viewModel.navigateBackToMain() }
                )
            }
        }
    }
}
