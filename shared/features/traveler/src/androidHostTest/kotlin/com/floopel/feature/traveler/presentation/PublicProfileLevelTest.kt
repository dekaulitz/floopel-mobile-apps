package com.floopel.feature.traveler.presentation

import com.floopel.feature.traveler.domain.model.PublicGalleryPage
import com.floopel.feature.traveler.domain.model.PublicItinerarySummary
import com.floopel.feature.traveler.domain.model.PublicProfileProgress
import com.floopel.feature.traveler.domain.model.TravelerPublicProfile
import com.floopel.feature.traveler.presentation.catalog.PublicProfileLevel
import com.floopel.feature.traveler.presentation.catalog.publicProfileCover
import com.floopel.feature.traveler.presentation.catalog.publicProfileLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PublicProfileLevelTest {
    private val profile = TravelerPublicProfile("ayu", "Ayu", null, null, null, null, null, null, null)
    private val progress = PublicProfileProgress(2, "  Explorer  ", 100)
    private val state = TravelerState(
        stack = listOf(TravelerRoute(Destination.PUBLIC_PROFILE, profile.username)),
        publicProfile = ReadState(profile),
        publicProgress = ReadState(progress),
    )

    @Test fun aVisitorSeesOnlyThePublishedNumberAndOptionalName() {
        assertEquals(PublicProfileLevel(2, "Explorer"), state.publicProfileLevel())
        val numberOnly = state.copy(publicProgress = ReadState(progress.copy(levelName = "  ")))
        assertEquals(PublicProfileLevel(2, null), numberOnly.publicProfileLevel())
        assertNull(state.copy(publicProgress = ReadState(progress.copy(level = 0))).publicProfileLevel())
    }

    @Test fun aMissingPrivateOrStaleProfileCannotShowTheLastLevel() {
        assertNull(state.copy(publicProfile = ReadState()).publicProfileLevel())
        assertNull(state.copy(publicProfile = ReadState(profile, failure = ReadFailure(403))).publicProfileLevel())
        assertNull(state.copy(publicProfile = ReadState(profile, loading = true)).publicProfileLevel())
        assertNull(state.copy(stack = listOf(TravelerRoute(Destination.PUBLIC_PROFILE, "bayu"))).publicProfileLevel())
        assertNull(state.copy(stack = listOf(TravelerRoute(Destination.PROFILE))).publicProfileLevel())
    }

    @Test fun aMissingRefreshingOrDeniedProgressReadNeverUsesCachedValues() {
        assertNull(state.copy(publicProgress = ReadState()).publicProfileLevel())
        assertNull(state.copy(publicProgress = ReadState(progress, loading = true)).publicProfileLevel())
        assertNull(state.copy(publicProgress = ReadState(progress, failure = ReadFailure(404))).publicProfileLevel())
    }

    @Test fun coverOnlyUsesPublishedImagesFromTheCurrentPublicIdentity() {
        val plan = PublicItinerarySummary("id", "slug", "Title", "", "cover", "publication", 1, 2, "ayu")
        val unrelated = plan.copy(ownerUsername = "bayu", coverUrl = "other")
        fun plans(vararg items: PublicItinerarySummary) = ReadState(PublicGalleryPage(items.toList(), 1, items.size, 1))
        val ready = state.copy(profilePlans = plans(unrelated, plan))
        assertEquals("cover", ready.publicProfileCover())
        val preview = plan.copy(coverUrl = "  ", previewUrls = listOf("", "preview"))
        assertEquals("preview", state.copy(profilePlans = plans(preview)).publicProfileCover())
        assertNull(state.publicProfileCover())
        assertNull(state.copy(profilePlans = plans(unrelated)).publicProfileCover())
        assertNull(ready.copy(profilePlans = ready.profilePlans.copy(failure = ReadFailure(403))).publicProfileCover())
        assertNull(ready.copy(publicProfile = ReadState(profile, failure = ReadFailure(403))).publicProfileCover())
        assertEquals("cover", ready.copy(profilePlans = ready.profilePlans.copy(loading = true)).publicProfileCover())
    }
}
