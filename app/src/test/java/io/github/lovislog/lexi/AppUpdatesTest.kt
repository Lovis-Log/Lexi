package io.github.lovislog.lexi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppUpdatesTest {
    @Test
    fun selectsNewestDownloadablePreviewByVersion() {
        val json = listOf(
            release("v0.9.0-preview"),
            release("v0.13.0-preview", state = "starter"),
            release("v0.10.1-preview"),
            release("v0.14.0-preview", draft = true),
            release("v0.15.0-preview", digest = null),
            release("v0.16.0-preview", apkName = "app-preview.apk"),
            release("v1.0.0"),
        ).joinToString(prefix = "[", postfix = "]")

        val update = latestPreviewUpdate(json, "0.8.0-preview")

        assertEquals("v0.10.1-preview", update?.tag)
        assertEquals("Release notes", update?.notes)
        assertEquals("Lexi-v0.10.1-preview.apk", update?.apkName)
        assertEquals("a".repeat(64), update?.sha256)
    }

    @Test
    fun skipsInstalledAndOlderPreviews() {
        val json = listOf(release("v0.9.0-preview"), release("v0.10.1-preview"))
            .joinToString(prefix = "[", postfix = "]")

        assertNull(latestPreviewUpdate(json, "0.10.1-preview"))
    }

    private fun release(
        tag: String,
        state: String = "uploaded",
        draft: Boolean = false,
        digest: String? = "sha256:${"a".repeat(64)}",
        apkName: String = "Lexi-$tag.apk",
    ): String {
        val digestJson = digest?.let { "\"$it\"" } ?: "null"
        return """
            {
              "tag_name": "$tag",
              "draft": $draft,
              "prerelease": true,
              "body": "Release notes",
              "assets": [{"name": "$apkName", "state": "$state", "size": 1024, "digest": $digestJson}]
            }
        """.trimIndent()
    }
}
