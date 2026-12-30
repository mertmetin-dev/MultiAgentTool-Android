package com.multiagenttool.android.protocol

/**
 * Validates that a host is strictly a private IPv4 address or a single-label .local mDNS name.
 * Mirrors the desktop server's local-network-only policy.
 */
object LocalHostValidator {

    private val MDNS_LOCAL_REGEX = Regex("^[A-Za-z0-9_-]{1,63}\\.local$", RegexOption.IGNORE_CASE)

    fun isLocalHost(host: String): Boolean {
        val trimmed = host.trim()
        if (trimmed.isEmpty()) return false
        return isPrivateIpv4(trimmed) || MDNS_LOCAL_REGEX.matches(trimmed)
    }

    fun isPrivateIpv4(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        val octets = parts.map { part ->
            if (part.isEmpty() || (part.length > 1 && part.startsWith('0'))) return false
            part.toIntOrNull()?.takeIf { it in 0..255 } ?: return false
        }
        val a = octets[0]
        val b = octets[1]
        return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168)
    }
}
