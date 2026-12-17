package com.voyagerfiles.data.model

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.FileTime

/** Filesystem identity captured during the scan, before the user selects an entry. */
data class LocalFileIdentity(val modified: FileTime, val key: String?) {
    constructor(attributes: BasicFileAttributes) : this(attributes.lastModifiedTime(), attributes.fileKey()?.toString())
}

internal fun FileItem.requireCurrentLocalFile(): Path {
    val candidate = File(path).toPath()
    if (source == FileSource.LOCAL && !isDirectory && localIdentity != null &&
        candidate.toRealPath() == candidate && Files.isReadable(candidate)) {
        val current = Files.readAttributes(candidate, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
        if (current.isRegularFile && current.size() == size && LocalFileIdentity(current) == localIdentity) return candidate
    }
    throw IOException("The selected file changed. Refresh and select it again.")
}
