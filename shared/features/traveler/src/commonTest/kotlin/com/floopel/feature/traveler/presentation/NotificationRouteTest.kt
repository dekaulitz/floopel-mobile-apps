package com.floopel.feature.traveler.presentation

import com.floopel.feature.traveler.domain.model.NotificationClass
import com.floopel.feature.traveler.domain.model.TravelerNotification
import kotlin.test.*
import kotlin.time.Instant

class NotificationRouteTest {
    private val source = "00000000-0000-4000-8000-000000000051"
    @Test fun discussionOnlyAcceptsTheRegisteredActivityAndTwoCanonicalSourceIds() {
        val now = Instant.parse("2027-01-09T02:00:00Z")
        val message = "00000000-0000-4000-8000-00000000007a"
        val url = "/open-trips/$source/comments/$message"
        val item = TravelerNotification("00000000-0000-4000-8000-000000000042", "trip.comment_received",
            NotificationClass.ACTIVITY, "New message", "", url, now, now, null)
        val route = TravelerRoute(Destination.APPLY, source, "reader", inboxId = item.id, discussionMessageId = message)
        assertEquals(route, item.discussionReader)
        assertEquals(route, item.copy(kind = "trip.comment_replied").discussionReader)
        assertNull(item.copy(classification = NotificationClass.SYSTEM).discussionReader)
        assertNull(item.copy(kind = "follow.open_trip_published").discussionReader)
        assertNull(notificationRoute(url))
        listOf(null, "/trips/$source", "$url/", "$url?redirect=1", "$url#fragment", "https://example.org$url",
            url.replace(message, message.uppercase()), url.replace(message, "%2F"), url.replace(source, ".."),
            url.replace(message, "00000000-0000-0000-0000-000000000000")).forEach {
            assertNull(item.copy(targetUrl = it).discussionReader, it)
        }
    }

    @Test fun legalReaderRequiresTheCurrentRecipientItemAndExactEdition() {
        val now = Instant.parse("2027-01-09T02:00:00Z")
        val item = TravelerNotification("00000000-0000-8000-8000-000000000042", "legal.reconsent_required",
            NotificationClass.SYSTEM, "Privacy", "Review", "/legal/privacy/2.0", now, now, null)
        val preview = TravelerRoute(Destination.NOTIFICATION_DETAIL, item.id, LegalNoticeOrigin, slug = "privacy/2.0")
        assertTrue(preview.matchesNotice(item))
        assertFalse(preview.matchesNotice(item.copy(id = source)))
        assertFalse(preview.matchesNotice(item.copy(targetUrl = "/legal/privacy/2.1")))
        assertEquals(TravelerRoute(Destination.LEGAL, "privacy", LegalNoticeOrigin, inboxId = item.id, slug = "2.0"),
            item.legalReader)
        assertNull(item.copy(classification = NotificationClass.ACTIVITY).legalReader)
        assertNull(item.copy(kind = "system").legalReader)
        listOf(null, "/legal/unknown/2.0", "/legal/terms/2", "/legal/terms/2.0?ref=1",
            "/legal/terms/2.0#x", "/legal/terms/%32.0", "/legal/terms/../2.0", "https://example.invalid/legal/terms/2.0")
            .forEach { assertNull(item.copy(targetUrl = it).legalReader, it) }
    }

    @Test fun lifecycleNoticeUsesItsSourceId() {
        assertEquals(TravelerRoute(Destination.NOTICE, source), notificationRoute("/me/trip-notices/$source"))
        assertEquals(TravelerRoute(Destination.APPLICATION, source), notificationRoute("/trip-applications/$source"))
        assertEquals(TravelerRoute(Destination.TRIP, source), notificationRoute("/trips/$source"))
    }
    @Test fun unknownExternalAndEncodedTargetsRemainUnavailable() {
        listOf(null, "https://example.invalid/trips/$source", "//example.invalid/trips/$source", "/trips/$source?admin=true",
            "/me/trip-notices/$source#roster", "/trips/%2e%2e/$source", "/trips/not-a-uuid", "/me/trip-notices/$source/members").forEach {
            assertNull(notificationRoute(it), it)
        }
    }
    @Test fun onlyTheExactRegisteredStaticModerationTargetIsAccepted() {
        assertEquals(TravelerRoute(Destination.OWNER_MODERATION), notificationRoute("/me/itinerary-moderation"))
        listOf("/me/itinerary-moderation/", "/me/itinerary-moderation-actions", "/me/itinerary-moderation?owner=other",
            "/me/itinerary-moderation#status", "/me/itinerary-%6doderation", "https://fixture.invalid/me/itinerary-moderation").forEach {
            assertNull(notificationRoute(it), it)
        }
    }
}
