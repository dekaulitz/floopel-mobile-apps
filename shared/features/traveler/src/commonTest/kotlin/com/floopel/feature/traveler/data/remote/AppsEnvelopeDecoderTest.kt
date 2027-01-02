package com.floopel.feature.traveler.data.remote

import com.floopel.feature.traveler.data.dto.AppsMetaDto
import com.floopel.feature.traveler.domain.model.CatalogFieldIssue
import com.floopel.feature.traveler.testing.problemFixture
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.*

class AppsEnvelopeDecoderTest {
    @Test fun successRequiresDataAndObjectMetaWithoutLegacyError() {
        for (body in listOf("""{"data":null,"meta":{}}""", """{"data":[],"meta":{"code":"OK"}}""")) {
            assertTrue(Json.parseToJsonElement(body).jsonObject.isAppsSuccessEnvelope())
        }
        for (body in listOf("{}", """{"data":[]}""", """{"data":[],"meta":null}""",
            """{"data":[],"meta":[],"error":null}""", """{"data":[],"meta":{},"error":null}""")) {
            assertFalse(Json.parseToJsonElement(body).jsonObject.isAppsSuccessEnvelope())
        }
    }

    @Test fun requestCorrelationIdsAreBoundedSafeAsciiAndResourceIdsRemainUuids() {
        for (id in listOf("mobile-request:1", "A_b.c:0-9", "a".repeat(128))) {
            AppsMetaDto(id, 0, "OK").requireCanonical()
            val body = problemFixture(409, "CONFLICT").replace("mobile-request:1", id)
            assertEquals("CONFLICT", canonicalAppsFailureCode(body, 409))
            assertFalse(validAppsId(id))
        }
        assertTrue(validAppsId("11111111-1111-4111-8111-111111111111"))
        for (id in listOf("", "has space", "slash/id", "a".repeat(129), "newline\n", "non-ascii-é")) {
            assertFailsWith<IllegalArgumentException> { AppsMetaDto(id, 0, "OK").requireCanonical() }
            assertNull(canonicalAppsFailureCode(problemFixture(409, "CONFLICT").replace("mobile-request:1", id), 409))
        }
    }

    @Test fun problemsBindCodesToTheActualHttpStatusAndOnlyTypedFieldPairsEscapeData() {
        val body = problemFixture(409, "CONFLICT", """[{"field":"profile_discoverable","code":"active_public_trip","message":"Private occurrence text"},{"message":"General occurrence text"}]""")
        assertEquals("CONFLICT", canonicalAppsFailureCode(body, 409))
        assertEquals(listOf(CatalogFieldIssue("profile_discoverable", "active_public_trip")), canonicalAppsFailureIssues(body, 409))
        assertNull(canonicalAppsFailureCode(body, 422))
        assertTrue(canonicalAppsFailureIssues(body, 422).isEmpty())
        assertEquals("FUTURE_RULE", canonicalAppsFailureCode(problemFixture(422, "FUTURE_RULE"), 422))
        assertEquals("CONFLICT", canonicalAppsFailureCode(body.replace("Conflict", "Localized human title"), 409))
    }

    @Test fun malformedProxyAndLegacyBodiesCannotSupplyBusinessCodes() {
        val valid = problemFixture(422, "VALIDATION")
        val bodies = listOf(null, "<html>VALIDATION</html>", "{}",
            """{"meta":{"code":"VALIDATION"},"error":{"message":"Failed"},"data":null}""",
            valid.replace("\"status\":422", "\"status\":\"422\""),
            valid.replace("\"VALIDATION\"", "\"validation\""),
            valid.replace("\"about:blank\"", "false"),
            valid.replace("\"title\":\"Unprocessable Entity\"", "\"title\":null"),
            valid.dropLast(1) + ",\"timestamp\":-1}",
            valid.dropLast(1) + ",\"error\":null}",
            problemFixture(422, "VALIDATION", "null"),
            problemFixture(422, "VALIDATION", "{}"),
            problemFixture(422, "VALIDATION", """[{"field":false,"code":"invalid","message":"Ignored"}]"""),
            problemFixture(422, "VALIDATION", """[{"field":"name","code":"invalid"}]"""),
        )
        for (body in bodies) {
            assertNull(canonicalAppsFailureCode(body, 422), body)
            assertTrue(canonicalAppsFailureIssues(body, 422).isEmpty())
        }
    }
}
