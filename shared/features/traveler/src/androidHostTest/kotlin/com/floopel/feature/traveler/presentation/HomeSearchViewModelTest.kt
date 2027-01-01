package com.floopel.feature.traveler.presentation

import androidx.lifecycle.ViewModelStore
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.search.*
import com.floopel.feature.traveler.testing.TravelerHomeSearchFixture
import com.floopel.feature.traveler.domain.repository.TravelerDirectory
import com.floopel.feature.traveler.domain.repository.TravelerHit
import com.floopel.feature.traveler.domain.repository.TravelerHits
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class HomeSearchViewModelTest {
    private val ui = StandardTestDispatcher()
    private val owners = mutableListOf<ViewModelStore>()
    @BeforeTest fun before() { Dispatchers.setMain(ui) }
    @AfterTest fun after() { owners.forEach(ViewModelStore::clear); Dispatchers.resetMain() }
    private fun model(f: TravelerHomeSearchFixture, people: TravelerDirectory? = null,
        now: () -> Long = { kotlin.time.Clock.System.now().toEpochMilliseconds() }) =
        HomeSearchViewModel(f.catalog, f.runtime.identity, ui, directory = people, now = now).also {
            owners += ViewModelStore().apply { put("search", it) }
            it.attach("id")
        }

    @Test fun backFromDirectoryOpenedFromUnsubmittedQuery() = runTest {
        val f = TravelerHomeSearchFixture()
        val rows = (1..5).map { TravelerHit("user$it", "User $it", null, 0) }
        val vm = model(f, TravelerDirectory { _, _ -> CatalogResult.Ready(TravelerHits(rows, null)) })
        runCurrent()
        vm.query("user")
        advanceUntilIdle()
        assertFalse(vm.state.value.showResults)
        assertFalse(vm.state.value.fullDirectory)
        assertEquals(5, vm.state.value.travelers?.value?.items?.size)
        vm.showAllTravelers()
        assertTrue(vm.state.value.expandedTravelers)
        vm.backFromResults()
        assertFalse(vm.state.value.expandedTravelers)
        assertFalse(vm.state.value.showResults, "Back should restore the input screen from which the directory opened")
    }

    @Test fun returningWhileCatalogIsLoadingKeepsTravelerPagesAndRetryDeadline() = runTest {
        val f = TravelerHomeSearchFixture()
        f.pagedSearch = { awaitCancellation() }
        val calls = mutableListOf<String?>()
        val first = TravelerHit("ayu", "Ayu", null, 0)
        val second = TravelerHit("bayu", "Bayu", null, 0)
        val vm = model(f, TravelerDirectory { _, cursor ->
            calls += cursor
            when (cursor) {
                null -> CatalogResult.Ready(TravelerHits(listOf(first), "second"))
                "second" -> CatalogResult.Ready(TravelerHits(listOf(second), "third"))
                else -> CatalogResult.HttpError(429, retryAfterSeconds = 120L)
            }
        }, now = { 1_000L })
        runCurrent()
        vm.query("museum"); vm.submit(); advanceUntilIdle()
        assertTrue(vm.state.value.results.loading)
        vm.showAllTravelers()
        vm.moreTravelers(); advanceUntilIdle()
        vm.detach(); vm.attach("id"); runCurrent()
        assertEquals(listOf(first, second), vm.state.value.travelers?.value?.items)
        assertTrue(vm.state.value.expandedTravelers)
        vm.moreTravelers(); advanceUntilIdle()
        vm.detach(); vm.attach("id"); runCurrent()
        vm.retryTravelers(); runCurrent()
        assertEquals(121_000L, vm.state.value.travelers?.failure?.retryAtMillis)
        assertEquals(listOf(first, second), vm.state.value.travelers?.value?.items)
        assertEquals(listOf(null, "second", "third"), calls)
        vm.detach()
    }

    @Test fun interruptedRefreshKeepsBothContinuationsUsable() = runTest {
        val f = TravelerHomeSearchFixture()
        val calls = mutableListOf<String?>()
        var blockRefresh = false
        f.pagedSearch = { cursor ->
            if (blockRefresh) awaitCancellation()
            val item = f.base.spot.copy(id = cursor ?: "first")
            CatalogResult.Ready(CatalogSearchPage(listOf(item), "catalog-next".takeIf { cursor == null }))
        }
        val vm = model(f, TravelerDirectory { _, cursor ->
            calls += cursor
            if (blockRefresh) awaitCancellation()
            val person = TravelerHit(cursor ?: "ayu", "Traveler", null, 0)
            CatalogResult.Ready(TravelerHits(listOf(person), "bayu".takeIf { cursor == null }))
        })
        runCurrent()
        vm.query("museum"); vm.submit(); advanceUntilIdle()
        blockRefresh = true
        launch { vm.refreshResults() }; runCurrent()
        assertTrue(vm.state.value.results.loading)
        assertFalse(vm.state.value.appending)
        assertTrue(vm.state.value.travelers?.loading == true)
        vm.detach(); vm.attach("id"); runCurrent()
        blockRefresh = false
        vm.more(); advanceUntilIdle()
        vm.showAllTravelers(); vm.moreTravelers(); advanceUntilIdle()
        assertEquals(listOf(null, null, "catalog-next"), f.requests.map { it.cursor })
        assertEquals(listOf("first", "catalog-next"), vm.state.value.results.value?.map { it.id })
        assertEquals(listOf(null, null, "bayu"), calls)
        assertEquals(listOf("ayu", "bayu"), vm.state.value.travelers?.value?.items?.map { it.username })
    }

    @Test fun refreshRetriesFromStartAndReplacesOldResultsOnlyOnSuccess() = runTest {
        val f = TravelerHomeSearchFixture()
        f.pagedSearch = { CatalogResult.Ready(CatalogSearchPage(listOf(f.base.spot), "next")) }
        val vm = model(f)
        runCurrent()
        vm.query("museum"); vm.submit(); advanceUntilIdle()
        f.pagedSearch = { CatalogResult.NetworkError }
        vm.refreshResults()
        assertEquals(listOf(f.base.spot), vm.state.value.results.value)
        assertNotNull(vm.state.value.results.failure)
        val replacement = f.base.spot.copy(id = "replacement")
        f.pagedSearch = { CatalogResult.Ready(CatalogSearchPage(listOf(replacement), null)) }
        vm.retry(); advanceUntilIdle()
        assertTrue(f.requests.all { it.cursor == null })
        assertEquals(listOf(replacement), vm.state.value.results.value)
        assertNull(vm.state.value.continuation)
    }

    @Test fun staleCatalogRetryHonorsIndependentDirectoryCooldown() = runTest {
        val f = TravelerHomeSearchFixture()
        var directoryCalls = 0
        f.pagedSearch = { cursor ->
            if (cursor == null) CatalogResult.Ready(CatalogSearchPage(listOf(f.base.spot), "next"))
            else CatalogResult.HttpError(422)
        }
        val vm = model(f, TravelerDirectory { _, _ ->
            directoryCalls++
            CatalogResult.HttpError(429, retryAfterSeconds = 120L)
        }, now = { 1_000L })
        runCurrent()
        vm.query("museum")
        vm.submit()
        advanceUntilIdle()
        assertEquals(121_000L, vm.state.value.travelers?.failure?.retryAtMillis)
        vm.more()
        advanceUntilIdle()
        assertEquals(422, vm.state.value.results.failure?.status)
        assertEquals(1, directoryCalls)
        vm.retry()
        advanceUntilIdle()
        assertEquals(3, f.requests.size)
        assertEquals(1, directoryCalls, "Directory still has 120 s of Retry-After left")
    }

    @Test fun travelerResultsAreScopedToTheQueryAndViewer() = runTest {
        val f = TravelerHomeSearchFixture()
        val calls = mutableListOf<Pair<String, String?>>()
        val search = model(f, TravelerDirectory { q, cursor ->
            calls += q to cursor
            val row = TravelerHit("ayu", "Ayu", null, 0)
            if (q == "museum") CatalogResult.NetworkError
            else if (cursor == null) CatalogResult.Ready(TravelerHits(listOf(row), "opaque-A"))
            else CatalogResult.Ready(TravelerHits(listOf(row, row.copy(username = "ayulestari")), null))
        })
        runCurrent()
        search.query("@ay")
        advanceUntilIdle()
        assertTrue(calls.isEmpty())
        search.query("@old")
        search.query("@ayu")
        search.submit()
        advanceUntilIdle()
        assertEquals(listOf<Pair<String, String?>>("@ayu" to null), calls)
        assertEquals(0, search.state.value.travelers?.value?.items?.single()?.followers)
        search.moreTravelers()
        advanceUntilIdle()
        assertEquals(listOf("ayu", "ayulestari"), search.state.value.travelers?.value?.items?.map { it.username })
        search.detach()
        search.attach("id")
        advanceUntilIdle()
        assertEquals(listOf("@ayu" to null, "@ayu" to "opaque-A"), calls)
        assertEquals(2, search.state.value.travelers?.value?.items?.size)
        search.query("museum")
        advanceUntilIdle()
        assertNotNull(search.state.value.travelers?.failure)
        assertTrue(search.state.value.results.value.orEmpty().isNotEmpty())
        f.base.identityState.value = f.base.identityState.value.copy(generation = 2)
        runCurrent()
        assertNull(search.state.value.travelers)
    }

    @Test fun resultsReturnToEditableSearchButRelaunchOnlyKeepsTwoDistinctRecentPlacesForTheSameSession() = runTest {
        val f = TravelerHomeSearchFixture()
        val search = model(f)
        runCurrent()
        search.query("museum")
        advanceUntilIdle()
        assertFalse(search.state.value.showResults)
        search.submit()
        assertTrue(search.state.value.showResults)
        val entries = search.state.value.results.value!!
        entries.forEach(search::opened)
        search.opened(entries[1])
        search.editSearch()
        assertEquals("museum", search.state.value.query)
        assertFalse(search.state.value.showResults)
        search.resetForLaunch("", HomeSearchType.ALL)
        assertEquals("", search.state.value.query)
        assertNull(search.state.value.results.value)
        assertEquals(listOf(entries[1], entries[2]), search.state.value.recent)
        f.base.identityState.value = f.base.identityState.value.copy(generation = 2)
        runCurrent()
        assertTrue(search.state.value.recent.isEmpty())
    }

    private fun pagedModel(f: TravelerHomeSearchFixture,
        readPage: suspend (String, String?, CatalogKind?) -> CatalogResult<CatalogSearchPage>): HomeSearchViewModel {
        val catalog = object : com.floopel.feature.traveler.domain.repository.TravelerCatalog by f.catalog {
            override suspend fun searchPage(query: String, locale: String, cursor: String?, limit: Int, category: String?,
                locationScope: String?, kind: CatalogKind?) = readPage(query, cursor, kind)
        }
        return HomeSearchViewModel(catalog, f.runtime.identity, ui).also {
            owners += ViewModelStore().apply { put("search", it) }
            it.attach("id")
        }
    }

    @Test fun sixFamiliesShareIdsWithoutCollidingAndBackExitsAllResults() = runTest {
        val f = TravelerHomeSearchFixture()
        val first = listOf(f.base.spot.copy(id = "same"), f.area.copy(id = "same"),
            f.base.spot.copy(id = "same", kind = CatalogKind.COLLECTION))
        val second = listOf(first[0], QuestSearchItem("same", "quest", "Quest"),
            first[0].copy(kind = CatalogKind.STORY), OpenTripSearchItem("same", "Open Trip"))
        var fail = true
        val cursors = mutableListOf<String?>()
        val vm = pagedModel(f) { _, cursor, _ ->
            cursors += cursor
            when {
                cursor == null -> CatalogResult.Ready(CatalogSearchPage(first, "opaque", 7))
                fail -> CatalogResult.NetworkError
                else -> CatalogResult.Ready(CatalogSearchPage(second, null, 7))
            }
        }
        runCurrent()
        vm.query("Museum"); vm.submit(); advanceUntilIdle()
        assertTrue(vm.state.value.groupedResults)
        vm.more(); vm.more(); advanceUntilIdle()
        assertEquals(listOf(null, "opaque"), cursors)
        assertEquals(first, vm.state.value.results.value)
        assertNotNull(vm.state.value.results.failure)
        fail = false
        vm.retry(); advanceUntilIdle()
        assertEquals(6, vm.state.value.results.value!!.size)
        assertNull(vm.state.value.continuation)
        vm.more(); advanceUntilIdle()
        vm.backFromResults()
        assertEquals(6, vm.state.value.results.value!!.size)
        assertEquals(listOf(null, "opaque", "opaque"), cursors)
        assertFalse(vm.state.value.showResults)
        assertEquals("Museum", vm.state.value.query)
    }

    @Test fun latePagesCannotOverwriteChangedFiltersOrSurviveIdentityChanges() = runTest {
        val f = TravelerHomeSearchFixture()
        var delayPage = CompletableDeferred<Unit>()
        val vm = pagedModel(f) { query, cursor, kind ->
            if (cursor != null) withContext(NonCancellable) { delayPage.await() }
            val result = f.base.spot.copy(title = query, id = "result-$cursor", kind = kind ?: CatalogKind.SPOT)
            CatalogResult.Ready(CatalogSearchPage(listOf(result), "later".takeIf { cursor == null }, 2))
        }
        runCurrent()
        vm.query("Museum"); vm.submit(); advanceUntilIdle()
        vm.more(); runCurrent()
        assertTrue(vm.state.value.appending)
        vm.type(HomeSearchType.LOCATION); runCurrent()
        delayPage.complete(Unit); advanceUntilIdle()
        assertEquals(CatalogKind.LOCATION, (vm.state.value.results.value!!.single() as CatalogEntry).kind)
        assertEquals("later", vm.state.value.nextCursor)
        vm.type(HomeSearchType.ALL); advanceUntilIdle()
        delayPage = CompletableDeferred()
        vm.more(); runCurrent()
        vm.backFromResults()
        assertFalse(vm.state.value.showResults)
        assertFalse(vm.state.value.results.loading)
        delayPage.complete(Unit); advanceUntilIdle()
        assertEquals("later", vm.state.value.nextCursor)
        delayPage = CompletableDeferred()
        vm.submit(); vm.more(); runCurrent()
        f.base.identityState.value = f.base.identityState.value.copy(generation = 2); runCurrent()
        delayPage.complete(Unit); advanceUntilIdle()
        assertEquals(HomeSearchState(), vm.state.value)
    }

    @Test fun revokedAccessDuringPaginationClearsPreviousEntriesAndRetryPosition() = runTest {
        val f = TravelerHomeSearchFixture()
        val vm = pagedModel(f) { _, cursor, _ ->
            if (cursor == null) CatalogResult.Ready(CatalogSearchPage(listOf(f.base.spot), "next", 2))
            else CatalogResult.HttpError(403)
        }
        runCurrent()
        vm.query("Museum"); vm.submit(); advanceUntilIdle()
        vm.more(); advanceUntilIdle()
        assertEquals(403, vm.state.value.results.failure?.status)
        assertNull(vm.state.value.results.value)
        assertNull(vm.state.value.continuation)
        assertFalse(vm.state.value.groupedResults)
    }

    @Test fun cursorCycleStopsAndAStaleCursorNeedsManualRestart() = runTest {
        val f = TravelerHomeSearchFixture()
        val calls = mutableListOf<String?>()
        val vm = pagedModel(f) { _, cursor, _ ->
            calls += cursor
            if (calls.size == 2) CatalogResult.HttpError(409)
            else CatalogResult.Ready(CatalogSearchPage(listOf(f.base.spot), if (cursor == "a") "b" else "a"))
        }
        runCurrent()
        vm.query("museum"); vm.submit(); advanceUntilIdle()
        vm.more(); advanceUntilIdle(); vm.more(); advanceUntilIdle()
        assertEquals(2, calls.size)
        assertEquals(1, vm.state.value.results.value?.size)
        vm.retry(); advanceUntilIdle()
        repeat(3) { vm.more(); advanceUntilIdle() }
        assertEquals(listOf(null, "a", null, "a", "b"), calls)
        assertNull(vm.state.value.continuation)
        assertEquals(1, vm.state.value.results.value?.size)
    }

    @Test fun directoryUsesIndependentCursorsDeduplicatesAndRetriesOnlyOnDemand() = runTest {
        val f = TravelerHomeSearchFixture()
        val calls = mutableListOf<String?>()
        val row = TravelerHit("nara", "Nara", null, 2)
        val vm = model(f, TravelerDirectory { _, cursor ->
            calls += cursor
            when {
                cursor == null -> CatalogResult.Ready(TravelerHits(listOf(row), "people"))
                calls.size == 2 -> CatalogResult.NetworkError
                else -> CatalogResult.Ready(TravelerHits(listOf(row.copy(username = "NARA"), row.copy(username = "nara2")), null))
            }
        })
        runCurrent()
        vm.query("nara"); vm.submit(); advanceUntilIdle()
        vm.moreTravelers(); advanceUntilIdle()
        assertEquals(1, calls.size)
        vm.showAllTravelers()
        vm.moreTravelers(); vm.moreTravelers(); advanceUntilIdle()
        assertEquals(listOf(row), vm.state.value.travelers?.value?.items)
        assertNotNull(vm.state.value.travelers?.failure)
        vm.moreTravelers(); advanceUntilIdle()
        assertEquals(2, calls.size)
        vm.retryTravelers(); advanceUntilIdle()
        assertEquals(listOf(null, "people", "people"), calls)
        assertEquals(listOf("nara", "nara2"), vm.state.value.travelers?.value?.items?.map { it.username })
        vm.backFromResults()
        assertFalse(vm.state.value.expandedTravelers)
        assertTrue(vm.state.value.showResults)
        assertEquals(1, f.requests.size)
        vm.attach("en"); advanceUntilIdle()
        assertNull(vm.state.value.travelers)
    }

    @Test fun travelerCursorCycleIsDetectedAcrossAFailedAppendAndExpiredTokenRestartsOnlyOnRetry() = runTest {
        val f = TravelerHomeSearchFixture()
        val calls = mutableListOf<String?>()
        val row = TravelerHit("nara", "Nara", null, 2)
        val vm = model(f, TravelerDirectory { _, cursor ->
            calls += cursor
            when {
                cursor == null -> CatalogResult.Ready(TravelerHits(listOf(row), "first"))
                calls.size == 2 -> CatalogResult.HttpError(422)
                cursor == "first" -> CatalogResult.Ready(TravelerHits(listOf(row.copy(username = "nara2")), "second"))
                calls.size == 5 -> CatalogResult.NetworkError
                else -> CatalogResult.Ready(TravelerHits(listOf(row.copy(username = "nara3")), "first"))
            }
        })
        runCurrent()
        vm.query("@nara"); vm.submit(); advanceUntilIdle()
        vm.moreTravelers(); advanceUntilIdle()
        vm.moreTravelers(); advanceUntilIdle()
        assertEquals(listOf(null, "first"), calls)
        assertEquals(422, vm.state.value.travelers?.failure?.status)
        assertEquals(listOf(row), vm.state.value.travelers?.value?.items)
        vm.retryTravelers(); advanceUntilIdle()
        repeat(2) { vm.moreTravelers(); advanceUntilIdle() }
        assertEquals(2, vm.state.value.travelers?.value?.items?.size)
        vm.retryTravelers(); advanceUntilIdle()
        vm.moreTravelers(); advanceUntilIdle()
        assertEquals(listOf(null, "first", null, "first", "second", "second"), calls)
        assertNull(vm.state.value.travelers?.value?.nextCursor)
        assertEquals(3, vm.state.value.travelers?.value?.items?.size)
        assertTrue(f.requests.isEmpty())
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

    @Test fun categoryIsScopedToSpotAndAreaIsIndependent() = runTest {
        val f = TravelerHomeSearchFixture(); val m = model(f); runCurrent()
        m.openCategories(); assertFalse(m.state.value.categoryPickerOpen)
        m.selectArea(f.area); m.type(HomeSearchType.SPOT)
        m.query(" Br "); m.openCategories(); advanceUntilIdle()
        m.category(SpotCategory("unknown", "Unknown")); assertTrue(m.state.value.categoryPickerOpen)
        m.category(f.heritage); m.submit(); advanceUntilIdle()
        assertTrue(f.requests.isEmpty()); assertFalse(m.state.value.showResults)
        m.query(" Braga "); m.submit(); advanceUntilIdle()
        assertEquals(TravelerHomeSearchFixture.Request("Braga", "id", CatalogKind.SPOT, f.area.id, "heritage"), f.requests.single())
        m.openCategories(); advanceUntilIdle(); m.closeCategories()
        assertEquals(f.heritage, m.state.value.spotFilter); assertEquals(1, f.requests.size)
        m.clearArea(); advanceUntilIdle()
        assertNull(f.requests.last().area); assertEquals("heritage", f.requests.last().category)
        m.selectArea(f.area); m.category(null); advanceUntilIdle()
        assertEquals(f.area.id, f.requests.last().area); assertNull(f.requests.last().category)
        for (target in listOf(HomeSearchType.LOCATION, HomeSearchType.COLLECTION, HomeSearchType.ALL)) {
            m.type(HomeSearchType.SPOT); m.openCategories(); advanceUntilIdle(); m.category(f.museum); advanceUntilIdle()
            m.type(target); advanceUntilIdle()
            assertNull(m.state.value.category); assertNull(f.requests.last().category)
            assertEquals(target.kind, f.requests.last().kind); assertEquals(f.area.id, f.requests.last().area)
        }
    }

    @Test fun categoryOnlyPagesUseServerTotalsAndRetryTheFailedPage() = runTest {
        val f = TravelerHomeSearchFixture(); val m = model(f); runCurrent()
        m.type(HomeSearchType.SPOT); m.selectArea(f.area); m.openCategories(); advanceUntilIdle()
        m.category(f.museum); advanceUntilIdle()
        assertTrue(m.state.value.canSubmit); assertTrue(f.requests.isEmpty())
        m.submit(); advanceUntilIdle()
        assertEquals(TravelerHomeSearchFixture.Request("", "id", CatalogKind.SPOT, f.area.id, "museum", 1), f.requests.single())
        assertEquals(2, m.state.value.totalSpots)
        f.failPage = 2; m.more(); m.more(); advanceUntilIdle()
        assertNotNull(m.state.value.results.failure)
        assertEquals(1, m.state.value.results.value!!.size)
        f.failPage = null; m.retry(); advanceUntilIdle(); m.more(); advanceUntilIdle()
        assertEquals(listOf(1, 2, 2), f.requests.map { it.page })
        assertEquals(listOf("spot-1","spot-2"), m.state.value.results.value!!.map { it.id })
        assertTrue(f.requests.all { it.area == f.area.id && it.category == "museum" })
        m.category(null); advanceUntilIdle()
        assertFalse(m.state.value.showResults); assertFalse(m.state.value.canSubmit)
        assertEquals(f.area, m.state.value.area); assertEquals(3, f.requests.size)
    }

    @Test fun lateCategoryReadsNeverReplaceNewerResultsOrAnotherSession() = runTest {
        val f = TravelerHomeSearchFixture(); val m = model(f); runCurrent()
        m.type(HomeSearchType.SPOT); m.openCategories(); advanceUntilIdle()
        m.category(f.heritage)
        val old = CompletableDeferred<Unit>()
        f.beforeSearch = { if (it.isBlank()) withContext(NonCancellable) { old.await() } }
        m.submit(); runCurrent(); m.query("Braga"); advanceTimeBy(301); runCurrent()
        old.complete(Unit); advanceUntilIdle()
        assertEquals("Spot hasil Braga", m.state.value.results.value!!.single().title)
        assertNull(m.state.value.continuation)
        m.clearFilters(); advanceUntilIdle()
        assertEquals(HomeSearchType.ALL, m.state.value.type); assertNull(f.requests.last().category)
        assertEquals("Braga", m.state.value.query)
        m.type(HomeSearchType.SPOT); f.failVocabulary = true; m.openCategories(); advanceUntilIdle()
        assertNotNull(m.state.value.categories.failure)
        f.failVocabulary = false
        val pending = CompletableDeferred<Unit>()
        f.beforeCategories = { withContext(NonCancellable) { pending.await() } }
        m.openCategories(); runCurrent()
        f.base.identityState.value = f.base.identityState.value.copy(generation = 2); runCurrent()
        pending.complete(Unit); advanceUntilIdle()
        assertEquals(HomeSearchState(), m.state.value)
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

    @Test fun rateLimitRetainsFiltersAndWaitsForManualRetryEvenAfterTheDeadline() = runTest {
        val f = TravelerHomeSearchFixture()
        var now = 10_000L
        val m = HomeSearchViewModel(f.catalog, f.runtime.identity, ui) { now }
        owners += ViewModelStore().apply { put("search", m) }
        m.attach("id")
        runCurrent()
        m.type(HomeSearchType.SPOT)
        m.selectArea(f.area)
        m.openCategories()
        advanceUntilIdle()
        m.category(f.heritage)
        f.retryAfterSeconds = 5
        m.query("museum")
        m.submit()
        advanceUntilIdle()
        assertTrue(m.state.value.rateLimited)
        val request = f.requests.single()
        assertEquals(f.area.id, request.area)
        assertEquals(f.heritage.slug, request.category)
        now += 4999
        m.retry()
        m.refreshResults()
        advanceUntilIdle()
        assertEquals(1, f.requests.size)
        now++
        f.retryAfterSeconds = null
        advanceUntilIdle()
        assertEquals(1, f.requests.size)
        m.editSearch()
        assertFalse(m.state.value.rateLimited)
        assertEquals("museum", m.state.value.query)
        m.submit()
        assertTrue(m.state.value.rateLimited)
        m.retry()
        advanceUntilIdle()
        assertEquals(listOf(request, request), f.requests.toList())
        assertFalse(m.state.value.rateLimited)
        assertNotNull(m.state.value.results.value)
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
