package com.example.vault

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.DocumentOcrHelper
import com.example.ZoyaStateManager
import com.example.data.MaxRepository
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class VaultFileItem(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val folderLabel: String
)

object SafeFileVaultManager {

    fun getVaultDir(context: Context): File =
        File(context.filesDir, "max_vault").apply { mkdirs() }

    private fun getWebsitesDir(context: Context): File =
        File(context.filesDir, "websites").apply { mkdirs() }

    fun importFromUri(context: Context, uri: Uri): VaultFileItem? {
        return try {
            val rawName = queryDisplayName(context, uri)
                ?: "file_${System.currentTimeMillis()}"
            val cleanName = rawName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val dest = File(getVaultDir(context), cleanName)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            MaxRepository.logActivityAsync(context, "Vault Saved", cleanName, "App")
            VaultFileItem(
                name = dest.name,
                path = dest.absolutePath,
                sizeBytes = dest.length(),
                lastModified = dest.lastModified(),
                folderLabel = "Safe Vault"
            )
        } catch (_: Exception) {
            null
        }
    }

    fun listVaultFiles(context: Context, query: String = ""): List<VaultFileItem> {
        val all = mutableListOf<VaultFileItem>()
        getVaultDir(context).listFiles()?.forEach { f ->
            if (f.isFile) {
                all.add(VaultFileItem(f.name, f.absolutePath, f.length(), f.lastModified(), "Safe Vault"))
            }
        }
        getWebsitesDir(context).listFiles()?.forEach { f ->
            if (f.isFile) {
                all.add(VaultFileItem(f.name, f.absolutePath, f.length(), f.lastModified(), "Web Studio"))
            }
        }
        val clean = query.trim()
        val filtered = if (clean.isEmpty()) all else all.filter {
            it.name.contains(clean, ignoreCase = true) || it.folderLabel.contains(clean, ignoreCase = true)
        }
        return filtered.sortedByDescending { it.lastModified }
    }

    fun deleteFile(context: Context, path: String): Boolean {
        return try {
            val file = File(path)
            val ok = file.exists() && file.delete()
            if (ok) MaxRepository.logActivityAsync(context, "Vault File Deleted", file.name, "App")
            ok
        } catch (_: Exception) {
            false
        }
    }

    fun zipAllVaultFiles(context: Context, zipName: String = "Max_Vault_Bundle.zip"): File? {
        val items = listVaultFiles(context).filterNot { it.name.endsWith(".zip", true) }
        if (items.isEmpty()) return null
        val safeName = zipName.replace(Regex("[^A-Za-z0-9._-]"), "_").let {
            if (it.endsWith(".zip", true)) it else "$it.zip"
        }
        val outZip = File(getVaultDir(context), safeName)
        return try {
            ZipOutputStream(FileOutputStream(outZip)).use { zos ->
                val buf = ByteArray(8192)
                for (item in items) {
                    val src = File(item.path)
                    if (!src.exists()) continue
                    zos.putNextEntry(ZipEntry(item.name))
                    BufferedInputStream(FileInputStream(src)).use { bis ->
                        while (true) {
                            val count = bis.read(buf)
                            if (count <= 0) break
                            zos.write(buf, 0, count)
                        }
                    }
                    zos.closeEntry()
                }
            }
            MaxRepository.logActivityAsync(context, "Vault Zipped", safeName, "App")
            outZip
        } catch (_: Exception) {
            null
        }
    }

    fun shareFile(context: Context, filePath: String): Boolean {
        return try {
            val file = File(filePath)
            if (!file.exists()) return false
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "*/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Share ${file.name}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: Exception) {
            false
        }
    }

    fun readAloudOrSummarizeFile(context: Context, queryOrPath: String): String {
        val target = listVaultFiles(context).firstOrNull {
            it.path == queryOrPath || it.name.contains(queryOrPath, ignoreCase = true)
        } ?: listVaultFiles(context).firstOrNull()
        ?: return "Safe Vault abhi khali hai, Sir. Files add karne ke liye Vault kholein."

        val file = File(target.path)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val summary = DocumentOcrHelper.analyzeUri(
            context,
            uri,
            "Read and summarize '${file.name}' clearly in short conversational sentences for voice readout, addressing the user as Sir."
        )
        ZoyaStateManager.backgroundService?.speakAloud(summary)
        return summary
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }
}
