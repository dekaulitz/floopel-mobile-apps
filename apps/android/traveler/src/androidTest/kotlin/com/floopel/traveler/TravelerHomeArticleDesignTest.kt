package com.floopel.traveler

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import android.net.Uri
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerCatalog
import com.floopel.feature.traveler.testing.TravelerFigmaFixture
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/** Exercises the production Home and reader, using synthetic repository responses only. */
@RunWith(AndroidJUnit4::class)
class TravelerHomeArticleDesignTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val f = TravelerFigmaFixture()
    private val originalLocale = Locale.getDefault()
    @After fun restoreLocale() { Locale.setDefault(originalLocale) }
    private val requests = CopyOnWriteArrayList<Pair<StoryType?, Int>>()
    @Volatile private var result: CatalogResult<List<CatalogEntry>> = CatalogResult.Ready(emptyList())
    private var beforeRead: suspend () -> Unit = {}
    private fun entries(count: Int, long: Boolean = false) = (1..count).map { i ->
        f.article.copy(id = "article-$i", slug = "article-$i", title = "Artikel simulasi $i" + if (long) " dengan judul panjang untuk menguji pembesaran teks dan ringkasan kartu" else "",
            subtitle = "Ringkasan perjalanan simulasi $i" + if (long) " yang panjang untuk menguji pemotongan dua baris tanpa membuat halaman terpotong." else "",
            category = "article", bodyHtml = "<p>Isi artikel simulasi $i.</p>", locationName = "Magelang",
            story = StoryMetadata(null, null, 5, listOf("Budaya & perjalanan")), commentCount = null)
    }
    private fun launch(items: List<CatalogEntry> = entries(2), scale: Float = 1f, language: String = "id", preset: Boolean = false, width: Int = 800) {
        Locale.setDefault(Locale.forLanguageTag(language))
        if (!preset) result = CatalogResult.Ready(items)
        val r = f.runtime
        val catalog = object : TravelerCatalog by r.catalog {
            override suspend fun stories(locale: String, type: StoryType?, perPage: Int): CatalogResult<List<CatalogEntry>> {
                requests += type to perPage; beforeRead(); return result
            }
            override suspend fun detail(item: CatalogEntry, locale: String) = CatalogResult.Ready(
                (items.firstOrNull { it.id == item.id || it.slug == item.slug } ?: item).copy(detailLoaded = true))
        }
        val runtime = TravelerRuntime(r.identity, catalog, r.itineraries, r.distribution, r.trips, r.notifications, r.account,
            r.legal, r.registration, r.publicContent, r.savedSpots, r.questGroups, r.newOperationKey, r.startup,
            comments = r.comments, settings = r.settings)
        ui.runOnUiThread { WindowCompat.enableEdgeToEdge(ui.activity.window) }
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                Box(Modifier.widthIn(max = width.dp)) {
                    TravelerApp(runtime, {}, language = language, backHandler = { enabled, back -> BackHandler(enabled, back) })
                }
            }
        }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("home-content").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("home-content").performScrollToKey("articles")
    }
    private fun card(id: Int) = ui.onNodeWithTag("home-article-article-$id")
    private fun capture(name: String) {
        ui.waitForIdle()
        val directory = requireNotNull(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir("home-article-audit"))
        directory.mkdirs()
        val bitmap = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        directory.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun back() { ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() } }
    @Test fun noArticleKeepsTheSectionWithoutInventingASample() {
        launch(emptyList())
        ui.onNodeWithText("Belum ada bacaan.").assertExists()
        card(1).assertDoesNotExist()
    }
    @Test fun compactRowUsesTheFirstArticleWithRealReadingTimeAndNoDuplicate() {
        launch(entries(3))
        assertEquals(listOf(StoryType.ARTICLE to 1), requests.toList())
        val density = ui.activity.resources.displayMetrics.density
        card(1).assert(hasText("Cerita perjalanan · 5 menit")).assertHasClickAction()
        val photo = ui.onNodeWithTag("home-article-media-article-1", true).getUnclippedBoundsInRoot()
        assertEquals(82f, (photo.right - photo.left).value, 1f / density)
        assertEquals(76f, (photo.bottom - photo.top).value, 1f / density)
        card(2).assertDoesNotExist()
        capture("home-reading")
    }
    @Test fun missingMinutesAreOmitted() {
        launch(listOf(entries(1).single().copy(story = null)))
        card(1).assert(hasText("Cerita perjalanan"))
    }
    @Test fun cardOpensExistingReaderAndBackReturnsToHome() {
        launch(); card(1).performClick(); ui.onNodeWithText("Isi artikel simulasi 1.").assertExists()
        back(); ui.onNodeWithTag("home-content").performScrollToKey("articles"); card(1).assertIsDisplayed()
    }
    @Test fun loadingRetainsSectionThenResolvesOnlyRealData() {
        val gate = CompletableDeferred<Unit>(); beforeRead = { gate.await() }; launch()
        card(1).assertDoesNotExist(); capture("home-articles-loading")
        gate.complete(Unit); ui.waitUntil(5_000) { ui.onAllNodesWithTag("home-article-article-1").fetchSemanticsNodes().isNotEmpty() }
        card(1).assertExists()
    }
    @Test fun failedReadOffersRetryAndRecoversWithoutSamples() {
        result = CatalogResult.NetworkError; launch(preset = true)
        ui.onNodeWithText("Belum ada bacaan.").assertDoesNotExist(); capture("home-articles-error")
        result = CatalogResult.Ready(entries(1))
        ui.onNode(hasText("Coba lagi") and hasAnyAncestor(hasTestTag("home-rail-STORY"))).performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("home-article-article-1").fetchSemanticsNodes().isNotEmpty() }; card(1).assertExists()
    }
    @Test fun bylineAt400() = checkByline(400)
    @Test fun bylineAt320() = checkByline(320)

    private fun checkByline(width: Int) {
        val images = InstrumentationRegistry.getArguments().getString("profileImages") == "true"
        val dir = ui.activity.getExternalFilesDir("profile-audit")!!
        fun media(name: String) = if (images) Uri.fromFile(dir.resolve(name)).toString() else null
        val article = entries(1).single().copy(title = "Pagi di jantung Jogja", coverUrl = media("spot-1.png"),
            story = StoryMetadata("bayuaji", "2027-01-08T07:12:00Z", 2, emptyList(), authorAvatarUrl = media("avatar.svg")))
        launch(listOf(article), width = width)
        card(1).performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("article-author").fetchSemanticsNodes().isNotEmpty() }
        val author = ui.onNodeWithTag("article-author").assertHasClickAction()
        author.assert(hasText("@bayuaji")).assert(hasText("Terbit 8 Jan 2027"))
        val row = author.getUnclippedBoundsInRoot()
        val avatar = ui.onNodeWithTag("article-avatar", true).getUnclippedBoundsInRoot()
        val handle = ui.onNodeWithText("@bayuaji", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(20f, row.left.value, 1f)
        assertEquals(48f, row.bottom.value - row.top.value, 1f)
        assertEquals(40f, avatar.right.value - avatar.left.value, 1f)
        assertEquals(12f, handle.left.value - avatar.right.value, 1f)
        assertEquals(14f, row.top.value - ui.onNodeWithTag("article-cover").getUnclippedBoundsInRoot().bottom.value, 1f)
        assertTrue(row.bottom <= ui.onNodeWithTag("article-intro").getUnclippedBoundsInRoot().top)
        capture("article-byline-$width")
        author.performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("@bayuaji").fetchSemanticsNodes().isNotEmpty() && ui.onAllNodesWithTag("profile-tab-itineraries").fetchSemanticsNodes().isNotEmpty() }
        back()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("article-author").fetchSemanticsNodes().isNotEmpty() }
        author.assertIsDisplayed()
        ui.onNodeWithTag("article-back").performClick()
        ui.onNodeWithTag("home-content").assertExists()
    }

    @Test fun deletedAuthorCannotBeOpenedAndInvalidDateIsOmitted() {
        launch(listOf(entries(1).single().copy(story = StoryMetadata("deleted_user", "invalid", 2, emptyList()))))
        card(1).performClick()
        ui.onNodeWithTag("article-author").assertHasNoClickAction()
        ui.onNodeWithText("Penulis anonim").assertIsDisplayed()
        ui.onNodeWithTag("article-avatar", true).assertDoesNotExist()
        ui.onNodeWithTag("article-published").assertDoesNotExist()
    }

    @Test fun articleIntroAppearsBeforeTheCommentsActionWithoutAuthorOrPublishDate() {
        launch(entries(1)); card(1).performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("article-intro").fetchSemanticsNodes().isNotEmpty() }
        val intro = ui.onNodeWithTag("article-intro").fetchSemanticsNode().boundsInRoot
        val comments = ui.onNodeWithTag("article-comments").fetchSemanticsNode().boundsInRoot
        assertTrue("Figma puts the intro before comments", intro.bottom <= comments.top)
        capture("article-intro-order")
    }
    @Test fun profileFailureDoesNotBlockExistingGlobalArticlesAndEnglishMetadata() {
        f.profileResult = CatalogResult.NetworkError; launch(entries(1), language = "en")
        card(1).assertIsDisplayed(); ui.onNodeWithText("Travel story · 5 min").assertExists()
        capture("home-articles-en-profile-failed")
    }
    @Test fun longTextAndMissingMediaRemainUsableAt130Percent() { launch(entries(2, true), 1.3f); card(1).assertHasClickAction(); capture("home-articles-font130") }
    @Test fun longTextAndMissingMediaRemainUsableAt200Percent() {
        launch(entries(2, true), 2f)
        ui.onNodeWithTag("home-content").performScrollToNode(hasTestTag("home-article-article-1"))
        card(1).assertHasClickAction(); capture("home-articles-font200")
    }
}
