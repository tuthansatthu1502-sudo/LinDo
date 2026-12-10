package do_.linux.lindo.core.update

import com.sun.net.httpserver.HttpServer
import do_.linux.lindo.core.diagnostics.LinDoDiagnosticLogger
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class UpdatePromptTest {
    @Test
    fun laterKeepsManualUpdateAvailableAndNewBuildPromptsAgain() = runBlocking {
        val manager = AppUpdateManager
        val oldRelease = manager.lastPromptedRelease
        val oldPersist = manager.persistPromptedRelease
        val oldInstaller = manager.apkInstaller
        val oldCache = manager.cacheDirProvider
        val oldVersionName = LinDoDiagnosticLogger.APP_VERSION_NAME
        val cache = Files.createTempDirectory("lindo-update-test").toFile()
        val saved = mutableListOf<String>()
        val bytes = ByteArray(120_000) { it.toByte() }
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val base = "http://127.0.0.1:${server.address.port}"
        val installedBuild = LinDoDiagnosticLogger.APP_BUILD
        var build = installedBuild
        var downloads = 0
        var installs = 0
        server.createContext("/release") { exchange ->
            val release = """{"tag_name":"v1.5.0","assets":[{"name":"lindo-1.5.0-build$build.apk",
                "digest":"sha256:$digest","size":${bytes.size},"browser_download_url":"$base/app.apk"}]}""".toByteArray()
            exchange.sendResponseHeaders(200, release.size.toLong())
            exchange.responseBody.use { it.write(release) }
        }
        server.createContext("/app.apk") { exchange ->
            downloads++
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            // Pin a stable baseline matching mock tag_name v1.5.0 so same-build check is
            // deterministic even when the repo manifest is on a pre-release (e.g. 1.1.59-beta.1).
            LinDoDiagnosticLogger.bindInstalledVersion("1.5.0", installedBuild)
            manager.cacheDirProvider = { cache }
            manager.lastPromptedRelease = ""
            manager.persistPromptedRelease = { saved.add(it) }
            manager.apkInstaller = { file, _ ->
                assertContentEquals(bytes, file.readBytes())
                installs++
                Result.success(Unit)
            }
            suspend fun check(manual: Boolean = false) =
                manager.checkForUpdates(manual, "$base/release").getOrThrow()

            check()
            assertFalse(manager.hasPendingNotice)
            build++
            val available = check()
            assertTrue(manager.hasPendingNotice)
            assertFalse(manager.dialogVisible)
            assertTrue(saved.isEmpty())
            manager.acknowledgeNotice(available)
            check()
            assertFalse(manager.hasPendingNotice)
            val release = check(manual = true)
            assertTrue(manager.dialogVisible)
            assertEquals(0, downloads)
            manager.downloadAndInstall(release) { error("Expected the local installer") }
            assertEquals(1, downloads)
            assertEquals(1, installs)
            assertFalse(manager.dialogVisible)
            // A cache hit is also an install and must pass the same verification.
            for (bad in listOf("", "z".repeat(64), "a".repeat(63))) {
                manager.downloadAndInstall(release.copy(sha256 = bad)) { error("Unexpected fallback") }
                assertEquals(1, installs)
                assertEquals(1, downloads)
                assertFalse(manager.cachedApkReady)
            }
            manager.downloadAndInstall(release.copy(sha256 = "0".repeat(64))) { error("Unexpected fallback") }
            assertEquals(1, installs)
            assertEquals(2, downloads)
            build++
            check()
            assertTrue(manager.hasPendingNotice)
            assertFalse(manager.dialogVisible)
            manager.openDialog()
            assertTrue(manager.dialogVisible)
            assertEquals(2, saved.distinct().size)
        } finally {
            manager.dismissDialog()
            build = installedBuild
            try {
                manager.checkForUpdates(apiEndpointOverride = "$base/release")
            } finally {
                server.stop(0)
                manager.lastPromptedRelease = oldRelease
                manager.persistPromptedRelease = oldPersist
                manager.apkInstaller = oldInstaller
                manager.cacheDirProvider = oldCache
                LinDoDiagnosticLogger.bindInstalledVersion(oldVersionName, installedBuild)
                cache.deleteRecursively()
            }
        }
    }
}
