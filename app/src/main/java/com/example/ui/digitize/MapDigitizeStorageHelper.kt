package com.example.ui.digitize

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.ui.autodag.AutoDagFileLoader
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Dedicated storage helper for Tool #5 (নকশা ডিজিটালাইজড).
 * Stores picked sheets in `filesDir/digitize_sheets/` (isolated from AutoDag)
 * and safely deletes orphaned cached source files when a history session is removed.
 */
internal object MapDigitizeStorageHelper {

    const val DIR_NAME = "digitize_sheets"

    fun copyAndLoadFromUri(context: Context, uri: Uri, pageIndex: Int = 0): AutoDagFileLoader.LoadedSheet {
        val displayName = resolveDisplayName(context, uri)
        val rawMime = context.contentResolver.getType(uri).orEmpty().lowercase()
        val lowerName = displayName.lowercase()
        val isPdf = rawMime == "application/pdf" || lowerName.endsWith(".pdf")
        val isTiff = rawMime == "image/tiff" || rawMime == "image/tif" ||
            lowerName.endsWith(".tif") || lowerName.endsWith(".tiff")

        val ext = when {
            isPdf -> "pdf"
            isTiff -> "tif"
            lowerName.endsWith(".png") -> "png"
            lowerName.endsWith(".webp") -> "webp"
            else -> "jpg"
        }

        val dir = File(context.filesDir, DIR_NAME).apply { mkdirs() }
        val target = File(dir, "dig_${UUID.randomUUID().toString().take(10)}.$ext")

        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(target).use { output -> input.copyTo(output) }
        } ?: error("ফাইলটি পড়া যায়নি")

        if (!target.exists() || target.length() == 0L) {
            runCatching { target.delete() }
            error("ফাইলটি খালি বা নষ্ট")
        }

        val effectiveMime = when {
            isPdf -> "application/pdf"
            isTiff -> "image/tiff"
            rawMime.isNotBlank() -> rawMime
            else -> "image/jpeg"
        }

        return try {
            AutoDagFileLoader.loadFromCachedFile(
                context = context,
                file = target,
                displayName = displayName,
                mimeType = effectiveMime,
                pageIndex = pageIndex,
            )
        } catch (t: Throwable) {
            runCatching { target.delete() }
            throw t
        }
    }

    /** Deletes a cached source file ONLY if it lives in `digitize_sheets/` and no remaining session uses it. */
    fun cleanupOrphanFile(
        context: Context,
        removedPath: String,
        remainingPaths: Set<String>,
        activePath: String,
    ) {
        if (removedPath.isBlank() || removedPath == activePath || removedPath in remainingPaths) return
        val file = File(removedPath)
        val allowedDir = File(context.filesDir, DIR_NAME).canonicalPath
        runCatching {
            if (file.exists() && file.canonicalPath.startsWith(allowedDir)) {
                file.delete()
            }
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "নকশা"
    }
}
