package com.floopel.feature.traveler.presentation

import androidx.lifecycle.ViewModelStore
import com.floopel.feature.traveler.domain.model.CatalogKind
import com.floopel.feature.traveler.domain.model.TravelerIdentityView
import com.floopel.feature.traveler.links.TravelerPublicLink
import com.floopel.feature.traveler.links.TravelerPublicTarget
import com.floopel.feature.traveler.testing.TravelerFigmaFixture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import kotlin.test.*

/** Public links read the target after restoration and preserve authoritative IDs for later actions. */
@OptIn(ExperimentalCoroutinesApi::class)
class TravelerPublicLinkStateTest {
    private val dispatcher = StandardTestDispatcher()
    private val owners = mutableListOf<ViewModelStore>()
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun close() { owners.forEach(ViewModelStore::clear); Dispatchers.resetMain() }
    private fun model(f: TravelerFigmaFixture) = TravelerViewModel(f.runtime, worker = dispatcher).also {
        owners += ViewModelStore().apply { put("test", it) }
    }
    private fun link(target: TravelerPublicTarget) = TravelerPublicLink("id", target)

    @Test fun publicReadCannotBypassSessionRestorationOrLogin() = runTest {
        val f = TravelerFigmaFixture()
        f.base.identityState.value = TravelerIdentityView(generation = 1)
        val m = model(f)
        val request = link(TravelerPublicTarget.OpenTrip(f.base.tripId))
        assertFalse(m.openPublicLink(request))
        advanceUntilIdle()
        assertEquals(Destination.LOGIN, m.state.value.route.destination)
        assertFalse(m.openPublicLink(request))
        f.base.identityState.value = TravelerIdentityView(signedIn = true, generation = 2)
        advanceUntilIdle()
        assertTrue(m.openPublicLink(request)); advanceUntilIdle()
        assertEquals(Destination.APPLY, m.state.value.route.destination)
        assertNotNull(m.state.value.openTrip.value)
        assertEquals(0, f.base.tripCreateCalls.get())
        assertEquals(0, f.base.workingPlanCalls.get())
        assertEquals(0, f.base.ackCalls.get())
    }

    @Test fun spotSlugResolvesToTheCanonicalIdWithoutAddingASecondHistoryEntry() = runTest {
        val f = TravelerFigmaFixture(); val m = model(f); advanceUntilIdle()
        assertTrue(m.openPublicLink(link(TravelerPublicTarget.Spot(f.spot.slug)))); advanceUntilIdle()
        assertEquals(f.spot.id, m.state.value.route.id)
        assertEquals(f.spot.slug, m.state.value.route.slug)
        assertEquals(CatalogKind.SPOT.name, m.state.value.route.extra)
        assertTrue(f.reads.contains("articles:${f.spot.id}"))
        val count = m.state.value.stack.size
        assertTrue(m.openPublicLink(link(TravelerPublicTarget.Spot(f.spot.slug)))); advanceUntilIdle()
        assertEquals(count, m.state.value.stack.size)
        m.back(); advanceUntilIdle()
        assertEquals(Destination.HOME, m.state.value.route.destination)
    }

    @Test fun questSlugResolvesToItsIdAndDoesNotStartGameplay() = runTest {
        val f = TravelerFigmaFixture(); val m = model(f); advanceUntilIdle()
        assertTrue(m.openPublicLink(link(TravelerPublicTarget.Quest("quest-simulasi")))); advanceUntilIdle()
        assertEquals("quest", m.state.value.route.id)
        assertEquals("quest-simulasi", m.state.value.route.slug)
        assertNull(f.base.identityState.value.running)
        assertNull(f.base.identityState.value.ownerStatus)
    }

    @Test fun aNewPublicTargetChangesOnlyTheReaderAndLogoutStillClearsIt() = runTest {
        val f = TravelerFigmaFixture(); val m = model(f); advanceUntilIdle()
        assertTrue(m.openPublicLink(link(TravelerPublicTarget.Profile(f.profile.username)))); advanceUntilIdle()
        assertEquals(Destination.PUBLIC_PROFILE, m.state.value.route.destination)
        assertTrue(m.openPublicLink(link(TravelerPublicTarget.Publication(f.base.publicPlan.slug)))); advanceUntilIdle()
        assertEquals(Destination.PUBLIC_PLAN, m.state.value.route.destination)
        assertEquals(0, f.base.cloneCalls.get())
        f.base.identityState.value = TravelerIdentityView(generation = 2); advanceUntilIdle()
        assertEquals(Destination.LOGIN, m.state.value.route.destination)
        assertFalse(m.openPublicLink(link(TravelerPublicTarget.Spot(f.spot.slug))))
    }
}
