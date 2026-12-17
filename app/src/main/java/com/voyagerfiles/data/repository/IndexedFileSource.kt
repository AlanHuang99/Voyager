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
        runCatching { selected.getValue(path).openIndexedInput() }
    }

    override suspend fun rename(oldPath: String, newName: String): Result<FileItem> = withContext(Dispatchers.IO) {
        runCatching {
            selected.getValue(oldPath).requireCurrentLocalFile()
            LocalFileProvider().rename(oldPath, newName).getOrThrow()
        }
    }

    override suspend fun delete(path: String): Result<Unit> = removeIndexedFile(selected.getValue(path), null)
}

/** Check both sides of the open, then read only the acquired stream. */
internal fun FileItem.openIndexedInput(): InputStream {
    val stream = Files.newInputStream(requireCurrentLocalFile(), NOFOLLOW_LINKS)
    try {
        requireCurrentLocalFile()
        return stream
    } catch (error: Throwable) {
        stream.close()
        throw error
    }
}
