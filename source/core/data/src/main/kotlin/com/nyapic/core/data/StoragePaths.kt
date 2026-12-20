package com.nyapic.core.data

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract

object StoragePaths {

    fun treeUriToPath(context: Context, uri: Uri): String? {
        val authority = uri.authority ?: return null
        return when (authority) {
            "com.android.externalstorage.documents" -> {
                val documentId = DocumentsContract.getTreeDocumentId(uri)
                externalDocumentToPath(documentId)
            }
            "com.android.providers.downloads.documents" -> {
                val documentId = DocumentsContract.getTreeDocumentId(uri)
                downloadDocumentToPath(documentId)
            }
            else -> null
        }
    }

    fun documentUriToPath(context: Context, uri: Uri): String? {
        val authority = uri.authority ?: return null
        return when (authority) {
            "com.android.externalstorage.documents" -> {
                val documentId = DocumentsContract.getDocumentId(uri)
                externalDocumentToPath(documentId)
            }
            "com.android.providers.downloads.documents" -> {
                val documentId = DocumentsContract.getDocumentId(uri)
                downloadDocumentToPath(documentId)
            }
            "com.android.providers.media.documents" -> {
                val documentId = DocumentsContract.getDocumentId(uri)
                val parts = documentId.split(":")
                if (parts.size == 2) {
                    val type = parts[0]
                    val id = parts[1]
                    val collection = when (type) {
                        "image" -> "content://media/external/images/media"
                        "video" -> "content://media/external/video/media"
                        else -> return null
                    }
                    queryMediaPath(context, Uri.parse("$collection/$id"))
                } else {
                    null
                }
            }
            else -> null
        }
    }

    fun internalRoot(): String = Environment.getExternalStorageDirectory().absolutePath

    private fun externalDocumentToPath(documentId: String): String? {
        val parts = documentId.split(":", limit = 2)
        val volume = parts[0]
        val relative = if (parts.size > 1) parts[1] else ""
        val base = if (volume.equals("primary", ignoreCase = true)) {
            Environment.getExternalStorageDirectory().absolutePath
        } else {
            "/storage/$volume"
        }
        return if (relative.isBlank()) base else "$base/$relative"
    }

    private fun downloadDocumentToPath(documentId: String): String? {
        if (documentId.startsWith("raw:")) {
            return documentId.removePrefix("raw:")
        }
        val base = Environment.getExternalStorageDirectory().absolutePath
        return "$base/Download"
    }

    private fun queryMediaPath(context: Context, uri: Uri): String? {
        val projection = arrayOf("_data")
        return runCatching {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }
}
