package com.floopel.feature.traveler.presentation

import androidx.lifecycle.ViewModelStore
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.search.*
import com.floopel.feature.traveler.testing.TravelerHomeSearchFixture
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class HomeSearchViewModelTest {
    private val ui = StandardTestDispatcher()
    private val owners = mutableListOf<ViewModelStore>()
    @BeforeTest fun before() { Dispatchers.setMain(ui) }
    @AfterTest fun after() { owners.forEach(ViewModelStore::clear); Dispatchers.resetMain() }
    private fun model(f: TravelerHomeSearchFixture) = HomeSearchViewModel(f.catalog, f.runtime.identity, ui).also {
        owners += ViewModelStore().apply { put("search", it) }
        it.attach("id")
    }

    @Test fun shortQueryMakesNoRequestAndSubmitTrimsKeyword() = runTest {
        val f = TravelerHomeSearchFixture(); val m = model(f); runCurrent()
        m.query(" a "); advanceUntilIdle(); assertTrue(f.requests.isEmpty()); assertFalse(m.state.value.results.loading)
        m.query(" museum "); assertTrue(m.state.value.results.loading); m.submit(); advanceUntilIdle()
        assertEquals("museum", f.requests.single().query); assertEquals(3, m.state.value.results.value!!.size)
        assertEquals(0, f.marketplaceReads.get())
    }

    @Test fun supplementaryCharactersCountAsOneScalarAndNeverTriggerAShortRequest() = runTest {
        val f = TravelerHomeSearchFixture(); val m = model(f); runCurrent()
        m.query("\uD83D\uDE00a"); m.submit(); advanceUntilIdle()
        assertTrue(f.requests.isEmpty()); assertFalse(m.state.value.results.loading)
        assertEquals(2, searchKeywordLength(" \uD83D\uDE00a "))
        m.query("\uD83D\uDE00ab"); advanceUntilIdle()
        assertEquals("\uD83D\uDE00ab", f.requests.single().query)
    }

    @Test fun everyTypeAppliesSameKeywordAndExplicitAreaAtTheServerAndClearRemovesScope() = runTest {
        val f = TravelerHomeSearchFixture(); val m = model(f); runCurrent()
        m.selectArea(f.area); m.query("museum"); advanceUntilIdle()
        for (type in HomeSearchType.entries) {
            m.type(type); advanceUntilIdle()
            assertEquals(TravelerHomeSearchFixture.Request("museum", "id", type.kind, f.area.id), f.requests.last())
            assertEquals("museum", m.state.value.query); assertEquals(f.area, m.state.value.area)
        }
        m.clearArea(); advanceUntilIdle(); assertNull(f.requests.last().area)
        assertEquals(0, f.marketplaceReads.get())
    }

    @Test fun noMatchErrorAndRetryAreDistinctAndCannotDisplayPriorQueryResults() = runTest {
        val f = TravelerHomeSearchFixture(); val m = model(f); runCurrent()
        m.query("museum"); advanceUntilIdle(); assertNotNull(m.state.value.results.value)
        f.empty = true; m.query("nomatch"); assertNull(m.state.value.results.value); advanceUntilIdle()
        assertEquals(emptyList(), m.state.value.results.value); assertNull(m.state.value.results.failure)
        f.fails = true; m.query("failure"); advanceUntilIdle()
        assertNotNull(m.state.value.results.failure); assertNull(m.state.value.results.value)
        f.fails = false; f.empty = false; m.retry(); advanceUntilIdle()
        assertEquals("failure", f.requests.last().query); assertNotNull(m.state.value.results.value)
    }

    @Test fun lateCancelledQueryOrTypeCannotReplaceTheCurrentResult() = runTest {
        val f = TravelerHomeSearchFixture(); val gate = CompletableDeferred<Unit>()
        f.beforeSearch = { if (it == "older") withContext(NonCancellable) { gate.await() } }
        val m = model(f); runCurrent(); m.query("older"); advanceTimeBy(301); runCurrent()
        m.query("newer"); m.type(HomeSearchType.COLLECTION); advanceTimeBy(301); runCurrent()
        gate.complete(Unit); advanceUntilIdle()
        assertEquals("Koleksi hasil newer", m.state.value.results.value!!.single().title)
        assertEquals(HomeSearchType.COLLECTION, m.state.value.type)
    }

    @Test fun oldResponseCannotAppearWhileNewKeywordIsStillDebouncing() = runTest {
        val f = TravelerHomeSearchFixture(); val old = CompletableDeferred<Unit>()
        f.beforeSearch = { if (it == "Borobudur") withContext(NonCancellable) { old.await() } }
        val m = model(f); runCurrent()
        m.query("Borobudur"); advanceTimeBy(301); runCurrent()
        assertEquals("Borobudur", f.requests.last().query)
        m.query("Magelang"); old.complete(Unit); runCurrent()
        assertEquals("Magelang", m.state.value.query)
        assertTrue(m.state.value.results.loading)
        assertNull(m.state.value.results.value) // New transport has not started yet.
        assertEquals("Borobudur", f.requests.last().query)
        advanceTimeBy(301); runCurrent()
        assertEquals("Magelang", f.requests.last().query)
        assertTrue(m.state.value.results.value!!.all { it.title.endsWith("Magelang") })
    }

    @Test fun readerBackRetainsQueryTypeAreaAndResultsWithoutAnotherRead() = runTest {
        val f = TravelerHomeSearchFixture(); val m = model(f); runCurrent()
        m.query("museum"); m.type(HomeSearchType.SPOT); m.selectArea(f.area); advanceUntilIdle()
        val expected = m.state.value; val count = f.requests.size
        m.detach(); m.attach("id"); advanceUntilIdle()
        assertEquals(expected, m.state.value); assertEquals(count, f.requests.size)
        assertEquals(0, f.marketplaceReads.get())
    }

    @Test fun openingSearchAgainClearsTheSavedInputAndUsesTheLaunchType() = runTest {
        val f = TravelerHomeSearchFixture()
        val m = model(f)
        runCurrent()
        m.detach()
        m.attach("id", "spots", HomeSearchType.SPOT)
        m.type(HomeSearchType.COLLECTION)
        m.selectArea(f.area)
        m.query("museum")
        advanceUntilIdle()
        assertNotNull(m.state.value.results.value)
        m.detach()

        m.attach("id")
        m.detach()
        m.resetForLaunch("spots", HomeSearchType.SPOT)
        m.attach("id", "spots", HomeSearchType.SPOT)
        val requests = f.requests.size
        advanceUntilIdle()
        assertEquals(HomeSearchState(type = HomeSearchType.SPOT), m.state.value)
        assertEquals(requests, f.requests.size)
    }

    @Test fun areaPickerUsesLocationOnlyAndLatePickerResultsCannotChangeSelection() = runTest {
        val f = TravelerHomeSearchFixture(); val m = model(f); runCurrent()
        m.openArea(); advanceUntilIdle(); assertEquals(listOf(f.area), m.state.value.areaResults.value)
        m.areaQuery("ma"); advanceUntilIdle(); assertTrue(f.requests.isEmpty())
        m.areaQuery("magelang"); advanceUntilIdle()
        assertEquals(CatalogKind.LOCATION, f.requests.last().kind); assertNull(f.requests.last().area)
        m.selectArea(f.area); assertFalse(m.state.value.areaPickerOpen)
        assertEquals(f.area, m.state.value.area)
    }

    @Test fun actorChangeClearsMemoryAndSuppressesPendingResults() = runTest {
        val f = TravelerHomeSearchFixture(); val gate = CompletableDeferred<Unit>()
        val m = model(f); runCurrent(); f.beforeSearch = { withContext(NonCancellable) { gate.await() } }
        m.query("private-search"); advanceTimeBy(301); runCurrent()
        f.base.identityState.value = f.base.identityState.value.copy(generation = 2); runCurrent()
        gate.complete(Unit); advanceUntilIdle()
        assertEquals(HomeSearchState(), m.state.value)
    }

    @Test fun dedicatedRouteBackReturnsHomeWithoutSelectingExplorerOrMarketplace() = runTest {
        val f = TravelerHomeSearchFixture(); val m = TravelerViewModel(f.runtime, worker = ui)
        owners += ViewModelStore().apply { put("navigation", m) }; advanceUntilIdle()
        val homeDeviceLocation = m.state.value.deviceLocation
        m.open(TravelerRoute(Destination.SEARCH)); advanceUntilIdle()
        assertEquals(Destination.HOME, m.state.value.tab)
        assertEquals(listOf(Destination.HOME, Destination.SEARCH), m.state.value.stack.map { it.destination })
        assertEquals(0, f.marketplaceReads.get())
        m.openEntry(f.base.spot); advanceUntilIdle()
        val detailReads = f.marketplaceReads.get() // Existing Spot reader may show its own Open Trip rail.
        m.back(); advanceUntilIdle()
        assertEquals(detailReads, f.marketplaceReads.get())
        assertEquals(Destination.SEARCH, m.state.value.route.destination)
        m.back(); advanceUntilIdle(); assertEquals(Destination.HOME, m.state.value.route.destination)
        assertEquals(homeDeviceLocation, m.state.value.deviceLocation)
        assertEquals(detailReads, f.marketplaceReads.get())
    }
}
