package com.floopel.traveler

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import com.floopel.feature.traveler.testing.TravelerQuestDesignFixture
import com.floopel.feature.traveler.testing.TravelerTripInboxFixture
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Instant

/** These reads exercise the real router and render acknowledgement against synthetic repositories. */
class TravelerInvitationTitleTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val locale = Locale.getDefault()
    @After fun restore() = Locale.setDefault(locale)
    private val q = TravelerQuestDesignFixture()
    private val t = TravelerTripInboxFixture()
    private val base = t.base
    private val stamp = Instant.parse("2026-11-08T00:00:00Z")
    private val groupId = "00000000-0000-4000-8000-000000000081"
    private val invitation = "00000000-0000-4000-8000-000000000080"
    private val group = TravelerNotification(base.inboxId, "quest.group_invitation_received", NotificationClass.ACTIVITY,
        "Undangan kelompok Quest", "Undangan untuk bergabung", "/quest-group-invitations/$invitation",
        stamp, stamp, null, q.card.title)
    private val trip = group.copy(id = "00000000-0000-4000-8000-000000000062",
        kind = "trip.invitation_received", targetUrl = "/trips/${base.tripId}", invitationTitle = t.publicTrip.name,
        invitationTripVisibility = TripVisibility.PUBLIC)
    private val reads = AtomicInteger()
    private val invitations = AtomicInteger()
    @Volatile private var fresh: TravelerNotification? = null

    private fun await(tag: String) = ui.waitUntil(10_000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun back() = ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
    private fun launch(notice: TravelerNotification) {
        Locale.setDefault(Locale.forLanguageTag("id"))
        fresh = notice
        val r = t.runtime
        val notifications = object : TravelerNotificationRepository by r.notifications {
            override suspend fun notifications(page: Int, classification: NotificationClass?, locale: String) =
                CatalogResult.Ready(NotificationPage(listOf(notice),1,20,1,1))
            override suspend fun notification(id: String, locale: String): CatalogResult<TravelerNotification> {
                reads.incrementAndGet()
                return fresh?.let { CatalogResult.Ready(it) } ?: CatalogResult.HttpError(404)
            }
        }
        val groups = object : TravelerQuestGroupRepository by r.questGroups {
            override suspend fun invitation(id: String, locale: String): CatalogResult<QuestGroupInvitation> {
                invitations.incrementAndGet()
                if (id != invitation) return CatalogResult.HttpError(404)
                return CatalogResult.Ready(QuestGroupInvitation(id,groupId,q.card.id,q.card.title,
                    "viewer","sender","pending",stamp,null,questSlug=q.card.slug))
            }
            override suspend fun group(id: String, locale: String) = CatalogResult.Ready(
                QuestGroup(id,q.card.id,q.card.title,"sender",true,2,5,stamp,q.card.slug))
        }
        val offer = t.publicTrip
        t.tripAccess = CatalogResult.Ready(TravelerTrip(offer.id, "route", offer.name, offer.startsOn, offer.endsOn,
            offer.timezone, TripStatus.ACTIVE, TripCallerRole.INVITEE, 0, invitationId = invitation,
            capabilities = TripMemberCapabilities(notice.invitationTripVisibility ?: TripVisibility.PUBLIC,
                null,null,5,5,false,null,false)))
        val runtime = TravelerRuntime(q.identity,r.catalog,r.itineraries,r.distribution,t.trips,notifications,r.account,
            r.legal,r.registration,r.publicContent,r.savedSpots,groups,r.newOperationKey,r.startup)
        ui.setContent { TravelerApp(runtime, {}, language = "id", backHandler = { on, action -> BackHandler(on, action) }) }
        ui.waitUntil(10_000) { ui.onAllNodesWithContentDescription("Notifikasi").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("Notifikasi").performClick()
        await("notification-card-${notice.id}")
        assertEquals(0,reads.get())
        assertEquals(0,invitations.get())
        assertEquals(0,base.ackCalls.get())
    }

    private fun acknowledged(notice: TravelerNotification) {
        ui.waitUntil(10_000) { base.ackCalls.get() == 1 }
        assertEquals(notice.id,base.lastAcknowledged)
        assertTrue(t.invitationDecisions.isEmpty())
        assertEquals(0,q.startCalls.get())
    }

    @Test fun openTripRowGoesToTheMatchingReaderAndReturns() {
        launch(trip)
        ui.onNodeWithTag("notification-card-${trip.id}").performClick()
        await("open-trip-invitation")
        acknowledged(trip)
        assertEquals(1,reads.get())
        assertEquals(1,t.offerReads.get())
        assertEquals(listOf(base.tripId), t.accessReads.toList())
        back()
        await("notification-inbox")
    }

    @Test fun questTitleSkipsPreviewAndReadsOnlyTheMatchingQuest() {
        launch(group)
        ui.onNodeWithTag("notification-title-${group.id}").performClick()
        acknowledged(group)
        ui.onNodeWithText(q.card.title).assertExists()
        assertEquals(listOf(q.card.slug),q.readerCalls.toList())
        assertEquals(1,invitations.get())
        back()
        await("notification-inbox")
    }

    @Test fun groupPreviewDoesNotAcknowledgeUntilQuestIsDisplayed() {
        launch(group)
        ui.onNodeWithTag("notification-card-${group.id}").performTouchInput { click(percentOffset(.06f,.5f)) }
        await("notification-open-invitation")
        assertEquals(0,base.ackCalls.get())
        ui.onNodeWithTag("notification-content-link").performClick()
        acknowledged(group)
        back()
        await("notification-open-invitation")
    }

    @Test fun revokedInvitationHidesTheTitleAndDoesNotOpenOrAcknowledge() {
        launch(group)
        fresh = group.copy(invitationTitle=null, targetUrl=null)
        ui.onNodeWithTag("notification-title-${group.id}").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("notification-title-${group.id}").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithText(q.card.title).assertDoesNotExist()
        assertTrue(q.readerCalls.isEmpty())
        assertEquals(0,invitations.get())
        assertEquals(0,base.ackCalls.get())
    }

    @Test fun privateRecipientUsesOnlyTheAuthorizedReader() {
        val notice = trip.copy(invitationTripVisibility = TripVisibility.PRIVATE)
        launch(notice)
        ui.onNodeWithText("Undangan Trip privat").assertIsDisplayed()
        ui.onNodeWithTag("notification-card-${notice.id}").performClick()
        acknowledged(notice)
        ui.onNodeWithText(t.publicTrip.name).assertIsDisplayed()
        assertEquals(listOf(base.tripId), t.accessReads.toList())
        assertEquals(0, t.offerReads.get())
        assertTrue(t.routeReads.isEmpty())
        back()
        await("notification-inbox")
    }

    @Test fun acceptedQuestNotificationUsesAuthorizedGroupNotInvitation() {
        val accepted = group.copy(targetUrl = "/quest-groups/$groupId")
        launch(accepted)
        ui.onNodeWithTag("notification-title-${accepted.id}").performClick()
        acknowledged(accepted)
        assertEquals(0, invitations.get())
        assertEquals(listOf(q.card.slug), q.readerCalls.toList())
        back()
        await("notification-inbox")
    }

    @Test fun backWhileTripAccessIsPendingNeverOpensOrAcknowledgesTheLateReader() {
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        t.beforeAccess = { release.await() }
        try {
            launch(trip)
            ui.onNodeWithTag("notification-card-${trip.id}").performClick()
            ui.waitUntil(8_000) { t.accessReads.isNotEmpty() }
            ui.onNodeWithTag("notification-card-${trip.id}").performClick()
            back()
            await("home-content")
        } finally { release.complete(Unit) }
        ui.waitForIdle()
        ui.onNodeWithTag("home-content").assertExists()
        assertEquals(1, reads.get())
        assertEquals(0, t.offerReads.get())
        assertEquals(0, base.ackCalls.get())
    }

    @Test fun changedVisibilityCannotOpenThePublicReader() {
        launch(trip)
        fresh = trip.copy(invitationTripVisibility=TripVisibility.PRIVATE)
        ui.onNodeWithTag("notification-card-${trip.id}").performClick()
        ui.waitUntil(8_000) { reads.get() > 0 }
        ui.waitForIdle()
        assertEquals(0,t.offerReads.get())
        assertTrue(t.accessReads.isEmpty())
        assertEquals(0,base.ackCalls.get())
    }
}
