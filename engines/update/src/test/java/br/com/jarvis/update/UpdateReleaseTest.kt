package br.com.jarvis.update

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.concurrent.CancellationException

class UpdateReleaseTest {
    private val digest = "a".repeat(64)
    private val json = """{"schema":1,"packageName":"br.com.jarvis","versionCode":1001,
        "versionName":"0.1.1001","sha256":"$digest","bytes":1024,"notes":"Correções"}""".trimIndent()
    private val release = parseRelease(json, "br.com.jarvis")
    private val installed = ApkIdentity("br.com.jarvis", 1, "0.1.0", setOf("current"))
    private val candidate = ApkIdentity("br.com.jarvis", 1001, "0.1.1001", setOf("current"))

    @Test fun acceptsCompatibleMetadataAndApk() {
        assertEquals(1001L, release.versionCode)
        assertEquals("Correções", release.notes)
        verifyIdentity(installed, candidate, release)
    }

    @Test fun rejectsMalformedAndAmbiguousMetadata() {
        val malformed = listOf(
            json.replace("\"schema\":1", "\"schema\":1,\"schema\":1"),
            json.replace("1001,", "\"1001\","),
            json.replace("1001,", "1001.0,"),
            json.replace("\"notes\"", "\"url\""),
            json.replace(digest, "gg"),
            json.replace("\"bytes\":1024", "\"bytes\":262144001"),
            json.replace("\"bytes\":1024", "\"bytes\":0"),
            json.replace("br.com.jarvis", "other.package"),
            json + "{}",
        )
        malformed.forEach { raw -> assertThrows(Exception::class.java) { parseRelease(raw, "br.com.jarvis") } }
    }

    @Test fun rejectsDowngradeWrongPackageCertificateOrVersion() {
        listOf(
            candidate.copy(packageName = "another"),
            candidate.copy(code = 1002),
            candidate.copy(name = "0.1.1002"),
            candidate.copy(signers = setOf("different")),
            candidate.copy(signers = setOf("current", "additional")),
            candidate.copy(signers = emptySet()),
        ).forEach { archive ->
            assertThrows(InvalidUpdate::class.java) { verifyIdentity(installed, archive, release) }
        }
        assertThrows(InvalidUpdate::class.java) { verifyIdentity(candidate, candidate, release) }
    }

    @Test fun limitsRedirectsToTheChannelAndGithubAssetHosts() {
        val repository = "example/jarvis-apk"
        fun permits(url: String) = allowedReleaseUrl(url.toHttpUrl(), repository)
        assertTrue(permits("https://github.com/example/jarvis-apk/releases/download/jarvis-1001/jarvis.apk"))
        assertTrue(permits("https://release-assets.githubusercontent.com/asset?token=temporary"))
        assertFalse(permits("https://github.com/other/jarvis-apk/releases/download/a"))
        assertFalse(permits("https://github.com/example/jarvis-apk/releases/%2Fother"))
        assertFalse(permits("https://release-assets.githubusercontent.com.attacker.example/a"))
        assertFalse(permits("https://name@release-assets.githubusercontent.com/a"))
        assertFalse(permits("http://github.com/example/jarvis-apk/releases/download/a"))
    }

    @Test fun usesStandardSha256Encoding() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            "abc".encodeToByteArray().sha256(),
        )
    }

    @Test fun verifiesStreamLengthDigestAndProgress() {
        val content = "APK de teste".encodeToByteArray()
        val metadata = release.copy(bytes = content.size.toLong(), sha256 = content.sha256())
        val output = ByteArrayOutputStream()
        val progress = mutableListOf<Long>()
        verifyBytes(content.inputStream(), metadata, output, onProgress = { progress.add(it) })
        assertEquals(content.toList(), output.toByteArray().toList())
        assertEquals(content.size.toLong(), progress.last())
        assertThrows(InvalidUpdate::class.java) { verifyBytes(content.inputStream(), metadata.copy(sha256 = digest)) }
        assertThrows(InvalidUpdate::class.java) { verifyBytes(content.inputStream(), metadata.copy(bytes = metadata.bytes - 1)) }
        assertThrows(InvalidUpdate::class.java) { verifyBytes(content.inputStream(), metadata.copy(bytes = metadata.bytes + 1)) }
        assertThrows(CancellationException::class.java) {
            verifyBytes(content.inputStream(), metadata, beforeRead = { throw CancellationException() })
        }
    }
}
