package com.voyagerfiles.data.recents

import com.voyagerfiles.data.model.FileItem
import org.junit.Assert.assertEquals
import org.junit.Test

class RecentFileFilterTest {
    @Test fun searchAndFolderFiltersKeepTheExistingDateOrder() {
        val camera = FileItem("Photo.JPG", "/shared/Camera/Photo.JPG", false)
        val download = FileItem("photo.zip", "/shared/Download/photo.zip", false)
        val nested = FileItem("photo.png", "/shared/Camera/nested/photo.png", false)
        val files = listOf(camera, download, nested)
        assertEquals(files, filterRecentFiles(files, "", null))
        assertEquals(listOf(camera), filterRecentFiles(files, "  PHOTO  ", "/shared/Camera"))
        assertEquals(listOf(download), filterRecentFiles(files, ".ZIP", null))
        assertEquals(emptyList<FileItem>(), filterRecentFiles(files, "missing", null))
    }
}
