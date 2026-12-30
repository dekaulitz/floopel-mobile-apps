package com.floopel.feature.traveler.presentation

import com.floopel.feature.traveler.domain.model.PersonalProfile
import com.floopel.feature.traveler.domain.model.PublicItinerarySnapshot
import com.floopel.feature.traveler.domain.model.TravelerIdentityView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PublicationViewTest {
    private val plan = PublicItinerarySnapshot("owner-plan", "published", "Title", "", null,
        false, "publication", 2, "owner", "Owner", emptyList())
    private val source = TravelerRoute(Destination.PUBLICATION, plan.id)
    private val route = TravelerRoute(Destination.PUBLIC_PLAN, plan.slug, publicationView = PublicationView.VERSION)
    private val owner = PersonalProfile("One", "Owner", "owner", "ID")
    private val state = TravelerState(stack = listOf(source, route), identity = TravelerIdentityView(signedIn = true),
        profile = ReadState(owner), publicPlan = ReadState(plan))

    @Test fun shareLabelRequiresBothOwnerAndPublicResponsesToIdentifyTheSamePublication() {
        val verified = state.copy(stack = listOf(source, route.copy(
            publicationReference = PublicationReference(plan.publicationId, plan.version))))
        assertEquals(2, verified.confirmedShareVersion)
        assertNull(state.confirmedShareVersion)
        assertNull(verified.copy(publicPlan = ReadState(plan.copy(publicationId = "other"))).confirmedShareVersion)
        assertNull(verified.copy(publicPlan = ReadState(plan.copy(version = 3))).confirmedShareVersion)
        assertNull(verified.copy(publicPlan = ReadState(plan, loading = true)).confirmedShareVersion)
        assertNull(verified.copy(publicPlan = ReadState(plan.copy(ownerUsername = "other"))).confirmedShareVersion)
        assertNull(verified.copy(identity = TravelerIdentityView()).confirmedShareVersion)
    }

    @Test fun managementOnlySummarizesItsOwnConfirmedSnapshot() {
        assertEquals(PublicationView.VERSION, state.ownerPublicationView)
        val preview = route.copy(publicationView = PublicationView.READER_PREVIEW)
        assertEquals(PublicationView.READER_PREVIEW, state.copy(stack = listOf(source, preview)).ownerPublicationView)
        assertFalse(state.canRequestPublicReport)
        assertNull(state.copy(stack = listOf(source.copy(id = "other"), route)).ownerPublicationView)
        assertNull(state.copy(stack = listOf(source, route.copy(id = "another"))).ownerPublicationView)
        assertNull(state.copy(stack = listOf(route)).ownerPublicationView)
        assertNull(state.copy(stack = listOf(source, route.copy(publicationView = null))).ownerPublicationView)
        assertNull(state.copy(publicPlan = ReadState(plan, loading = true)).ownerPublicationView)
        assertNull(state.copy(profile = ReadState(owner, failure = ReadFailure(403))).ownerPublicationView)
        assertNull(state.copy(identity = TravelerIdentityView()).ownerPublicationView)
    }

    @Test fun onlyTheOwnersPublicGridReturnsStraightToTheProfile() {
        val grid = TravelerRoute(Destination.PUBLIC_PROFILE, owner.username)
        val detail = TravelerRoute(Destination.PUBLIC_PLAN, plan.slug)
        val reader = state.copy(stack = listOf(grid, detail))
        assertTrue(reader.openedFromOwnPublicProfile)
        assertFalse(reader.canRequestPublicReport)
        assertFalse(reader.copy(stack = listOf(grid.copy(extra = "my-publications"), detail)).openedFromOwnPublicProfile)
        assertFalse(reader.copy(stack = listOf(TravelerRoute(Destination.COMMUNITY), detail)).openedFromOwnPublicProfile)
        assertFalse(reader.copy(stack = listOf(grid.copy(id = "someone"), detail)).openedFromOwnPublicProfile)
        assertFalse(reader.copy(stack = listOf(grid, detail.copy(id = "other"))).openedFromOwnPublicProfile)
        assertFalse(reader.copy(profile = ReadState(owner, failure = ReadFailure(403))).openedFromOwnPublicProfile)
        assertFalse(reader.copy(publicPlan = ReadState(plan, loading = true)).openedFromOwnPublicProfile)
        assertFalse(reader.copy(identity = TravelerIdentityView()).openedFromOwnPublicProfile)
        val visitor = reader.copy(profile = ReadState(owner.copy(username = "visitor")))
        assertFalse(visitor.openedFromOwnPublicProfile)
        assertTrue(visitor.canRequestPublicReport)
    }

    @Test fun anotherReaderNeverInheritsTheOwnerFlowOrLosesReporting() {
        val visitor = state.copy(profile = ReadState(owner.copy(username = "visitor")))
        assertNull(visitor.ownerPublicationView)
        assertTrue(visitor.canRequestPublicReport)
    }
}
