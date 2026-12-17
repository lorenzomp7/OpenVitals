package tech.mmarca.openvitals.core.presentation

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test

class HealthConnectSourceResolverTest {
    @Test
    fun `resolve falls back to heuristic label when package is missing`() {
        val context = mockk<Context>()
        val packageManager = mockk<PackageManager>()
        every { context.packageManager } returns packageManager
        every { packageManager.getApplicationInfo("com.samsung.health", 0) } throws PackageManager.NameNotFoundException()

        val resolved = HealthConnectSourceResolver(context).resolve("com.samsung.health")

        assertEquals("Samsung Health", resolved.label)
    }

    @Test
    fun `resolve uses package manager label when available`() {
        val context = mockk<Context>()
        val packageManager = mockk<PackageManager>()
        val appInfo = ApplicationInfo()
        every { context.packageManager } returns packageManager
        every { packageManager.getApplicationInfo("com.example.tracker", 0) } returns appInfo
        every { packageManager.getApplicationLabel(appInfo) } returns "Example Tracker"
        every { packageManager.getApplicationIcon(appInfo) } returns mockk(relaxed = true)

        val resolved = HealthConnectSourceResolver(context).resolve("com.example.tracker")

        assertEquals("Example Tracker", resolved.label)
    }

    @Test
    fun `label reads the name without loading the icon`() {
        val context = mockk<Context>()
        val packageManager = mockk<PackageManager>()
        val appInfo = ApplicationInfo()
        every { context.packageManager } returns packageManager
        every { packageManager.getApplicationInfo("com.example.tracker", 0) } returns appInfo
        every { packageManager.getApplicationLabel(appInfo) } returns "Example Tracker"

        // A strict mock: asking for the icon would throw.
        assertEquals("Example Tracker", HealthConnectSourceResolver(context).label("com.example.tracker"))
    }

    @Test
    fun `label falls back to the heuristic name when the package is missing`() {
        val context = mockk<Context>()
        val packageManager = mockk<PackageManager>()
        every { context.packageManager } returns packageManager
        every { packageManager.getApplicationInfo("com.garmin.connect", 0) } throws PackageManager.NameNotFoundException()

        assertEquals("Garmin", HealthConnectSourceResolver(context).label("com.garmin.connect"))
    }
}
