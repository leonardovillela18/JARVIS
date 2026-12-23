package br.com.jarvis.desktop

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.Locale
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager
import org.json.JSONObject

fun privateIp(value: String): Boolean {
    val parts = value.split('.')
    return parts.size == 4 && parts[0] == "100" && parts[1].toIntOrNull() in 64..127 &&
        parts.all { it.toIntOrNull() in 0..255 && it.toInt().toString() == it }
}

internal fun pinOf(publicKey: ByteArray): String = MessageDigest.getInstance("SHA-256")
    .digest(publicKey).joinToString("") { "%02X".format(Locale.ROOT, it) }

internal fun matchesPin(expected: String, actual: String): Boolean =
    (expected.length == 32 || expected.length == 64) && actual.length == 64 && actual.startsWith(expected)

internal class PinnedServer(private val expected: String) : X509TrustManager {
    var fullPin: String? = null

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
        throw CertificateException()
    }

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
        val leaf = chain.firstOrNull() ?: throw CertificateException()
        leaf.checkValidity()
        val actual = pinOf(leaf.publicKey.encoded)
        if (!matchesPin(expected, actual)) throw CertificateException()
        fullPin = actual
    }
}

internal object SecureChannel {
    private val store get() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun remove(alias: String) = store.deleteEntry(alias)

    fun create(alias: String) {
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
        generator.initialize(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build(),
        )
        generator.generateKeyPair()
    }

    fun exchange(pc: Computer, operation: String, code: String = ""): Pair<String, JSONObject> {
        require(privateIp(pc.address))
        val trust = PinnedServer(pc.pin)
        val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }
        Socket().use { raw ->
            raw.connect(InetSocketAddress(pc.address, 48321), 4000)
            raw.soTimeout = 6000
            val ssl = context.socketFactory.createSocket(raw, pc.address, 48321, true) as SSLSocket
            ssl.use {
                ssl.enabledProtocols = ssl.supportedProtocols.filter { it == "TLSv1.2" || it == "TLSv1.3" }.toTypedArray()
                ssl.soTimeout = if (code.contains('|')) 35000 else 6000
                ssl.startHandshake()
                val verified = checkNotNull(trust.fullPin)
                val input = DataInputStream(ssl.inputStream)
                val nonce = ByteArray(44).also(input::readFully).toString(Charsets.US_ASCII)
                require(Base64.getDecoder().decode(nonce).size == 32)
                val keys = store
                val public = Base64.getEncoder().encodeToString(keys.getCertificate(pc.alias).publicKey.encoded)
                val signature = Signature.getInstance("SHA256withECDSA").run {
                    initSign(keys.getKey(pc.alias, null) as PrivateKey)
                    update("JARVIS/1\n$nonce\n$operation\n$public\n$code".toByteArray())
                    Base64.getEncoder().encodeToString(sign())
                }
                val request = JSONObject().put("Operation", operation).put("Key", public)
                    .put("Code", code).put("Signature", signature).toString().toByteArray()
                DataOutputStream(ssl.outputStream).apply {
                    writeInt(request.size)
                    write(request)
                    flush()
                }
                val size = input.readInt()
                require(size in 1..524288)
                val response = JSONObject(ByteArray(size).also(input::readFully).toString(Charsets.UTF_8))
                if (!response.getBoolean("Ok")) throw SecurityException()
                return verified to response
            }
        }
    }
}
