package com.floopel.feature.traveler.links

import io.ktor.http.Url
import io.ktor.http.decodeURLPart
import io.ktor.http.encodeURLPathPart

/** Public web identities only. Private working plans and bearer tokens are not inferred from URLs. */
sealed interface TravelerPublicTarget {
    data class OpenTrip(val id: String) : TravelerPublicTarget
    data class Spot(val slug: String) : TravelerPublicTarget
    data class Quest(val slug: String) : TravelerPublicTarget
    data class Profile(val username: String) : TravelerPublicTarget
    data class Publication(val slug: String) : TravelerPublicTarget
}

data class TravelerPublicLink(val locale: String, val target: TravelerPublicTarget)
data class TravelerIncomingLink(val requestId: Long, val link: TravelerPublicLink)

/** Canonical Traveler web routes over one explicit HTTPS origin per environment. */
class TravelerPublicLinks(origin: String) {
    val origin: String? = canonicalOrigin(origin)

    fun url(target: TravelerPublicTarget, locale: String): String? {
        val base = origin ?: return null
        if (locale !in setOf("id", "en")) return null
        val (path, identifier) = when (target) {
            is TravelerPublicTarget.OpenTrip -> "open-trips" to target.id
            is TravelerPublicTarget.Spot -> "spots" to target.slug
            is TravelerPublicTarget.Quest -> "quests" to target.slug
            is TravelerPublicTarget.Profile -> "u" to target.username
            is TravelerPublicTarget.Publication -> "public-itineraries" to target.slug
        }
        if (!safeSegment(identifier) || target is TravelerPublicTarget.Profile && identifier.startsWith('@')) return null
        return "$base/$locale/$path/${identifier.encodeURLPathPart()}"
    }

    fun text(target: TravelerPublicTarget, locale: String, caption: String): String? =
        url(target, locale)?.let { link -> listOf(caption.trim(), link).filter(String::isNotBlank).joinToString("\n\n") }

    /** Query/fragment values never become actions, credentials, or navigation destinations. */
    fun parse(input: String): TravelerPublicLink? = runCatching {
        if (origin == null || input.length > 4096 || input != input.trim() || input.any { it.isISOControl() || it == '\\' }) return null
        val parsed = Url(input)
        if (canonicalOrigin("${parsed.protocol.name}://${parsed.host}${if (parsed.port == 443) "" else ":${parsed.port}"}") != origin ||
            !parsed.user.isNullOrEmpty() || !parsed.password.isNullOrEmpty()) return null
        // Inspect the original path: URL parsers may normalize dot segments first.
        val withoutQuery = input.substringBefore('?').substringBefore('#')
        val pathStart = withoutQuery.indexOf('/', withoutQuery.indexOf("://") + 3)
        if (pathStart < 0) return null
        val pieces = withoutQuery.substring(pathStart).removePrefix("/").removeSuffix("/").split('/')
        if (pieces.size != 3 || pieces[0] !in setOf("id", "en")) return null
        if (pieces.any { Regex("%(?![a-fA-F0-9]{2})").containsMatchIn(it) }) return null
        val decoded = pieces.map { it.decodeURLPart() }
        if (decoded.any { !safeSegment(it) }) return null
        val identifier = decoded[2]
        val target = when (decoded[1]) {
            "open-trips" -> TravelerPublicTarget.OpenTrip(identifier)
            "spots" -> TravelerPublicTarget.Spot(identifier)
            "quests" -> TravelerPublicTarget.Quest(identifier)
            "u" -> if (identifier.startsWith('@')) return null else TravelerPublicTarget.Profile(identifier)
            "public-itineraries" -> TravelerPublicTarget.Publication(identifier)
            else -> return null
        }
        TravelerPublicLink(decoded[0], target)
    }.getOrNull()

    private fun safeSegment(value: String): Boolean = value.isNotBlank() && value.length <= 256 &&
        value == value.trim() && value !in setOf(".", "..") &&
        value.none { it.isISOControl() || it in "/\\?#" } && !Regex("%[a-fA-F0-9]{2}").containsMatchIn(value)

    private fun canonicalOrigin(input: String): String? = runCatching {
        if (input.isBlank() || input != input.trim() || input.any { it.isISOControl() || it in "\\?#" }) return null
        val parsed = Url(input)
        if (parsed.protocol.name != "https" || parsed.host.isBlank() || parsed.port !in 1..65535 ||
            !Regex("[A-Za-z0-9](?:[A-Za-z0-9.-]*[A-Za-z0-9])?").matches(parsed.host) ||
            !parsed.user.isNullOrEmpty() || !parsed.password.isNullOrEmpty() ||
            parsed.encodedPath !in setOf("", "/") || !parsed.parameters.isEmpty() || parsed.fragment.isNotEmpty()) return null
        "https://${parsed.host.lowercase()}${if (parsed.port == 443) "" else ":${parsed.port}"}"
    }.getOrNull()
}
