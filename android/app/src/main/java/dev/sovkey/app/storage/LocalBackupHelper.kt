package dev.sovkey.app.storage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import dev.sovkey.app.crypto.EncryptedBundle

object LocalBackupHelper {
    private const val BACKUP_FILENAME = "sovkey-auto-backup.skdb"

    fun writeBackupToTree(context: Context, treeUriStr: String, bundle: EncryptedBundle): Boolean {
        if (treeUriStr.isBlank()) return false
        return try {
            val treeUri = Uri.parse(treeUriStr)
            val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)

            var targetUri: Uri? = null
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME
            )
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val docId = cursor.getString(0)
                    val displayName = cursor.getString(1)
                    if (displayName.equals(BACKUP_FILENAME, ignoreCase = true)) {
                        targetUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        break
                    }
                }
            }

            if (targetUri == null) {
                targetUri = DocumentsContract.createDocument(
                    context.contentResolver,
                    parentDocUri,
                    "application/octet-stream",
                    BACKUP_FILENAME
                )
            }

            val finalUri = targetUri ?: return false
            val payload = bundle.toJson().toString(2).toByteArray(Charsets.UTF_8)
            context.contentResolver.openOutputStream(finalUri, "wt")?.use { out ->
                out.write(payload)
                out.flush()
            } ?: return false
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
