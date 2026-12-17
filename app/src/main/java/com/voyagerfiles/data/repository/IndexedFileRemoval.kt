package com.voyagerfiles.data.repository

import com.voyagerfiles.data.model.FileItem
import com.voyagerfiles.data.model.requireCurrentLocalFile
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The index never authorizes removing a directory or traversing its descendants. */
internal suspend fun removeIndexedFile(file: FileItem, trash: LocalTrashManager?): Result<Unit> {
    if (trash != null) return trash.moveFileToTrash(file).map { Unit }
    return withContext(Dispatchers.IO) {
        runCatching { Files.delete(file.requireCurrentLocalFile()) }
    }
}
