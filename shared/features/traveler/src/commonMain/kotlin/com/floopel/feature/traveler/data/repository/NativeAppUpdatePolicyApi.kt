package com.floopel.feature.traveler.data.repository

import com.floopel.feature.traveler.core.network.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import io.ktor.http.Url
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*
import kotlin.time.Instant

/** Consumer of the reviewed proposal. It is wired only when the native host supplies a target. */
internal class NativeAppUpdatePolicyApi(private val rest: FloopelRestClient, private val target: AndroidAppUpdateTarget,
    private val cache: AppUpdatePolicyCache?) : TravelerAppUpdateRepository {
    override val cached: AppUpdateEvaluation.Configured? get() = runCatching {
        cache?.read()?.let { decode(it) as? AppUpdateEvaluation.Configured }
    }.getOrNull()

    override suspend fun check(): CatalogResult<AppUpdateEvaluation> {
        val path = "/api/mobile/v1/app-update-policy/android?application_id=${target.applicationId.encodeURLParameter()}" +
            "&environment=${target.environment.encodeURLParameter()}&channel=${target.channel.encodeURLParameter()}" +
            "&version_code=${target.versionCode}&version_name=${target.versionName.encodeURLParameter()}"
        return when (val result = rest.execute(RestMethod.GET, path, headers = mapOf("Cache-Control" to "no-cache"))) {
            is ApiOutcome.Success -> try {
                require(result.status == 200)
                val verdict = decode(result.responseBody)
                if (verdict is AppUpdateEvaluation.Configured) {
                    try { cache?.write(result.responseBody) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { /* A persistence failure cannot erase a valid server verdict. */ }
                }
                CatalogResult.Ready(verdict)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { CatalogResult.InvalidResponse }
            is ApiOutcome.HttpFailure -> CatalogResult.HttpError(result.status, result.retryAfterSeconds)
            is ApiOutcome.Unavailable -> CatalogResult.HttpError(503, result.retryAfterSeconds, "APP_UPDATE_POLICY_UNAVAILABLE")
            ApiOutcome.NetworkFailure -> CatalogResult.NetworkError
        }
    }

    private fun decode(body: String): AppUpdateEvaluation {
        require(body.length <= 16_384)
        val envelope = Json.parseToJsonElement(body).jsonObject
        val data = envelope.getValue("data").jsonObject
        val meta = envelope.getValue("meta").jsonObject
        require(meta.keys == setOf("request_id", "timestamp", "code") && meta.text("code") == "OK")
        require(meta.text("request_id").matches(Regex("[A-Za-z0-9._:-]{1,128}")))
        meta.number("timestamp")
        val wireTarget = data.getValue("target").jsonObject
        require(wireTarget.text("platform") == "android" && wireTarget.text("application_id") == target.applicationId &&
            wireTarget.text("environment") == target.environment && wireTarget.text("channel") == target.channel)
        val installed = data.getValue("installed").jsonObject
        require(installed.number("version_code") == target.versionCode && installed.text("version_name") == target.versionName)
        val ttl = data.number("cache_ttl_seconds")
        require(ttl in 0..86_400)
        val evaluated = Instant.parse(data.text("evaluated_at"))
        val expires = Instant.parse(data.text("expires_at"))
        require(expires.toEpochMilliseconds() - evaluated.toEpochMilliseconds() == ttl * 1000)
        if (!data.flag("configured")) {
            require(data["policy"] is JsonNull && data["update_required"] is JsonNull && data.text("reason") == "policy_unconfigured" && ttl == 0L)
            return AppUpdateEvaluation.Unconfigured
        }
        val policy = data.getValue("policy").jsonObject
        val minimumSupported = policy.getValue("minimum_supported").jsonObject
        val minimum = minimumSupported.number("version_code")
        require(minimum in 1..2_100_000_000L)
        val required = data.flag("update_required")
        require(required == (target.versionCode < minimum))
        require(data.text("reason") == if (required) "below_minimum" else "minimum_met")
        val revision = policy.text("revision").also { require(it.isNotBlank() && it.length <= 128) }
        val url = policy.text("update_url").also { raw ->
            require(raw.length <= 2048 && raw.none { it.isWhitespace() || it.code < 32 })
            val uri = Url(raw)
            require(uri.protocol.name == "https" && uri.host.isNotBlank() && uri.user == null && uri.password == null && '#' !in raw)
        }
        // Optional labels must never invalidate an otherwise authoritative update decision.
        val name = (minimumSupported["version_name"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val versions = if (required && name != null && name != target.versionName &&
            versionLabel.matches(name) && versionLabel.matches(target.versionName))
            UpdateVersionNames(target.versionName, name) else null
        return AppUpdateEvaluation.Configured(required, revision, url, versions)
    }
    private val versionLabel = Regex("[0-9][0-9A-Za-z.+_-]{0,31}")
    private fun JsonObject.text(key: String): String = getValue(key).jsonPrimitive.also { require(it.isString) }.content
    private fun JsonObject.number(key: String): Long = getValue(key).jsonPrimitive.also { require(!it.isString) }.long
    private fun JsonObject.flag(key: String): Boolean = getValue(key).jsonPrimitive.also { require(!it.isString) }.boolean
}
