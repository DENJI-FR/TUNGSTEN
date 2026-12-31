package com.phonepulse.monitor

import com.phonepulse.monitor.storage.AppCacheEntry
import com.phonepulse.monitor.storage.CacheAggregation
import com.phonepulse.monitor.storage.CacheSortOrder
import com.phonepulse.monitor.storage.GuidedSessionController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CacheCleanerTests {

    private val sampleEntries = listOf(
        AppCacheEntry(
            appName = "YouTube",
            packageName = "com.google.android.youtube",
            appIcon = null,
            cacheBytes = 410L * 1024L * 1024L,
            dataBytes = 900L * 1024L * 1024L,
            appBytes = 150L * 1024L * 1024L,
            isSystemApp = false
        ),
        AppCacheEntry(
            appName = "Instagram",
            packageName = "com.instagram.android",
            appIcon = null,
            cacheBytes = 840L * 1024L * 1024L,
            dataBytes = 1_500L * 1024L * 1024L,
            appBytes = 180L * 1024L * 1024L,
            isSystemApp = false
        ),
        AppCacheEntry(
            appName = "Chrome",
            packageName = "com.android.chrome",
            appIcon = null,
            cacheBytes = 620L * 1024L * 1024L,
            dataBytes = 820L * 1024L * 1024L,
            appBytes = 210L * 1024L * 1024L,
            isSystemApp = false
        ),
        AppCacheEntry(
            appName = "Play Services",
            packageName = "com.google.android.gms",
            appIcon = null,
            cacheBytes = 1_100L * 1024L * 1024L,
            dataBytes = 2_000L * 1024L * 1024L,
            appBytes = 400L * 1024L * 1024L,
            isSystemApp = true
        ),
        AppCacheEntry(
            appName = "Calculator",
            packageName = "com.google.android.calculator",
            appIcon = null,
            cacheBytes = 0L,
            dataBytes = 2L * 1024L * 1024L,
            appBytes = 8L * 1024L * 1024L,
            isSystemApp = false
        )
    )

    @Test
    fun filterAndSort_excludesSystemByDefault_andSortsLargestCacheFirst() {
        val result = CacheAggregation.filterAndSort(
            entries = sampleEntries,
            includeSystemApps = false,
            searchQuery = "",
            sortOrder = CacheSortOrder.LARGEST_CACHE
        )
        assertEquals(
            listOf("Instagram", "Chrome", "YouTube", "Calculator"),
            result.map { it.appName }
        )
    }

    @Test
    fun filterAndSort_includesSystemAppsWhenEnabled() {
        val result = CacheAggregation.filterAndSort(
            entries = sampleEntries,
            includeSystemApps = true,
            searchQuery = "",
            sortOrder = CacheSortOrder.LARGEST_CACHE
        )
        assertEquals("Play Services", result.first().appName)
        assertEquals(5, result.size)
    }

    @Test
    fun filterAndSort_nameOrderSortsAlphabetically() {
        val result = CacheAggregation.filterAndSort(
            entries = sampleEntries,
            includeSystemApps = false,
            searchQuery = "",
            sortOrder = CacheSortOrder.NAME
        )
        assertEquals(
            listOf("Calculator", "Chrome", "Instagram", "YouTube"),
            result.map { it.appName }
        )
    }

    @Test
    fun filterAndSort_searchMatchesNameOrPackageCaseInsensitively() {
        val byName = CacheAggregation.filterAndSort(
            entries = sampleEntries,
            includeSystemApps = false,
            searchQuery = "  insta ",
            sortOrder = CacheSortOrder.LARGEST_CACHE
        )
        assertEquals(listOf("com.instagram.android"), byName.map { it.packageName })

        val byPackage = CacheAggregation.filterAndSort(
            entries = sampleEntries,
            includeSystemApps = true,
            searchQuery = "android.gms",
            sortOrder = CacheSortOrder.LARGEST_CACHE
        )
        assertEquals(listOf("Play Services"), byPackage.map { it.appName })
    }

    @Test
    fun totalReclaimableAndActualFreedDiff_areHonestAndNeverNegative() {
        val userOnly = CacheAggregation.filterAndSort(
            entries = sampleEntries,
            includeSystemApps = false,
            searchQuery = "",
            sortOrder = CacheSortOrder.LARGEST_CACHE
        )
        val expectedTotal = (410L + 840L + 620L) * 1024L * 1024L
        assertEquals(expectedTotal, CacheAggregation.totalReclaimableBytes(userOnly))

        // Real decrease reported accurately
        assertEquals(
            840L * 1024L * 1024L,
            CacheAggregation.computeActualFreedBytes(
                beforeBytes = expectedTotal,
                afterBytes = expectedTotal - (840L * 1024L * 1024L)
            )
        )

        // When cache grew or didn't shrink, freed is strictly 0 (never negative or simulated)
        assertEquals(
            0L,
            CacheAggregation.computeActualFreedBytes(
                beforeBytes = 100_000L,
                afterBytes = 125_000L
            )
        )
    }

    @Test
    fun guidedSessionController_skipsZeroCacheApps_andAdvancesCleanly() {
        val userOnly = CacheAggregation.filterAndSort(
            entries = sampleEntries,
            includeSystemApps = false,
            searchQuery = "",
            sortOrder = CacheSortOrder.LARGEST_CACHE
        )
        val total = CacheAggregation.totalReclaimableBytes(userOnly)
        val session1 = GuidedSessionController.start(userOnly, total)
        assertNotNull(session1)
        assertEquals(3, session1!!.queue.size)
        assertEquals("Instagram", session1.currentApp?.appName)
        assertEquals("Chrome", session1.nextApp?.appName)
        assertTrue(session1.hasNext)

        val session2 = GuidedSessionController.advance(session1)
        assertNotNull(session2)
        assertEquals("Chrome", session2!!.currentApp?.appName)
        assertTrue(session2.openedPackages.contains("com.instagram.android"))
        assertTrue(session2.openedPackages.contains("com.android.chrome"))

        val session3 = GuidedSessionController.advance(session2)
        assertNotNull(session3)
        assertEquals("YouTube", session3!!.currentApp?.appName)
        assertFalse(session3.hasNext)

        val finished = GuidedSessionController.advance(session3)
        assertNull(finished)
    }
}
