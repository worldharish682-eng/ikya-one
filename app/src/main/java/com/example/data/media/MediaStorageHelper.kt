package com.example.data.media

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class StoredMediaResult(
    val relativePath: String,
    val displayName: String,
    val mimeType: String,
    val extractedText: String?,
    val thumbnailPath: String?
)

class MediaStorageHelper(context: Context) {

    private val appContext = context.applicationContext
    private val mediaDir: File = File(appContext.filesDir, "ikya_media").apply {
        if (!exists()) mkdirs()
    }

    suspend fun copyUriToInternalStorage(uri: Uri, fallbackExt: String = "bin"): Result<StoredMediaResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val resolver = appContext.contentResolver
                val mimeType = resolver.getType(uri) ?: "application/octet-stream"
                val displayName = queryDisplayName(uri) ?: "Saved_file_${System.currentTimeMillis()}"
                val extFromMime = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
                val extFromName = displayName.substringAfterLast('.', "").takeIf { it.isNotBlank() && it.length <= 6 }
                val ext = extFromMime ?: extFromName ?: fallbackExt
                val fileName = "mem_${UUID.randomUUID()}.$ext"
                val destFile = resolveSafeFile(fileName)

                resolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(destFile).use { output ->
                        input.copyTo(output)
                    }
                } ?: error("Unable to open selected file")

                val extractedText = extractTextSnippetIfSupported(destFile, mimeType)
                val thumbPath = if (mimeType == "application/pdf") {
                    renderPdfThumbnail(destFile)
                } else null

                StoredMediaResult(
                    relativePath = fileName,
                    displayName = displayName,
                    mimeType = mimeType,
                    extractedText = extractedText,
                    thumbnailPath = thumbPath
                )
            }
        }

    fun resolveSafeFile(relativePath: String): File {
        val cleanName = File(relativePath).name
        val candidate = File(mediaDir, cleanName)
        val baseCanonical = mediaDir.canonicalPath + File.separator
        require(candidate.canonicalPath.startsWith(baseCanonical)) {
            "Invalid media path traversal attempt"
        }
        return candidate
    }

    fun getFileOrNull(relativePath: String?): File? {
        if (relativePath.isNullOrBlank()) return null
        return runCatching { resolveSafeFile(relativePath) }.getOrNull()?.takeIf { it.exists() }
    }

    fun openStoredFile(context: Context, relativePath: String): Result<Unit> = runCatching {
        val file = resolveSafeFile(relativePath)
        require(file.exists()) { "Stored file could not be found" }
        val ext = file.extension.lowercase()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Open saved file"))
    }

    fun deleteFile(relativePath: String?) {
        if (relativePath.isNullOrBlank()) return
        runCatching {
            val file = resolveSafeFile(relativePath)
            if (file.exists()) file.delete()
        }
    }

    fun computeUsedStorageBytes(): Long {
        return mediaDir.listFiles()?.sumOf { it.length() } ?: 0L
    }

    fun clearAllLocalMedia() {
        mediaDir.listFiles()?.forEach { it.delete() }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        }.getOrNull()
    }

    private fun extractTextSnippetIfSupported(file: File, mimeType: String): String? {
        val isPlainText = mimeType.startsWith("text/") ||
            file.extension.lowercase() in setOf("txt", "md", "csv", "json", "log")
        if (!isPlainText) return null
        return runCatching {
            file.bufferedReader().use { reader ->
                val chars = CharArray(3000)
                val count = reader.read(chars)
                if (count > 0) String(chars, 0, count).trim() else null
            }
        }.getOrNull()
    }

    private fun renderPdfThumbnail(pdfFile: File): String? {
        return runCatching {
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount <= 0) return null
                    renderer.openPage(0).use { page ->
                        val width = 480
                        val height = (480f * page.height / page.width.coerceAtLeast(1)).toInt().coerceAtLeast(320)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(android.graphics.Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val thumbName = "thumb_${UUID.randomUUID()}.png"
                        val thumbFile = resolveSafeFile(thumbName)
                        FileOutputStream(thumbFile).use { out ->
                            bitmap.compress(Bitmap.CompressFormat.PNG, 90, out)
                        }
                        bitmap.recycle()
                        thumbName
                    }
                }
            }
        }.getOrNull()
    }
}
