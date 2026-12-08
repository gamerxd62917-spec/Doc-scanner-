package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.DocuScanDatabase
import com.example.data.local.SettingsDataStore
import com.example.data.local.UserSettings
import com.example.data.model.CompressionMode
import com.example.data.model.DocCategory
import com.example.data.model.DocFileType
import com.example.data.model.DocSortOption
import com.example.data.model.DocumentEntity
import com.example.data.model.ImageQualityPreset
import com.example.data.model.OcrLanguage
import com.example.data.model.OperationHistoryEntity
import com.example.data.model.PdfPageSize
import com.example.data.repository.DocumentRepository
import com.example.services.FileStorageService
import com.example.services.PdfProcessingService
import com.example.services.StorageStats
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

enum class MainTab(val title: String) {
    HOME("Home"),
    TOOLS("Tools"),
    DOCUMENTS("Documents"),
    HISTORY("History"),
    SETTINGS("Settings")
}

sealed class ActiveScreen {
    data object MainTabs : ActiveScreen()
    data object Scanner : ActiveScreen()
    data object ImageToPdf : ActiveScreen()
    data class MergePdf(val preselectedDocId: Long? = null) : ActiveScreen()
    data class SplitPdf(val preselectedDocId: Long? = null) : ActiveScreen()
    data class OcrText(val preselectedDocId: Long? = null) : ActiveScreen()
    data class CompressPdf(val preselectedDocId: Long? = null) : ActiveScreen()
    data class PdfReader(val documentId: Long? = null, val directFilePath: String? = null) : ActiveScreen()
    data class ConvertPdf(val initialMode: Int = 0) : ActiveScreen()
}

class DocuScanViewModel(application: Application) : AndroidViewModel(application) {

    private val database = DocuScanDatabase.getInstance(application)
    val settingsDataStore = SettingsDataStore(application)
    val repository = DocumentRepository(database.dao(), settingsDataStore)

    val documents: StateFlow<List<DocumentEntity>> = repository.allDocuments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<OperationHistoryEntity>> = repository.allHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<UserSettings> = settingsDataStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    private val _selectedTab = MutableStateFlow(MainTab.HOME)
    val selectedTab: StateFlow<MainTab> = _selectedTab.asStateFlow()

    private val _activeScreen = MutableStateFlow<ActiveScreen>(ActiveScreen.MainTabs)
    val activeScreen: StateFlow<ActiveScreen> = _activeScreen.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategoryFilter = MutableStateFlow("ALL")
    val selectedCategoryFilter: StateFlow<String> = _selectedCategoryFilter.asStateFlow()

    private val _selectedFolderFilter = MutableStateFlow<String?>(null)
    val selectedFolderFilter: StateFlow<String?> = _selectedFolderFilter.asStateFlow()

    private val _sortOption = MutableStateFlow(DocSortOption.DATE_DESC)
    val sortOption: StateFlow<DocSortOption> = _sortOption.asStateFlow()

