package br.com.jarvis.update

import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.InputStream
import java.io.OutputStream
import java.io.StringReader
import java.security.MessageDigest

data class UpdateRelease(
    val packageName: String,
    val versionCode: Long,
    val versionName: String,
    val sha256: String,
    val bytes: Long,
    val notes: String,
)

internal const val MAX_APK = 250L * 1024 * 1024
internal val repositoryPattern = Regex("[A-Za-z0-9][A-Za-z0-9-]{0,38}/[A-Za-z0-9_.-]{1,100}")
private val digestPattern = Regex("[0-9a-f]{64}")
private val versionPattern = Regex("[0-9]+\\.[0-9]+\\.[0-9]+(?:-[A-Za-z0-9.-]+)?")

internal class InvalidUpdate : Exception()

internal fun parseRelease(text: String, applicationId: String): UpdateRelease {
    val fields = mutableMapOf<String, String>()
    val integers = setOf("schema", "versionCode", "bytes")
    val strings = setOf("packageName", "versionName", "sha256", "notes")
    JsonReader(StringReader(text)).use { reader ->
        reader.strictness = Strictness.STRICT
        reader.beginObject()
        while (reader.hasNext()) {
            val name = reader.nextName()
            val expected = when (name) {
                in integers -> JsonToken.NUMBER
                in strings -> JsonToken.STRING
                else -> throw InvalidUpdate()
            }
            if (name in fields || reader.peek() != expected) throw InvalidUpdate()
            fields[name] = reader.nextString()
        }
        reader.endObject()
        if (reader.peek() != JsonToken.END_DOCUMENT) throw InvalidUpdate()
    }
    val code = fields["versionCode"]?.toLongOrNull() ?: throw InvalidUpdate()
    val bytes = fields["bytes"]?.toLongOrNull() ?: throw InvalidUpdate()
    val version = fields["versionName"] ?: throw InvalidUpdate()
    val sha = fields["sha256"] ?: throw InvalidUpdate()
    val notes = fields["notes"] ?: throw InvalidUpdate()
    if (fields["schema"] != "1" || fields["packageName"] != applicationId ||
        code !in 1..2_100_000_000 || bytes !in 1..MAX_APK ||
        version.length > 64 || !versionPattern.matches(version) ||
        !digestPattern.matches(sha) || notes.length > 6000
    ) throw InvalidUpdate()
    return UpdateRelease(applicationId, code, version, sha, bytes, notes)
}

internal data class ApkIdentity(val packageName: String, val code: Long, val name: String?, val signers: Set<String>)

internal fun verifyIdentity(installed: ApkIdentity, apk: ApkIdentity, release: UpdateRelease) {
    if (apk.packageName != installed.packageName || apk.packageName != release.packageName ||
        apk.code <= installed.code || apk.code != release.versionCode || apk.name != release.versionName ||
        installed.signers.isEmpty() || installed.signers != apk.signers
    ) throw InvalidUpdate()
}

internal fun ByteArray.sha256() = MessageDigest.getInstance("SHA-256").digest(this).hex()

internal fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

internal fun verifyBytes(
    input: InputStream,
    release: UpdateRelease,
    output: OutputStream? = null,
    beforeRead: () -> Unit = {},
    onProgress: (Long) -> Unit = {},
) {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        beforeRead()
        val length = input.read(buffer)
        if (length < 0) break
        total += length
        if (total > release.bytes) throw InvalidUpdate()
        output?.write(buffer, 0, length)
        digest.update(buffer, 0, length)
        onProgress(total)
    }
    if (total != release.bytes || digest.digest().hex() != release.sha256) throw InvalidUpdate()
}
