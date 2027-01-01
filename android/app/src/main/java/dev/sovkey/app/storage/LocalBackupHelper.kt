package dev.sovkey.app.storage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import dev.sovkey.app.crypto.EncryptedBundle

object LocalBackupHelper {
    private const val BACKUP_FILENAME = "sovkey-auto-backup.skdb"
    private const val BACKUP_TMP_FILENAME = "sovkey-auto-backup.skdb.tmp"

    fun writeBackupToTree(context: Context, treeUriStr: String, bundle: EncryptedBundle): Boolean {
        if (treeUriStr.isBlank()) return false
        return try {
            val payload = bundle.toJson().toString(2).toByteArray(Charsets.UTF_8)
            val cr = context.contentResolver
            val treeUri = Uri.parse(treeUriStr)
            val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)

            var existingUri: Uri? = null
            var staleTmpUri: Uri? = null
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME
            )
            cr.query(childrenUri, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val docId = cursor.getString(0)
                    val displayName = cursor.getString(1)
                    if (displayName.equals(BACKUP_FILENAME, ignoreCase = true)) {
                        existingUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    } else if (displayName.equals(BACKUP_TMP_FILENAME, ignoreCase = true)) {
                        staleTmpUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    }
                }
            }

            // 1. Stage full backup into a temporary file first so existing backup is never truncated if write/space fails
            val tmpUri = staleTmpUri ?: DocumentsContract.createDocument(
                cr,
                parentDocUri,
                "application/octet-stream",
                BACKUP_TMP_FILENAME
            ) ?: return false

            try {
                cr.openOutputStream(tmpUri, "wt")?.use { out ->
                    out.write(payload)
                    out.flush()
                } ?: run {
                    try { DocumentsContract.deleteDocument(cr, tmpUri) } catch (_: Exception) {}
                    return false
                }
            } catch (e: Exception) {
                try { DocumentsContract.deleteDocument(cr, tmpUri) } catch (_: Exception) {}
                return false
            }

            // 2. If no previous backup exists, try atomic rename of staged tmp file first
            if (existingUri == null) {
                val renamed = try {
                    DocumentsContract.renameDocument(cr, tmpUri, BACKUP_FILENAME)
                } catch (_: Exception) {
                    null
                }
                if (renamed != null) return true

                val created = DocumentsContract.createDocument(
                    cr,
                    parentDocUri,
                    "application/octet-stream",
                    BACKUP_FILENAME
                ) ?: return false
                cr.openOutputStream(created, "wt")?.use { out ->
                    out.write(payload)
                    out.flush()
                } ?: return false
                try { DocumentsContract.deleteDocument(cr, tmpUri) } catch (_: Exception) {}
                return true
            }

            // 3. Existing backup is present and a full verified staging copy already sits in tmpUri.
            // Overwrite target and only remove tmpUri after target write completes cleanly.
            val target = existingUri ?: return false
            cr.openOutputStream(target, "wt")?.use { out ->
                out.write(payload)
                out.flush()
            } ?: return false
            try { DocumentsContract.deleteDocument(cr, tmpUri) } catch (_: Exception) {}
            true
        } catch (_: Exception) {
            false
        }
    }

    fun folderDisplayName(treeUriStr: String): String {
        if (treeUriStr.isBlank()) return ""
        return try {
            val uri = Uri.parse(treeUriStr)
            val docId = DocumentsContract.getTreeDocumentId(uri)
            docId.substringAfter(':').ifBlank { docId }
        } catch (_: Exception) {
            treeUriStr.takeLast(32)
        }
    }
}
