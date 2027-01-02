package com.floopel.traveler

import android.app.Notification
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.traveler.platform.notification.AndroidPushDelivery
import com.floopel.traveler.platform.storage.TravelerLanguage
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Exercises the data-only FCM boundary. No token registration, notification posting or tap dispatch. */
@RunWith(AndroidJUnit4::class)
class TravelerSocialPushTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val binding = "00000000-0000-4000-8000-000000000011"
    private val notice = "00000000-0000-4000-8000-000000000900"
    private val payload = mapOf("device_id" to binding, "notification_id" to notice,
        "title" to "Private title", "body" to "Private sender", "target_url" to "/profiles/ignored")

    private fun assertCopy(data: Map<String, String>, title: String, body: String) {
        val intent = requireNotNull(AndroidPushDelivery.inboxIntent(context, data, data.getValue("device_id")))
        val item = AndroidPushDelivery.buildNotification(context, data, intent)
        try {
            assertEquals(title, item.extras.getCharSequence(Notification.EXTRA_TITLE))
            assertEquals(body, item.extras.getCharSequence(Notification.EXTRA_TEXT))
            assertEquals(setOf("notification_id", "device_id"), intent.extras?.keySet())
            val redacted = requireNotNull(item.publicVersion)
            assertEquals(context.getString(R.string.app_name), redacted.extras.getCharSequence(Notification.EXTRA_TITLE))
            assertNull(redacted.extras.getCharSequence(Notification.EXTRA_TEXT))
            assertNull(redacted.contentIntent)
        } finally {
            item.contentIntent.cancel()
        }
    }

    @Test fun allBackendPushTemplatesUseAppLanguageForEitherServerLocale() {
        val language = TravelerLanguage.current(context)
        InstrumentationRegistry.getArguments().getString("expectedPushLocale")?.let { assertEquals(it, language) }
        val samples = InstrumentationRegistry.getInstrumentation().context.assets.open("fcm-push-v1.json")
            .bufferedReader().use { JSONArray(it.readText()) }
        val kinds = mutableSetOf<String>()
        for (i in 0 until samples.length()) {
            val sample = samples.getJSONObject(i)
            assertTrue(kinds.add(sample.getString("kind")))
            val fields = sample.getJSONObject("data")
            val data = fields.keys().asSequence().associateWith { fields.getString(it) }
            assertEquals("en", data["locale"])
            val primary = data.getValue("title") to data.getValue("body")
            val alternate = data.getValue("alternate_title") to data.getValue("alternate_body")
            val expected = if (language == "id") alternate else primary
            assertCopy(data, expected.first, expected.second)
            val reverse = data + mapOf("locale" to "id", "title" to alternate.first, "body" to alternate.second,
                "alternate_title" to primary.first, "alternate_body" to primary.second)
            assertCopy(reverse, expected.first, expected.second)
        }
        assertEquals(setOf(
            "trip.invitation_received", "trip.member_joined", "trip.member_left",
            "itinerary.moderation_decided", "itinerary.appeal_decided",
            "quest.group_invitation_received", "quest.group_member_joined",
            "quest.group_member_left", "quest.group_member_completed",
            "trip.application_received", "trip.application_approved", "trip.application_rejected",
            "trip.cancelled", "trip.schedule_changed", "trip.member_removed",
            "follow.request_received", "follow.approved", "follow.itinerary_published", "follow.open_trip_published",
            "trip.comment_received", "trip.comment_replied",
        ), kinds)
    }

    @Test fun legacyUnknownAndIncompleteTranslationsPreserveBothPrimaryFields() {
        val other = if (TravelerLanguage.current(context) == "id") "en" else "id"
        val both = payload + mapOf("locale" to other, "alternate_title" to "Alternate", "alternate_body" to "Body")
        for (data in listOf(payload, payload + ("locale" to other), both - "locale", both + ("locale" to "xx"),
            both - "alternate_title", both - "alternate_body", both + ("alternate_title" to "  "),
            both + ("alternate_body" to ""))) {
            assertCopy(data, "Private title", "Private sender")
        }
    }

    @Test fun logoutDifferentViewerAndInvalidIdentifiersRejectDelivery() {
        for (owner in listOf(null, "00000000-0000-4000-8000-000000000012")) {
            assertNull(AndroidPushDelivery.inboxIntent(context, payload, owner))
        }
        for (invalid in listOf("", "not-an-id", "00000000-0000-0000-0000-000000000000", "$notice?target=other")) {
            assertNull(AndroidPushDelivery.inboxIntent(context, payload + ("notification_id" to invalid), binding))
        }
    }

    @Test fun tapCarriesOnlyInboxAndBindingAndPublicVersionIsRedacted() {
        val intent = requireNotNull(AndroidPushDelivery.inboxIntent(context, payload, binding))
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertEquals(AndroidPushDelivery.OpenAction, intent.action)
        assertEquals(setOf("notification_id", "device_id"), intent.extras?.keySet())
        assertEquals(notice, intent.getStringExtra("notification_id"))
        assertEquals(binding, intent.getStringExtra("device_id"))
        val item = AndroidPushDelivery.buildNotification(context, payload, intent)
        try {
            assertEquals(Notification.VISIBILITY_PRIVATE, item.visibility)
            assertEquals("Private title", item.extras.getCharSequence(Notification.EXTRA_TITLE))
            val redacted = requireNotNull(item.publicVersion)
            assertEquals(context.getString(R.string.app_name), redacted.extras.getCharSequence(Notification.EXTRA_TITLE))
            assertNull(redacted.extras.getCharSequence(Notification.EXTRA_TEXT))
            assertNull(redacted.contentIntent)
            assertTrue(item.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
        } finally {
            item.contentIntent.cancel()
        }
    }
}
