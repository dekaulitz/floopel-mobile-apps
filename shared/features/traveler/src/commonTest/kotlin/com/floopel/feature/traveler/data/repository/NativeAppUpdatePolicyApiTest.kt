package com.floopel.feature.traveler.data.repository

import com.floopel.feature.traveler.core.network.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.coroutines.test.runTest
import kotlin.test.*

/** Draft contract fixtures only: no deployment minimum is inferred from these numbers. */
class NativeAppUpdatePolicyApiTest {
    private val target = AndroidAppUpdateTarget("com.example.traveler", "dev", "internal", 41, "2.3.9")
    private class Store : AppUpdatePolicyCache {
        var body: String? = null
        var fail = false
        override fun read() = body
        override fun write(record: String) { if (fail) error("Synthetic storage failure"); body = record }
    }
    private fun body(required: Boolean = true) = """{"data":{"target":{"platform":"android","application_id":"com.example.traveler","environment":"dev","channel":"internal"},"installed":{"version_code":41,"version_name":"2.3.9"},"configured":true,"policy":{"revision":"fixture-r1","minimum_supported":{"version_code":${if (required) 42 else 41},"version_name":"informational"},"update_url":"https://play.google.com/store/apps/details?id=com.example.traveler"},"update_required":$required,"reason":"${if (required) "below_minimum" else "minimum_met"}","evaluated_at":"2026-11-15T00:00:00Z","expires_at":"2026-11-15T00:05:00Z","cache_ttl_seconds":300},"meta":{"request_id":"fixture-request","timestamp":1794700800000,"code":"OK"}}"""
    @Test fun optionalVersionLabelsNeverDecideWhetherAnUpdateIsRequired() {
        val store = Store()
        val rest = FloopelRestClient("https://fixture.invalid", HttpClient(MockEngine { error("Cache only") }))
        try {
            val api = NativeAppUpdatePolicyApi(rest, target, store)
            store.body = body().replace("informational", "2.4.0")
            assertEquals(UpdateVersionNames("2.3.9", "2.4.0"), api.cached?.versions)
            for (label in listOf("null", "{}", "17", "\"2.3.9\"", "\"bad label\"")) {
                store.body = body().replace("\"informational\"", label)
                assertTrue(api.cached?.required == true)
                assertNull(api.cached?.versions)
            }
            store.body = body(false).replace("informational", "2.4.0")
            assertTrue(api.cached?.required == false)
            assertNull(api.cached?.versions)
        } finally { rest.close() }
    }

    @Test fun publicPolicyBindsEverySelectorAndCachedVerdictToTheInstalledBinary() = runTest {
        val store = Store()
        val rest = FloopelRestClient("https://fixture.invalid", HttpClient(MockEngine { request ->
            assertEquals("/api/mobile/v1/app-update-policy/android", request.url.encodedPath)
            assertEquals("com.example.traveler", request.url.parameters["application_id"])
            assertEquals("dev", request.url.parameters["environment"])
            assertEquals("internal", request.url.parameters["channel"])
            assertEquals("41", request.url.parameters["version_code"])
            assertNull(request.headers[HttpHeaders.Authorization])
            respond(body())
        }))
        try {
            val api = NativeAppUpdatePolicyApi(rest, target, store)
            assertTrue(assertIs<AppUpdateEvaluation.Configured>(assertIs<CatalogResult.Ready<AppUpdateEvaluation>>(api.check()).value).required)
            assertTrue(api.cached?.required == true)
            assertNull(NativeAppUpdatePolicyApi(rest, target.copy(versionCode = 42), store).cached)
            assertNull(NativeAppUpdatePolicyApi(rest, target.copy(environment = "production"), store).cached)
            assertNull(NativeAppUpdatePolicyApi(rest, target.copy(applicationId = "com.example.other"), store).cached)
        } finally { rest.close() }
    }
    @Test fun malformedVerdictsWrongTargetsAndUnsafeStoreUrlsCannotReplaceKnownRequired() = runTest {
        val store = Store().also { it.body = body() }
        var response = body()
        val rest = FloopelRestClient("https://fixture.invalid", HttpClient(MockEngine { respond(response) }))
        try {
            val api = NativeAppUpdatePolicyApi(rest, target, store)
            for (invalid in listOf(body().replace("\"update_required\":true", "\"update_required\":false"),
                body().replace("\"dev\"", "\"production\""), body().replace("\"version_code\":41", "\"version_code\":\"41\""),
                body().replace("https://play.google.com", "http://play.google.com"), body().replace("00:05:00Z", "00:06:00Z"))) {
                response = invalid; assertEquals(CatalogResult.InvalidResponse, api.check()); assertTrue(api.cached?.required == true)
            }
        } finally { rest.close() }
    }
    @Test fun unavailableIsNeitherSupportedNorGlobalMaintenanceWithoutTheSystemMarker() = runTest {
        val availability = SystemAvailability()
        val rest = FloopelRestClient("https://fixture.invalid", HttpClient(MockEngine {
            respond("""{"status":503,"code":"APP_UPDATE_POLICY_UNAVAILABLE"}""", HttpStatusCode.ServiceUnavailable,
                headersOf(HttpHeaders.ContentType, "application/problem+json"))
        }), availability = availability)
        try {
            val result = NativeAppUpdatePolicyApi(rest, target, null).check()
            assertEquals(CatalogResult.HttpError(503, code = "APP_UPDATE_POLICY_UNAVAILABLE"), result)
            assertNull(availability.maintenance.value)
        } finally { rest.close() }
    }
    @Test fun cacheWriteFailureNeverDiscardsAnAuthoritativeRequiredVerdict() = runTest {
        val rest = FloopelRestClient("https://fixture.invalid", HttpClient(MockEngine { respond(body()) }))
        try {
            val result = NativeAppUpdatePolicyApi(rest, target, Store().also { it.fail = true }).check()
            assertTrue(assertIs<AppUpdateEvaluation.Configured>(assertIs<CatalogResult.Ready<AppUpdateEvaluation>>(result).value).required)
        } finally { rest.close() }
    }
}
