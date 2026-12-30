package com.floopel.feature.traveler.presentation

import androidx.lifecycle.ViewModelStore
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.testing.TravelerNavigationFixture
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class TravelerCatalogSearchBackTest {
    private val ui = StandardTestDispatcher()
    private val owners = mutableListOf<ViewModelStore>()
    @BeforeTest fun before() { Dispatchers.setMain(ui) }
    @AfterTest fun after() { owners.forEach(ViewModelStore::clear); Dispatchers.resetMain() }
    private fun model(f: TravelerNavigationFixture) = TravelerViewModel(f.runtime, worker = ui).also {
        owners += ViewModelStore().apply { put("vm", it) }
    }
    private fun archive(id: String = "") = TravelerRoute(Destination.CATALOG, id, CatalogKind.SPOT.name, locationContextId = id)

    @Test fun explorerGlobalAndScopedArchiveRestoreTheirQueryAndExactContextAfterReaderBack() = runTest {
        for (source in listOf(TravelerRoute(Destination.EXPLORER), archive(), archive("location-a"))) {
            val f = TravelerNavigationFixture(); val m = model(f); advanceUntilIdle(); m.open(source); advanceUntilIdle()
            m.query("museum"); advanceUntilIdle(); m.openEntry(m.state.value.catalog.value!!.items.single()); advanceUntilIdle()
            m.back(); advanceUntilIdle()
            assertEquals(source, m.state.value.route); assertEquals("museum", m.state.value.query)
            val last = f.reads.last { it.startsWith("explorer:") || it.startsWith("search:") }
            assertEquals(if (source.destination == Destination.EXPLORER) "explorer:museum" else "search:museum:${source.id}:1", last)
            assertEquals(0, f.unexpectedWrites.get())
        }
    }
    @Test fun differentOriginsDoNotBorrowQueriesAndExplicitClearSurvivesAnotherDetailVisit() = runTest {
        val f = TravelerNavigationFixture(); val m = model(f); advanceUntilIdle()
        val a = archive("location-a"); val b = archive("location-b")
        m.open(a); advanceUntilIdle(); m.query("museum"); advanceUntilIdle()
        m.open(b); advanceUntilIdle(); assertEquals("", m.state.value.query)
        m.query("garden"); advanceUntilIdle(); m.openEntry(f.spot); advanceUntilIdle(); m.back(); advanceUntilIdle()
        assertEquals(b, m.state.value.route); assertEquals("garden", m.state.value.query)
        m.back(); advanceUntilIdle(); assertEquals(a, m.state.value.route); assertEquals("museum", m.state.value.query)
        m.query(""); advanceUntilIdle(); m.openEntry(f.spot); advanceUntilIdle(); m.back(); advanceUntilIdle()
        assertEquals("", m.state.value.query); assertTrue(f.reads.contains("browse:SPOT:location-a:1"))
    }
    @Test fun failedSearchBackAndRetryKeepTheQueryWhileAnOldCancelledSearchCannotReplaceIt() = runTest {
        val f = TravelerNavigationFixture(); val m = model(f); advanceUntilIdle(); m.open(archive("location-a")); advanceUntilIdle()
        m.query("museum"); advanceUntilIdle(); m.openEntry(f.spot); advanceUntilIdle(); f.searchFails = true
        m.back(); advanceUntilIdle(); assertEquals("museum", m.state.value.query); assertNotNull(m.state.value.catalog.failure)
        f.searchFails = false; m.refresh(); advanceUntilIdle(); assertNotNull(m.state.value.catalog.value)
        val gate = CompletableDeferred<Unit>(); f.beforeSearch = { if (it == "oldquery") withContext(NonCancellable) { gate.await() } }
        m.query("oldquery"); advanceTimeBy(351); runCurrent(); m.openEntry(f.spot); runCurrent(); m.back(); runCurrent()
        m.query("newquery"); advanceTimeBy(351); runCurrent(); gate.complete(Unit); advanceUntilIdle()
        assertEquals("newquery", m.state.value.query); assertEquals("search:newquery:location-a:1", f.reads.last { it.startsWith("search:") })
    }
    @Test fun articleRequiresAConfirmedMemberAndItsMatchingCollectionOnTheStack() {
        val story = CatalogEntry("article", "article", "Story", null, CatalogKind.STORY, null)
        val source = CatalogEntry("parent", "parent", "Collection", null, CatalogKind.COLLECTION, null, related = listOf(story))
        val parent = TravelerRoute(Destination.DETAIL, source.id, source.kind.name)
        val origin = TravelerState(stack = listOf(parent), detail = ReadState(source))
        val reader = origin.copy(stack = origin.stack + origin.entryRoute(story), detail = ReadState(story))
        assertTrue(reader.canReturnToCollection(story))
        assertFalse(reader.canReturnToCollection(story.copy(id = "different")))
        assertFalse(reader.copy(stack = listOf(parent.copy(id = "different"), reader.route)).canReturnToCollection(story))
        assertFalse(reader.copy(detail = ReadState(story, loading = true)).canReturnToCollection(story))
        assertNull(origin.entryRoute(story.copy(id = "different")).sourceCollectionId)
        assertNull(origin.copy(detail = ReadState(source, failure = ReadFailure(403, "FORBIDDEN"))).entryRoute(story).sourceCollectionId)
        assertNull(origin.copy(detail = ReadState(source.copy(related = listOf(story.copy(kind = CatalogKind.SPOT))))).entryRoute(story).sourceCollectionId)
        assertNull(TravelerState().entryRoute(story).sourceCollectionId)
    }

    @Test fun addSpotClearsOldSelectionAndExplicitSubmitReplacesThePendingSearch() = runTest {
        val fixture = TravelerNavigationFixture()
        val model = model(fixture)
        advanceUntilIdle()
        model.open(TravelerRoute(Destination.ADD_SPOT, "owned", CatalogKind.SPOT.name, day = 1))
        advanceUntilIdle()
        model.query("museum")
        advanceUntilIdle()
        assertNotNull(model.state.value.catalog.value)
        model.query("taman")
        assertNull(model.state.value.catalog.value)
        assertTrue(model.state.value.catalog.loading)
        model.submitSpotSearch()
        runCurrent()
        assertEquals(1, fixture.reads.count { it == "search:taman::1" })
        assertNotNull(model.state.value.catalog.value)
        advanceUntilIdle()
        assertEquals(1, fixture.reads.count { it == "search:taman::1" })
        assertEquals(0, fixture.unexpectedWrites.get())
    }

    @Test fun changingIdentityClearsAllOriginQueriesWithoutPersistingTheSearchTerm() = runTest {
        val f = TravelerNavigationFixture(); val m = model(f); advanceUntilIdle()
        m.open(archive("location-a")); advanceUntilIdle(); m.query("private-search-term"); advanceUntilIdle()
        assertFalse(m.savedStack().contains("private-search-term"))
        f.base.identityState.value = f.base.identityState.value.copy(generation = 2); advanceUntilIdle()
        m.tab(Destination.EXPLORER); advanceUntilIdle(); assertEquals("", m.state.value.query)
        m.open(archive("location-a")); advanceUntilIdle(); assertEquals("", m.state.value.query)
    }
}
