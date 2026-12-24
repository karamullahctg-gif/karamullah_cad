package com.example.ui.common

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import java.io.File

/**
 * Shared PDF save-to-Downloads & share helper used across Survey Tools, Auto Dag, and other modules
 * so individual tools never depend on each other's exporters just to save or share a PDF.
 */
object PdfShareHelper {

    fun copyToDownloads(context: Context, src: File, displayName: String): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/KaramullahCad")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    src.inputStream().use { inp -> inp.copyTo(out) }
                }
                "Downloads/KaramullahCad/$displayName"
            } else {
                src.absolutePath
            }
        } else {
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "KaramullahCad",
            ).apply { mkdirs() }
            val dst = File(dir, displayName)
            src.copyTo(dst, overwrite = true)
            "Downloads/KaramullahCad/$displayName"
        }
    }

    fun sharePdf(context: Context, shareUri: Uri, targetPackage: String? = null) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, shareUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (!targetPackage.isNullOrBlank()) setPackage(targetPackage)
        }
        try {
            val chooser = if (targetPackage.isNullOrBlank()) {
                Intent.createChooser(intent, "PDF শেয়ার করুন")
            } else {
                intent
            }
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                context,
                if (targetPackage == "com.whatsapp") "WhatsApp ইনস্টল করা নেই" else "শেয়ার করার অ্যাপ পাওয়া যায়নি",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }
}
