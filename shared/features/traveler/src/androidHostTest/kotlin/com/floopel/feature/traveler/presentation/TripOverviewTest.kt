package com.floopel.feature.traveler.presentation

import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerQuestGroupRepository
import com.floopel.feature.traveler.domain.repository.TravelerTripRepository
import com.floopel.feature.traveler.testing.TravelerTripInboxFixture
import kotlinx.coroutines.test.runTest
import kotlin.test.*
import kotlin.time.Instant

class TripOverviewTest {
    @Test fun tripCountExcludesExpiredPendingAndNeverUsesAnIncompleteCursor() = runTest {
        val fixture = TravelerTripInboxFixture()
        val pending = fixture.invitations.last()
        fixture.invitations = listOf(pending, pending.copy(id = "expired", expiresAt = "2000-01-01T00:00:00Z"),
            pending.copy(id = "done", status = "accepted"))
        val ready = assertIs<CatalogResult.Ready<TripInvitationPage>>(fixture.trips.allTripInvitations())
        assertEquals(listOf(pending), ready.value.pendingTrips())
        val repeated = object : TravelerTripRepository by fixture.trips {
            override suspend fun myInvitations(cursor: String?, limit: Int) =
                CatalogResult.Ready(TripInvitationPage(listOf(pending), "same"))
        }
        assertEquals(CatalogResult.InvalidResponse, repeated.allTripInvitations())
    }

    @Test fun organizerCountRejectsAnotherTripAndDoesNotCountApplicantOrWithdrawnRows() = runTest {
        val fixture = TravelerTripInboxFixture()
        val sample = fixture.application.copy(viewer = TripApplicationViewer.ORGANIZER)
        var second = sample.copy(id = "second", status = TripApplicationStatus.WITHDRAWN)
        val trips = object : TravelerTripRepository by fixture.trips {
            override suspend fun tripApplications(tripId: String, cursor: String?) = CatalogResult.Ready(
                if (cursor == null) TripApplicationPage(listOf(sample), "next")
                else TripApplicationPage(listOf(second), null))
        }
        assertEquals(1, trips.applicationCount(sample.tripId))
        second = second.copy(tripId = "different")
        assertNull(trips.applicationCount(sample.tripId))
        second = sample.copy(id = "second", viewer = TripApplicationViewer.APPLICANT)
        assertNull(trips.applicationCount(sample.tripId))
    }

    @Test fun questCountsMustBelongToTheCurrentRecipientAcrossTheEntireInbox() = runTest {
        val fixture = TravelerTripInboxFixture()
        val first = QuestGroupInvitation("a", "g", "q", null, "owner", "other", "pending",
            Instant.parse("2027-01-08T00:00:00Z"), null)
        var second = first.copy(id = "b", status = "declined")
        val groups = object : TravelerQuestGroupRepository by fixture.runtime.questGroups {
            override suspend fun invitations(page: Int, locale: String, groupId: String?) = CatalogResult.Ready(
                QuestGroupBatch(listOf(if (page == 1) first else second), page, 2, 2))
        }
        assertEquals(1, groups.pendingGroups("owner", "id"))
        second = first.copy(id = "b", profileId = "another")
        assertNull(groups.pendingGroups("owner", "id"))
    }
}
