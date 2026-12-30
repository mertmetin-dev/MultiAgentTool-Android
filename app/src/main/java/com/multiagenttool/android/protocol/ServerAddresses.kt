package com.multiagenttool.android.protocol

private const val MAX_STORED_HOSTS = 6

/**
 * The server with [host] as the address to try first. Older addresses are dropped when there are too
 * many, but not the .local name, which stays right when the address of the computer changes.
 */
fun PairedServer.withPreferredHost(host: String): PairedServer {
    val all = (listOf(host) + hosts).distinct()
    val names = all.drop(1).filter { it.endsWith(".local", ignoreCase = true) }
    val others = all.drop(1) - names.toSet()
    val kept = others.take((MAX_STORED_HOSTS - 1 - names.size).coerceAtLeast(0))
    return copy(hosts = listOf(host) + kept + names)
}

/** An address the user typed in, such as "192.168.1.20" or "192.168.1.20:47821". */
data class ManualAddress(val host: String, val port: Int) {
    companion object {
        /** Null unless it is an address in the local network. */
        fun parse(input: String, defaultPort: Int): ManualAddress? {
            val parts = input.trim().split(':')
            if (parts.size > 2) return null
            val host = parts[0]
            val port = if (parts.size == 2) parts[1].toIntOrNull() ?: return null else defaultPort
            if (port !in 1..65535 || !LocalHostValidator.isLocalHost(host)) return null
            return ManualAddress(host, port)
        }
    }
}