    private val _storageStats = MutableStateFlow(StorageStats(0L, 0L, 0))
    val storageStats: StateFlow<StorageStats> = _storageStats.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    // Document currently pending SAF export
    private val _pendingExportFile = MutableStateFlow<File?>(null)
    val pendingExportFile: StateFlow<File?> = _pendingExportFile.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureSampleDocumentsSeeded(getApplication())
            refreshStorageStats()
        }
    }

    fun selectTab(tab: MainTab) {
        _selectedTab.value = tab
        _activeScreen.value = ActiveScreen.MainTabs
        if (tab == MainTab.SETTINGS) {
            refreshStorageStats()
        }
    }

    fun navigateTo(screen: ActiveScreen) {
        _activeScreen.value = screen
    }

    fun navigateBackToMain() {
        _activeScreen.value = ActiveScreen.MainTabs
        refreshStorageStats()
    }

    fun openDocument(doc: DocumentEntity) {
        if (doc.fileType == DocFileType.PDF.name || doc.filePath.endsWith(".pdf", ignoreCase = true)) {
            _activeScreen.value = ActiveScreen.PdfReader(documentId = doc.id, directFilePath = doc.filePath)
        } else {
            _activeScreen.value = ActiveScreen.OcrText(preselectedDocId = doc.id)
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setCategoryFilter(filter: String) {
        _selectedCategoryFilter.value = filter
        _selectedFolderFilter.value = null
    }

    fun setFolderFilter(folder: String?) {
        _selectedFolderFilter.value = folder
        if (folder != null) {
            _selectedCategoryFilter.value = "ALL"
        }
    }

    fun setSortOption(option: DocSortOption) {
        _sortOption.value = option
    }

    fun renameDocument(doc: DocumentEntity, newName: String) {
        viewModelScope.launch {
            repository.renameDocument(getApplication(), doc, newName)
            showToast("Renamed to $newName")
        }
    }

    fun toggleStar(doc: DocumentEntity) {
        viewModelScope.launch {
            repository.toggleStar(doc)
        }
    }

    fun moveDocumentToFolder(doc: DocumentEntity, folderName: String) {
        viewModelScope.launch {
            repository.moveDocumentToFolder(doc, folderName)
            showToast("Moved to $folderName folder")
        }
    }

    fun deleteDocument(doc: DocumentEntity) {
        viewModelScope.launch {
            repository.deleteDocument(doc)
            refreshStorageStats()
            showToast("Deleted ${doc.fileName}")
        }
    }

    fun importExternalPdf(uri: Uri, openImmediately: Boolean = false) {
        viewModelScope.launch {
            val context = getApplication<Application>()
            val copied = FileStorageService.copyUriToManagedDocuments(context, uri, "pdf")
            if (copied == null) {
                showToast("Could not import selected PDF file.")
                return@launch
            }
            val pageCount = PdfProcessingService.getPdfPageCount(copied.absolutePath)
            if (pageCount <= 0) {
                copied.delete()
                showToast("Selected file is not a valid readable PDF.")
                return@launch
            }
            val thumb = PdfProcessingService.generatePdfThumbnail(context, copied)
            val saved = repository.addDocument(
                file = copied,
                pageCount = pageCount,
                category = DocCategory.IMPORTED_PDF,
                fileType = DocFileType.PDF,
                thumbnailPath = thumb,
                folderName = settings.value.defaultFolder,
                logToolType = "Import PDF",
                logDetails = "Imported ${copied.name} ($pageCount pages)"
            )
            refreshStorageStats()
            showToast("Imported ${saved.fileName}")
            if (openImmediately) {
                openDocument(saved)
            }
        }
    }

    fun requestSafExport(filePath: String) {
        val file = File(filePath)
        if (file.exists()) {
            _pendingExportFile.value = file
        } else {
            showToast("File not found on disk.")
        }
    }

    fun completeSafExport(targetUri: Uri?) {
        val source = _pendingExportFile.value
        _pendingExportFile.value = null
        if (source == null || targetUri == null) return
        viewModelScope.launch {
            val ok = FileStorageService.exportFileToUri(getApplication(), source, targetUri)
            if (ok) {
                repository.logOperation(
                    toolType = "Export File",
                    title = source.name,
                    details = "Exported to external device storage (${FileStorageService.formatFileSize(source.length())})",
                    outputPath = source.absolutePath
                )
                showToast("Saved ${source.name} to selected folder")
            } else {
                showToast("Failed to export file")
            }
        }
    }

    fun refreshStorageStats() {
        viewModelScope.launch {
            _storageStats.value = FileStorageService.getStorageStats(getApplication())
        }
    }

    fun clearTempFiles() {
        viewModelScope.launch {
            val freed = FileStorageService.clearTemporaryFiles(getApplication())
            refreshStorageStats()
            showToast("Cleared ${FileStorageService.formatFileSize(freed)} of temporary files")
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearAllHistory()
            showToast("Operation history cleared")
        }
    }

    // Settings updaters
    fun updateThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { settingsDataStore.setThemeMode(mode) }
    }

    fun updateAppLanguage(lang: String) {
        viewModelScope.launch { settingsDataStore.setAppLanguage(lang) }
    }

    fun updateDefaultPageSize(size: PdfPageSize) {
        viewModelScope.launch { settingsDataStore.setDefaultPageSize(size) }
    }

    fun updateDefaultImageQuality(quality: ImageQualityPreset) {
        viewModelScope.launch { settingsDataStore.setDefaultImageQuality(quality) }
    }

    fun updateDefaultCompressionMode(mode: CompressionMode) {
        viewModelScope.launch { settingsDataStore.setDefaultCompressionMode(mode) }
    }

    fun updateDefaultOcrLanguage(lang: OcrLanguage) {
        viewModelScope.launch { settingsDataStore.setDefaultOcrLanguage(lang) }
    }

    fun updateDefaultFolder(folder: String) {
        viewModelScope.launch { settingsDataStore.setDefaultFolder(folder) }
    }

    fun updateAutoEdgeDetection(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setAutoEdgeDetection(enabled) }
    }

    fun showToast(msg: String) {
        _toastMessage.value = msg
    }

    fun clearToast() {
        _toastMessage.value = null
    }
}
