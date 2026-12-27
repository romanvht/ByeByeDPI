package io.github.romanvht.byedpi.utility

import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketException
import java.net.URI
import java.net.URISyntaxException
import java.net.UnknownHostException

internal const val SOCKS5_FALLBACK_KEY = "byedpi_socks5_fallback"

private val endpointPattern = Regex("""(?i:socks5://)?(\[[0-9a-fA-F:.]+\]|[0-9.]+):([0-9]+)""")
private val groupFilters = listOf("-H", "-K", "-V", "-j", "-B", "--hosts", "--proto", "--pf", "--ipset", "--copy")

private fun numericAddress(host: String): InetAddress? {
    val ip = host.removeSurrounding("[", "]")
    // Only numeric literals are supported. Reject shorthand and octal IPv4 before parsing.
    if (':' !in ip || '.' in ip) {
        val octets = ip.substringAfterLast(':').split('.')
        if (octets.size != 4) return null
        for (octet in octets) {
            val number = octet.toIntOrNull() ?: return null
            if (number !in 0..255 || number.toString() != octet) return null
        }
    }
    return try {
        // Check IPv6 syntax before getByName so invalid input never triggers DNS.
        if (':' in ip) URI("socks5://[$ip]")
        InetAddress.getByName(ip)
    } catch (_: URISyntaxException) {
        null
    } catch (_: UnknownHostException) {
        null
    }
}

private fun InetAddress.matchesListener(host: String): Boolean {
    val bind = numericAddress(host) ?: return false
    if (!bind.isAnyLocalAddress) return this == bind
    if (bind is Inet4Address && this !is Inet4Address) return false
    if (isLoopbackAddress) return true
    return try {
        NetworkInterface.getByInetAddress(this) != null
    } catch (_: SocketException) {
        // A wildcard listener may own this address. Avoid looping if the lookup fails.
        true
    } catch (_: NullPointerException) {
        // Android before API 31 can encounter a virtual interface without a parent.
        true
    }
}

internal fun normalizeSocks5Fallback(value: String, listener: Pair<String, String>): String? {
    val (host, portText) = endpointPattern.matchEntire(value.trim())?.destructured ?: return null
    val port = portText.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
    if (host.startsWith('[') && ':' !in host) return null
    val address = numericAddress(host) ?: return null
    val (bindHost, bindPort) = listener
    if (address.isAnyLocalAddress) return null
    if (port == bindPort.toIntOrNull() && address.matchesListener(bindHost)) return null
    return "socks5://$host:$port"
}

internal fun List<String>.withSocks5Fallback(
    value: String,
    listener: Pair<String, String>,
    fromUi: Boolean = false,
): List<String> {
    val endpoint = normalizeSocks5Fallback(value, listener) ?: return this
    var insertAt = size
    var groups = 1
    var extraGroups = 1
    val complete = forEachByeDpiOption { name, _, index ->
        when {
            name == "-C" || (name.startsWith("--conne") && "--connect-to".startsWith(name)) -> return this
            name == "--" -> insertAt = index
            name == "-A" || name == "--auto" -> {
                groups++
                // The editor ends the TCP strategy with -An, before the optional UDP group.
                if (fromUi && (index == lastIndex || getOrNull(index + 1) == "-Ku") && insertAt == size) {
                    insertAt = index
                }
            }
            // Only a filtered first group can require an implicit default. --ip is not short for --ipset.
            groups == 1 && name != "--ip" && groupFilters.any { it.startsWith(name) } -> extraGroups = 2
        }
    }
    // A dangling option would consume --auto and turn the fallback into the primary route.
    if (!complete) return this
    require(groups + extraGroups <= 31) { "Too many strategy groups for SOCKS5 fallback" }
    return toMutableList().apply {
        addAll(insertAt, listOf("--auto=t,s,c", "--connect-to=$endpoint"))
    }
}
