package com.fatnotes.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import java.io.ByteArrayOutputStream

/**
 * Turns a picked PDF or image into base64 parts for the Gemini API.
 * A PDF is rendered page by page as JPEG images. Pages after MAX_PDF_PAGES
 * are skipped to keep the request size small.
 */
object Attachments {
    const val MAX_PDF_PAGES = 15
    private const val MAX_PAGE_SIDE = 1400

    fun displayName(context: Context, uri: Uri): String {
        val cursor = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        if (cursor != null) {
            try {
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) {
                        val name = cursor.getString(index)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            } finally {
                cursor.close()
            }
        }
        return uri.lastPathSegment ?: "File"
    }

    fun read(context: Context, uri: Uri, onStatus: (String) -> Unit): List<Pair<String, String>> {
        val mime = context.contentResolver.getType(uri) ?: ""
        val name = displayName(context, uri)
        return when {
            mime.startsWith("image/") -> {
                onStatus("Reading image $name…")
                listOf(mime to readImageBase64(context, uri))
            }
            mime == "application/pdf" || name.endsWith(".pdf", ignoreCase = true) -> readPdf(context, uri, onStatus)
            else -> throw IllegalArgumentException("Only PDF and image files are supported: $name")
        }
    }

    private fun readImageBase64(context: Context, uri: Uri): String {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Cannot open the image.")
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun readPdf(context: Context, uri: Uri, onStatus: (String) -> Unit): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        val descriptor = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IllegalStateException("Cannot open the PDF.")
        try {
            val renderer = PdfRenderer(descriptor)
            try {
                val count = minOf(renderer.pageCount, MAX_PDF_PAGES)
                if (count == 0) throw IllegalStateException("The PDF has no pages.")
                for (i in 0 until count) {
                    onStatus("Reading PDF page ${i + 1} of $count…")
                    val page = renderer.openPage(i)
                    try {
                        val scale = MAX_PAGE_SIDE.toFloat() / maxOf(page.width, page.height).coerceAtLeast(1)
                        val width = (page.width * scale).toInt().coerceAtLeast(1)
                        val height = (page.height * scale).toInt().coerceAtLeast(1)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val out = ByteArrayOutputStream()
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 72, out)
                        bitmap.recycle()
                        result.add("image/jpeg" to Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP))
                    } finally {
                        page.close()
                    }
                }
            } finally {
                renderer.close()
            }
        } finally {
            descriptor.close()
        }
        return result
    }
}
