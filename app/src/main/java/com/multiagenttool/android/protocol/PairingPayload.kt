package com.multiagenttool.android.protocol

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/**
 * Parsed representation of the desktop pairing QR code:
 * multiagenttool://pair?v=1&h=<hosts>&p=<port>&f=<sha256-base64url>&c=<one-time-code>
 */
data class PairingPayload(
    val hosts: List<String>,
    val port: Int,
    val fingerprint: String,
    val code: String
) {
    sealed interface ParseResult {
        data class Success(val payload: PairingPayload) : ParseResult
        data class Invalid(val reason: Reason) : ParseResult
    }

    enum class Reason {
        INVALID_URI,
        UNSUPPORTED_VERSION,
        INVALID_HOST,
        INVALID_PORT,
        INVALID_FINGERPRINT,
        INVALID_CODE
    }

    companion object {
        private val FINGERPRINT_REGEX = Regex("^[A-Za-z0-9_-]{43}$")
        private val CODE_REGEX = Regex("^[A-Za-z0-9_-]{16,128}$")

        fun parse(raw: String): ParseResult {
            val uri = try {
                URI(raw.trim())
            } catch (_: Exception) {
                return ParseResult.Invalid(Reason.INVALID_URI)
            }

            if (!uri.scheme.equals("multiagenttool", ignoreCase = true) ||
                !uri.host.equals("pair", ignoreCase = true)
            ) {
                return ParseResult.Invalid(Reason.INVALID_URI)
            }

            val params = parseQuery(uri.rawQuery ?: return ParseResult.Invalid(Reason.INVALID_URI))

            val version = params["v"]
            if (version != "1") {
                return ParseResult.Invalid(Reason.UNSUPPORTED_VERSION)
            }

            val rawHosts = params["h"].orEmpty()
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()

            if (rawHosts.isEmpty() || rawHosts.any { !LocalHostValidator.isLocalHost(it) }) {
                return ParseResult.Invalid(Reason.INVALID_HOST)
            }

            val port = params["p"]?.toIntOrNull()
            if (port == null || port !in 1..65535) {
                return ParseResult.Invalid(Reason.INVALID_PORT)
            }

            val fingerprint = params["f"].orEmpty()
            if (!FINGERPRINT_REGEX.matches(fingerprint)) {
                return ParseResult.Invalid(Reason.INVALID_FINGERPRINT)
            }

            val code = params["c"].orEmpty()
            if (!CODE_REGEX.matches(code)) {
                return ParseResult.Invalid(Reason.INVALID_CODE)
            }

            return ParseResult.Success(
                PairingPayload(
                    hosts = rawHosts,
                    port = port,
                    fingerprint = fingerprint,
                    code = code
                )
            )
        }

        private fun parseQuery(rawQuery: String): Map<String, String> {
            val map = LinkedHashMap<String, String>()
            for (pair in rawQuery.split('&')) {
                if (pair.isEmpty()) continue
                val eq = pair.indexOf('=')
                if (eq <= 0) continue
                val key = URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8.name())
                val value = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8.name())
                map[key] = value
            }
            return map
        }
    }
}
