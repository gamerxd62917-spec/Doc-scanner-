package com.example.services

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.DecimalFormat
import kotlin.math.log10
import kotlin.math.pow

data class StorageStats(
    val documentsSizeBytes: Long,
    val tempCacheSizeBytes: Long,
    val documentFileCount: Int
)

object FileStorageService {

    fun getDocumentsDir(context: Context): File {
        return File(context.filesDir, "docuscan_docs").apply { if (!exists()) mkdirs() }
    }

    fun getThumbnailsDir(context: Context): File {
        return File(context.filesDir, "docuscan_thumbs").apply { if (!exists()) mkdirs() }
    }

    fun getTempScansDir(context: Context): File {
        return File(context.cacheDir, "docuscan_temp").apply { if (!exists()) mkdirs() }
    }

    fun sanitizeFileName(rawName: String, requiredExtension: String): String {
        val cleaned = rawName.trim()
            .replace(Regex("[^a-zA-Z0-9._\\- ()]"), "_")
            .ifBlank { "Document_${System.currentTimeMillis()}" }
        val extSuffix = ".${requiredExtension.lowercase()}"
        return if (cleaned.lowercase().endsWith(extSuffix)) {
            cleaned
        } else {
            // Strip any existing extension if different
            val withoutExt = cleaned.substringBeforeLast('.', cleaned)
            "$withoutExt$extSuffix"
        }
    }

    fun createUniqueDocFile(context: Context, desiredFileName: String, extension: String = "pdf"): File {
        val dir = getDocumentsDir(context)
        val sanitized = sanitizeFileName(desiredFileName, extension)
        var candidate = File(dir, sanitized)
        if (!candidate.exists()) return candidate

        val base = sanitized.substringBeforeLast('.')
        val ext = sanitized.substringAfterLast('.')
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "${base}_($counter).$ext")
            counter++
        }
        return candidate
    }

    suspend fun copyUriToTempFile(context: Context, uri: Uri, defaultPrefix: String = "import"): File? =
        withContext(Dispatchers.IO) {
            runCatching {
                val displayName = getDisplayName(context, uri) ?: "${defaultPrefix}_${System.currentTimeMillis()}"
                val sanitized = displayName.replace(Regex("[^a-zA-Z0-9._\\-]"), "_")
                val dest = File(getTempScansDir(context), "${System.currentTimeMillis()}_$sanitized")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest).use { output ->
                        input.copyTo(output)
                    }
                } ?: return@runCatching null
                dest
            }.getOrNull()
        }

    suspend fun copyUriToManagedDocuments(context: Context, uri: Uri, extension: String = "pdf"): File? =
        withContext(Dispatchers.IO) {
            runCatching {
                val rawName = getDisplayName(context, uri) ?: "Imported_${System.currentTimeMillis()}.$extension"
                val dest = createUniqueDocFile(context, rawName, extension)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest).use { output ->
                        input.copyTo(output)
                    }
                } ?: return@runCatching null
                dest
            }.getOrNull()
        }

    suspend fun exportFileToUri(context: Context, sourceFile: File, targetUri: Uri): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!sourceFile.exists()) return@runCatching false
                context.contentResolver.openOutputStream(targetUri)?.use { output ->
                    sourceFile.inputStream().use { input ->
                        input.copyTo(output)
                    }
                } ?: return@runCatching false
                true
            }.getOrDefault(false)
        }

    fun getDisplayName(context: Context, uri: Uri): String? {
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (idx >= 0) return cursor.getString(idx)
                        }
                    }
            }
        }
        return uri.path?.substringAfterLast('/')
    }

    fun shareFile(context: Context, filePath: String, mimeType: String = "application/pdf") {
        runCatching {
            val file = File(filePath)
            if (!file.exists()) {
                Toast.makeText(context, "File not found on device", Toast.LENGTH_SHORT).show()
                return
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, file.name)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Share ${file.name}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }.onFailure {
            Toast.makeText(context, "Unable to share file: ${it.localizedMessage}", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareText(context: Context, title: String, text: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, title)
                putExtra(Intent.EXTRA_TEXT, text)
            }
            val chooser = Intent.createChooser(intent, "Share Extracted Text").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
    }

    fun openWithExternalApp(context: Context, filePath: String, mimeType: String = "application/pdf") {
        runCatching {
            val file = File(filePath)
            if (!file.exists()) {
                Toast.makeText(context, "File not found", Toast.LENGTH_SHORT).show()
                return
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(intent, "Open ${file.name} with").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }.onFailure {
            Toast.makeText(context, "No compatible external app installed", Toast.LENGTH_SHORT).show()
        }
    }

    suspend fun getStorageStats(context: Context): StorageStats = withContext(Dispatchers.IO) {
        val docsDir = getDocumentsDir(context)
        val thumbsDir = getThumbnailsDir(context)
        val tempDir = getTempScansDir(context)

        val docsBytes = calculateDirSize(docsDir) + calculateDirSize(thumbsDir)
        val tempBytes = calculateDirSize(tempDir)
        val docCount = docsDir.listFiles()?.size ?: 0

        StorageStats(
            documentsSizeBytes = docsBytes,
            tempCacheSizeBytes = tempBytes,
            documentFileCount = docCount
        )
    }

    suspend fun clearTemporaryFiles(context: Context): Long = withContext(Dispatchers.IO) {
        val tempDir = getTempScansDir(context)
        val freed = calculateDirSize(tempDir)
        tempDir.listFiles()?.forEach { it.deleteRecursively() }
        freed
    }

    private fun calculateDirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { file ->
            if (file.isFile) total += file.length()
        }
        return total
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB")
        val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
        val value = bytes / 1024.0.pow(digitGroups.toDouble())
        return DecimalFormat("#,##0.#").format(value) + " " + units[digitGroups]
    }
}
