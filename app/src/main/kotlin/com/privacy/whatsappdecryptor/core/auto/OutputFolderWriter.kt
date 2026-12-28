package com.privacy.whatsappdecryptor.core.auto

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext

internal class OutputFolderWriter(
    private val resolver: ContentResolver,
    private val tree: Uri
) {
    suspend fun findOrCreateChild(name: String, mimeType: String): Uri {
        val treeId = DocumentsContract.getTreeDocumentId(tree)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, treeId)
        val columns = arrayOf(Document.COLUMN_DISPLAY_NAME, Document.COLUMN_DOCUMENT_ID)
        val cursor = resolver.query(children, columns, null, null, null)
            ?: throw IOException("Unable to list the output folder")
        cursor.use {
            val nameIndex = cursor.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME)
            val idIndex = cursor.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID)
            while (cursor.moveToNext()) {
                coroutineContext.ensureActive()
                if (cursor.getString(nameIndex) == name) {
                    return DocumentsContract.buildDocumentUriUsingTree(tree, cursor.getString(idIndex))
                }
            }
        }
        coroutineContext.ensureActive()
        val folder = DocumentsContract.buildDocumentUriUsingTree(tree, treeId)
        return DocumentsContract.createDocument(resolver, folder, mimeType, name)
            ?: throw IOException("Unable to create $name")
    }

    suspend fun copyFrom(staged: File, destination: Uri) {
        staged.inputStream().use { input ->
            coroutineContext.ensureActive()
            val stream = resolver.openOutputStream(destination, "wt")
                ?: throw IOException("Unable to open ${staged.name} for writing")
            stream.use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    coroutineContext.ensureActive()
                    val count = input.read(buffer)
                    if (count == -1) break
                    output.write(buffer, 0, count)
                }
            }
        }
    }
}
