package com.voyagerfiles.data.repository

import com.voyagerfiles.data.model.FileItem
import com.voyagerfiles.data.model.requireCurrentLocalFile
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A clipboard source keeps the scanned files even when the browser changes sessions. */
internal class IndexedFileSource(files: List<FileItem>) : FileProvider by LocalFileProvider() {
    private val selected = files.associateBy { it.path }

    override suspend fun getFileInfo(path: String): Result<FileItem> = withContext(Dispatchers.IO) {
        runCatching { selected.getValue(path).also { it.requireCurrentLocalFile() } }
    }

    override suspend fun getInputStream(path: String): Result<InputStream> = withContext(Dispatchers.IO) {
        runCatching {
            val file = selected.getValue(path)
            val stream = Files.newInputStream(file.requireCurrentLocalFile(), NOFOLLOW_LINKS)
            try {
                // Conflict resolution and opening the stream can both outlive the previous check.
                file.requireCurrentLocalFile()
                stream
            } catch (error: Throwable) {
                stream.close()
                throw error
            }
        }
    }

    override suspend fun rename(oldPath: String, newName: String): Result<FileItem> = withContext(Dispatchers.IO) {
        runCatching {
            selected.getValue(oldPath).requireCurrentLocalFile()
            LocalFileProvider().rename(oldPath, newName).getOrThrow()
        }
    }

    override suspend fun delete(path: String): Result<Unit> = removeIndexedFile(selected.getValue(path), null)
}
