package io.github.lovislog.lexi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppUpdatesTest {
    @Test
    fun selectsNewestVerifiedStableReleaseByVersion() {
        val json = listOf(
            release("v0.9.0"),
            release("v0.13.0", state = "starter"),
            release("v0.10.1"),
            release("v0.14.0", draft = true),
            release("v0.15.0", digest = null),
            release("v0.16.0", apkName = "app-release.apk"),
            release("v0.17.0-preview"),
            release("v1.0.0", prerelease = true),
        ).joinToString(prefix = "[", postfix = "]")

        val update = latestAppUpdate(json, "0.8.0")

        assertEquals("v0.10.1", update?.tag)
        assertEquals("Release notes", update?.notes)
        assertEquals("Lexi-v0.10.1.apk", update?.apkName)
        assertEquals("0.10.1", update?.versionName)
        assertEquals("a".repeat(64), update?.sha256)
    }

    @Test
    fun skipsInstalledAndOlderVersions() {
        val json = listOf(release("v0.9.0"), release("v0.10.1"), release("v0.12.0-preview", prerelease = true))
            .joinToString(prefix = "[", postfix = "]")

        assertNull(latestAppUpdate(json, "0.10.1"))
    }

    @Test
    fun recognizesStableVersionAfterAPreview() {
        val json = "[${release("v0.2.8")}]"
        assertEquals("0.2.8", latestAppUpdate(json, "0.2.7-preview")?.versionName)
    }

    private fun release(
        tag: String,
        state: String = "uploaded",
        draft: Boolean = false,
        prerelease: Boolean = false,
        digest: String? = "sha256:${"a".repeat(64)}",
        apkName: String = "Lexi-$tag.apk",
    ): String {
        val digestJson = digest?.let { "\"$it\"" } ?: "null"
        return """
            {
              "tag_name": "$tag",
              "draft": $draft,
              "prerelease": $prerelease,
              "body": "Release notes",
              "assets": [{"name": "$apkName", "state": "$state", "size": 1024, "digest": $digestJson}]
            }
        """.trimIndent()
    }
}
