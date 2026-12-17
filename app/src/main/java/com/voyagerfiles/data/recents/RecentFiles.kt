package com.voyagerfiles.data.recents

import android.content.ContentResolver
import android.os.CancellationSignal
import android.provider.MediaStore
import com.voyagerfiles.data.index.CategoryIndexState
import com.voyagerfiles.data.index.CategoryScanStatus
import com.voyagerfiles.data.model.FileItem
import com.voyagerfiles.data.model.LocalFileIdentity
import com.voyagerfiles.util.StorageVolumeInfo
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.attribute.BasicFileAttributes
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.Date
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

enum class RecentPeriod { TODAY, YESTERDAY, THIS_WEEK, OLDER }

fun recentPeriod(modified: Date, today: LocalDate, zone: ZoneId): RecentPeriod {
    val date = modified.toInstant().atZone(zone).toLocalDate()
    return when {
        date >= today -> RecentPeriod.TODAY
        date == today.minusDays(1) -> RecentPeriod.YESTERDAY
        date >= today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) -> RecentPeriod.THIS_WEEK
        else -> RecentPeriod.OLDER
    }
}

/** MediaStore is an index of shared storage, not a history of files opened in Voyager. */
@Suppress("DEPRECATION") // DATA is usable for direct shared-storage access with Voyager's existing all-files permission.
suspend fun loadRecentFiles(
    resolver: ContentResolver,
    volumes: List<StorageVolumeInfo>,
    showHidden: Boolean,
    hasPermission: () -> Boolean,
    limit: Int = 5_000,
    onBatch: (List<FileItem>) -> Unit = {},
): CategoryIndexState = withContext(Dispatchers.IO) {
    val roots = volumes.filter { it.isAvailable }.mapNotNull { volume ->
        runCatching { File(checkNotNull(volume.path)).toPath().toRealPath() }.getOrNull()
    }
    if (!hasPermission()) return@withContext CategoryIndexState(status = CategoryScanStatus.DENIED)
    if (roots.isEmpty()) return@withContext CategoryIndexState(status = CategoryScanStatus.UNAVAILABLE)
    suspendCancellableCoroutine { continuation ->
        val signal = CancellationSignal()
        continuation.invokeOnCancellation { signal.cancel() }
        try {
            val files = linkedMapOf<String, FileItem>()
            var limited = false
            resolver.query(
                MediaStore.Files.getContentUri("external"),
                arrayOf(MediaStore.Files.FileColumns.DATA),
                "${MediaStore.Files.FileColumns.DATE_MODIFIED} > 0", null,
                "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC, ${MediaStore.Files.FileColumns._ID} DESC",
                signal,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    signal.throwIfCanceled()
                    if (!hasPermission()) throw SecurityException()
                    val name = cursor.getString(0) ?: continue
                    try {
                        val path = File(name).toPath().toAbsolutePath().normalize()
                        if (roots.none { path.startsWith(it) } || path.toRealPath() != path) continue
                        if (path.any { it.toString() == ".VoyagerTrash" }) continue
                        val hidden = path.any { it.toString().startsWith('.') }
                        if (hidden && !showHidden) continue
                        val attrs = Files.readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
                        if (!attrs.isRegularFile || !Files.isReadable(path)) continue
                        if (path.toString() in files) continue
                        if (files.size == limit) { limited = true; break }
                        files[path.toString()] = FileItem(path.fileName.toString(), path.toString(), false,
                            attrs.size(), Date(attrs.lastModifiedTime().toMillis()), hidden, localIdentity = LocalFileIdentity(attrs))
                        if (files.size == 1 || files.size == 16 || files.size % 128 == 0) onBatch(files.values.toList())
                    } catch (_: IOException) {
                        // MediaStore can retain entries for files that have disappeared or become inaccessible.
                    } catch (_: SecurityException) {
                        if (!hasPermission()) throw SecurityException()
                    }
                }
            } ?: throw IOException("MediaStore is unavailable")
            continuation.resume(if (!hasPermission()) CategoryIndexState(status = CategoryScanStatus.DENIED)
                else CategoryIndexState(if (limited) CategoryScanStatus.LIMITED else CategoryScanStatus.COMPLETE,
                    files.values.sortedWith(compareByDescending<FileItem> { it.lastModified }.thenBy { it.path })))
        } catch (error: Exception) {
            continuation.resumeWithException(error)
        }
    }
}

fun filterRecentFiles(files: List<FileItem>, query: String, folder: String?): List<FileItem> =
    files.filter { file ->
        (folder == null || File(file.path).parent == folder) &&
            (query.isBlank() || file.name.contains(query.trim(), ignoreCase = true))
    }
