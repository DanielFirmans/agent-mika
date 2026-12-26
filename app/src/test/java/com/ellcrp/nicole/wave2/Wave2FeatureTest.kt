package com.ellcrp.nicole.wave2

import com.ellcrp.nicole.downloads.DownloadCategory
import com.ellcrp.nicole.downloads.DownloadStatus
import com.ellcrp.nicole.downloads.DownloadStore
import com.ellcrp.nicole.downloads.UniversalMediaExtractor
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class Wave2FeatureTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test fun downloadStorePersistsCustomFolderSegmentsAndRecovery() {
        val dir = tmp.newFolder("settings")
        val store = DownloadStore(dir) { 1000L }
        store.setCustomFolder("content://tree/primary:CustomDL", "CustomDL")
        store.setParallelSegments(12)
        store.upsertItem(
            com.ellcrp.nicole.downloads.DownloadItem(
                id = "dl_a",
                originalUrl = "https://example.com/a.apk",
                fileName = "a.apk",
                status = DownloadStatus.Downloading,
            )
        )
        assertEquals("CustomDL", store.current().config.activeFolderLabel)
        assertEquals(12, store.current().config.parallelSegments)

        val reloaded = DownloadStore(dir) { 2000L }
        assertEquals("CustomDL", reloaded.current().config.activeFolderLabel)
        assertEquals(DownloadStatus.Paused, reloaded.current().items.first().status)
    }

    @Test fun mediaExtractorRecognizesTikTokAndCategories() {
        assertTrue(UniversalMediaExtractor.isTikTokUrl("https://vt.tiktok.com/ZS123/".toHttpUrl()))
        assertTrue(UniversalMediaExtractor.isTikTokUrl("https://www.tiktok.com/@user/video/123".toHttpUrl()))
        assertEquals(DownloadCategory.App, UniversalMediaExtractor.categoryOf("Mika-v1.apk", "application/octet-stream"))
        assertEquals(DownloadCategory.Video, UniversalMediaExtractor.categoryOf("clip_tiktok.mp4", "video/mp4"))
        assertEquals(DownloadCategory.Document, UniversalMediaExtractor.categoryOf("report.pdf", "application/pdf"))
        assertEquals("invoice 2026.pdf", UniversalMediaExtractor.guessFileName("https://a.com/x", "attachment; filename=\"invoice 2026.pdf\"", "application/pdf"))
        assertEquals(5242880L, UniversalMediaExtractor.parseContentLength("bytes 0-0/5242880", "1"))
    }
}
