package com.ettcounter.common.sync

// Parses and validates Meta Quest host/IP inputs into canonical HTTP base URLs for ETT FileShareManager.
object QuestEndpointFormatter {
    const val DEFAULT_ETT_PORT = 8090

    sealed interface EndpointParseResult {
        data object Empty : EndpointParseResult
        data class Valid(
            val cleanedInput: String,
            val displayHostPort: String,
            val baseUrl: String
        ) : EndpointParseResult
        data object Invalid : EndpointParseResult
    }

    private val ipv4CandidateRegex = Regex("""^\d+(?:\.\d+)*$""")
    private val hostnameLabelRegex = Regex("""^[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?$""")
    private val ipv6BodyRegex = Regex("""^[0-9a-fA-F:]+(?:%[a-zA-Z0-9._-]+)?$""")

    // Parses an IPv4/IPv6/hostname string with optional http:// scheme and optional :port (defaults to 8090).
    fun parse(rawInput: String): EndpointParseResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return EndpointParseResult.Empty

        // Reject unsupported schemes (e.g., https://), whitespace, queries, or fragments.
        if (trimmed.any { it.isWhitespace() } || trimmed.contains('?') || trimmed.contains('#')) {
            return EndpointParseResult.Invalid
        }
        val lower = trimmed.lowercase()
        val afterScheme = when {
            lower.startsWith("http://") -> trimmed.substring(7)
            trimmed.contains("://") -> return EndpointParseResult.Invalid
            else -> trimmed
        }

        val withoutTrailingSlash = afterScheme.trimEnd('/')
        if (withoutTrailingSlash.isEmpty() || withoutTrailingSlash.contains('/')) {
            return EndpointParseResult.Invalid
        }

        val host: String
        val port: Int
        if (withoutTrailingSlash.startsWith("[")) {
            val closeIdx = withoutTrailingSlash.indexOf(']')
            if (closeIdx <= 1) return EndpointParseResult.Invalid
            val ipv6Body = withoutTrailingSlash.substring(1, closeIdx)
            if (!ipv6BodyRegex.matches(ipv6Body) || !ipv6Body.contains(':')) {
                return EndpointParseResult.Invalid
            }
            host = "[$ipv6Body]"
            val remainder = withoutTrailingSlash.substring(closeIdx + 1)
            port = if (remainder.isEmpty()) {
                DEFAULT_ETT_PORT
            } else if (remainder.startsWith(":")) {
                parsePort(remainder.substring(1)) ?: return EndpointParseResult.Invalid
            } else {
                return EndpointParseResult.Invalid
            }
        } else {
            val colonCount = withoutTrailingSlash.count { it == ':' }
            if (colonCount > 1) return EndpointParseResult.Invalid
            if (colonCount == 1) {
                val idx = withoutTrailingSlash.indexOf(':')
                host = withoutTrailingSlash.substring(0, idx)
                port = parsePort(withoutTrailingSlash.substring(idx + 1)) ?: return EndpointParseResult.Invalid
            } else {
                host = withoutTrailingSlash
                port = DEFAULT_ETT_PORT
            }
            if (!isValidHostOrIpv4(host)) return EndpointParseResult.Invalid
        }

        val cleanedInput = if (port == DEFAULT_ETT_PORT) host else "$host:$port"
        val displayHostPort = "$host:$port"
        val baseUrl = "http://$host:$port"
        return EndpointParseResult.Valid(
            cleanedInput = cleanedInput,
            displayHostPort = displayHostPort,
            baseUrl = baseUrl
        )
    }

    private fun parsePort(rawPort: String): Int? {
        if (rawPort.isEmpty() || !rawPort.all { it.isDigit() }) return null
        val parsed = rawPort.toIntOrNull() ?: return null
        return parsed.takeIf { it in 1..65535 }
    }

    private fun isValidHostOrIpv4(host: String): Boolean {
        if (host.isEmpty() || host.length > 253) return false
        if (ipv4CandidateRegex.matches(host)) {
            val octets = host.split('.')
            if (octets.size != 4) return false
            return octets.all { part ->
                val num = part.toIntOrNull() ?: return@all false
                num in 0..255 && (part.length == 1 || !part.startsWith('0'))
            }
        }
        val labels = host.split('.')
        if (labels.any { !hostnameLabelRegex.matches(it) }) return false
        // Reject purely numeric TLD/single labels like "999"
        if (labels.last().all { it.isDigit() }) return false
        return true
    }
}
