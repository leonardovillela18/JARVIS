package br.com.jarvis.internet

import java.net.InetAddress
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

enum class InternetFailure {
    Configuration, NotAuthorized, BlockedAddress, Timeout, Connection, RateLimited, Redirect,
    Response, InvalidData, NotFound, AmbiguousLocation,
}

class InternetException(val reason: InternetFailure, val status: Int? = null) : Exception(reason.name)

data class InternetSource(val title: String, val url: String)

data class InternetResult(
    val summary: String,
    val sources: List<InternetSource>,
    val fields: Map<String, Any>,
    val cached: Boolean,
)

internal object InternetPolicy {
    private val dnsName = Regex("(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z][a-z0-9-]{1,62}")

    fun url(raw: String, allowQuery: Boolean = false): HttpUrl {
        val result = raw.takeIf {
            it.length <= 1024 && it.startsWith("https://") &&
                it.none { char -> char.isWhitespace() || char.isISOControl() || char == '\\' }
        }?.toHttpUrlOrNull()
        if (result == null || result.port != 443 || result.username.isNotEmpty() || result.password.isNotEmpty() ||
            '@' in raw.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#') ||
            !dnsName.matches(result.host) || result.fragment != null ||
            (!allowQuery && result.query != null) ||
            listOf(".local", ".internal", ".localhost", ".lan", ".home", ".test", ".example", ".onion")
                .any { result.host.endsWith(it) }
        ) throw InternetException(InternetFailure.BlockedAddress)
        return result
    }

    fun publicIp(address: InetAddress): Boolean {
        val b = address.address.map { it.toInt() and 255 }
        val (first, second, third) = b
        if (b.size == 4) {
            return first in 1..223 && first !in listOf(10, 127) &&
                !(first == 100 && second in 64..127) &&
                !(first == 169 && second == 254) &&
                !(first == 172 && second in 16..31) &&
                !(first == 192 && (second == 168 || second == 0 && third in setOf(0, 2) ||
                    second == 88 && third == 99)) &&
                !(first == 198 && (second in 18..19 || second == 51 && third == 100)) &&
                !(first == 203 && second == 0 && third == 113)
        }
        return b.size == 16 && first in 0x20..0x3f &&
            !(first == 0x20 && second == 2) &&
            !(first == 0x20 && second == 1 && (third < 2 || third == 0x0d && b[3] == 0xb8)) &&
            !(first == 0x3f && second == 0xff)
    }
}

class InternetConfig(
    pageHosts: Set<String> = emptySet(),
    searchOrigin: String? = null,
    publicApis: Map<String, String> = emptyMap(),
    val weatherAllowed: Boolean = false,
    val marketAllowed: Boolean = false,
) {
    internal val hosts: Set<String>
    internal val search: HttpUrl?
    internal val apis: Map<String, HttpUrl>

    init {
        if (pageHosts.size > 12 || publicApis.size > 8 ||
            publicApis.keys.any { !it.matches(Regex("[a-z][a-z0-9_-]{0,31}")) }
        ) throw InternetException(InternetFailure.Configuration)
        hosts = pageHosts.map {
            val value = InternetPolicy.url("https://$it")
            if (value.encodedPath != "/" || value.host != it.lowercase()) {
                throw InternetException(InternetFailure.Configuration)
            }
            value.host
        }.toSet()
        search = searchOrigin?.let {
            InternetPolicy.url(it).also { url ->
                if (url.encodedPath != "/") throw InternetException(InternetFailure.Configuration)
            }
        }
        apis = publicApis.mapValues { InternetPolicy.url(it.value) }
    }
}
