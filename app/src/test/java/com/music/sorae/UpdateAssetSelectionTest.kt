package com.music.sorae

import com.music.sorae.data.AppUpdateChecker
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdateAssetSelectionTest {

    private val release = Json.parseToJsonElement(
        """
        {"assets":[
          {"name":"Sorae-v1.9.1.apk","browser_download_url":"https://x/universal","state":"uploaded","digest":"sha256:${"a".repeat(64)}","size":100},
          {"name":"Sorae-v1.9.1_arm64-v8a.apk","browser_download_url":"https://x/arm64","state":"uploaded","digest":"sha256:${"b".repeat(64)}","size":70},
          {"name":"Sorae-v1.9.1_armeabi-v7a.apk","browser_download_url":"https://x/arm","state":"uploaded","digest":"sha256:${"c".repeat(64)}","size":60},
          {"name":"SoraeTV-v1.9.1.apk","browser_download_url":"https://x/tv","state":"uploaded","digest":"sha256:${"d".repeat(64)}","size":90}
        ]}
        """.trimIndent(),
    ).jsonObject

    @Test
    fun `the device ABI split wins over the universal APK`() {
        val asset = AppUpdateChecker.selectUpdateApk(release, listOf("arm64-v8a", "armeabi-v7a"), "Sorae-")
        assertEquals("Sorae-v1.9.1_arm64-v8a.apk", asset?.name)
        assertEquals("https://x/arm64", asset?.url)
        assertEquals("b".repeat(64), asset?.sha256)
        assertEquals(70L, asset?.size)
    }

    @Test
    fun `the universal APK is the fallback when no ABI matches`() {
        val asset = AppUpdateChecker.selectUpdateApk(release, listOf("x86_64"), "Sorae-")
        assertEquals("Sorae-v1.9.1.apk", asset?.name)
    }

    @Test
    fun `the TV APK is never selected by the phone prefix`() {
        val asset = AppUpdateChecker.selectUpdateApk(release, listOf("arm64-v8a"), "Sorae-")
        assertEquals("Sorae-v1.9.1_arm64-v8a.apk", asset?.name)
        assertNull(AppUpdateChecker.selectUpdateApk(release, emptyList(), "NoSuchPrefix-"))
    }

    @Test
    fun `a different or unreadable package is refused, never thrown`() {
        assertEquals(true, AppUpdateChecker.isExpectedPackage("com.music.sorae", "com.music.sorae"))
        // A dev build offered the release APK.
        assertEquals(false, AppUpdateChecker.isExpectedPackage("com.music.sorae", "com.dev.sorae"))
        assertEquals(false, AppUpdateChecker.isExpectedPackage(null, "com.music.sorae"))
    }

    private fun apk(name: String) =
        """{"name":"$name","browser_download_url":"https://x/$name","state":"uploaded"}"""

    private fun releases(vararg assetNames: List<String>) = Json.parseToJsonElement(
        assetNames.joinToString(",", "[", "]") { names -> """{"assets":[${names.joinToString(",") { apk(it) }}]}""" },
    ).jsonArray

    @Test
    fun `TV skips a newer release that has no TV APK`() {
        val update = AppUpdateChecker.findTvUpdate(
            releases(listOf("Sorae-v1.12.apk"), listOf("Sorae-v1.11.apk", "SoraeTV-v1.11.apk")),
            listOf("arm64-v8a"),
            "SoraeTV-",
        )
        assertEquals("1.11", update?.version)
        assertEquals("SoraeTV-v1.11.apk", update?.asset?.name)
    }

    @Test
    fun `TV version comes from the file name, not the release order`() {
        val update = AppUpdateChecker.findTvUpdate(
            releases(listOf("SoraeTV-v1.9.apk"), listOf("SoraeTV-v1.10.1_arm64-v8a.apk")),
            listOf("arm64-v8a"),
            "SoraeTV-",
        )
        assertEquals("1.10.1", update?.version)
    }

    @Test
    fun `TV has nothing to offer when no release has a TV APK`() {
        assertNull(AppUpdateChecker.findTvUpdate(releases(listOf("Sorae-v1.12.apk")), emptyList(), "SoraeTV-"))
    }
    @Test
    fun generationVersionsAndMigration() {
        assertEquals(true, AppUpdateChecker.validStableVersion("0A-000"))
        assertEquals(false, AppUpdateChecker.validStableVersion("0A-000-beta2"))
        assertEquals(true, AppUpdateChecker.isNewer("0A-000", "1.13.2"))
        assertEquals(false, AppUpdateChecker.isNewer("1.13.2", "0A-000"))
        assertEquals(true, AppUpdateChecker.isNewer("0A-000", "0A-000-beta2"))
        assertEquals(true, AppUpdateChecker.isNewer("1B-000", "9A-999"))
        assertEquals(false, AppUpdateChecker.isNewer("9A-999", "1B-000"))
        assertEquals(false, AppUpdateChecker.isNewer("0A-000", "0A-000"))
        val update = AppUpdateChecker.findTvUpdate(
            releases(listOf("SoraeTV-v1.13.2.apk"), listOf("SoraeTV-v0A-000.apk")),
            listOf("arm64-v8a"), "SoraeTV-")
        assertEquals("0A-000", update?.version)
    }

    @Test
    fun releaseAssetMustMatchThePublishedVersion() {
        assertNull(AppUpdateChecker.selectUpdateApk(release, listOf("arm64-v8a"), "Sorae-", expectedVersion = "1.12.1"))
        assertEquals("Sorae-v1.9.1_arm64-v8a.apk", AppUpdateChecker.selectUpdateApk(
            release, listOf("arm64-v8a"), "Sorae-", expectedVersion = "1.9.1")?.name)
    }

    @Test
    fun updateRequiresNewerCodeAndIdenticalSignerSet() {
        val cert = setOf("certificate-a")
        assertEquals(true, AppUpdateChecker.compatibleUpdate(49, 48, cert, cert))
        assertEquals(false, AppUpdateChecker.compatibleUpdate(48, 48, cert, cert))
        assertEquals(false, AppUpdateChecker.compatibleUpdate(47, 48, cert, cert))
        assertEquals(false, AppUpdateChecker.compatibleUpdate(49, 48, setOf("certificate-b"), cert))
        assertEquals(false, AppUpdateChecker.compatibleUpdate(49, 48, emptySet(), emptySet()))
    }

    @Test
    fun releaseDownloadRequiresSoraeHttpsUrlAndDigest() {
        val asset = AppUpdateChecker.UpdateAsset("Sorae-v1.12.1.apk",
            "https://github.com/keiphotojapan-gif/Sorae/releases/download/v1.12.1/Sorae-v1.12.1.apk",
            "a".repeat(64), 100L)
        assertEquals(true, AppUpdateChecker.isTrustedReleaseAsset(asset))
        assertEquals(false, AppUpdateChecker.isTrustedReleaseAsset(asset.copy(sha256 = null)))
        assertEquals(false, AppUpdateChecker.isTrustedReleaseAsset(asset.copy(size = 0)))
        assertEquals(false, AppUpdateChecker.isTrustedReleaseAsset(asset.copy(url = "https://example.com/Sorae.apk")))
        assertEquals(false, AppUpdateChecker.validStableVersion("../x"))
    }
}
