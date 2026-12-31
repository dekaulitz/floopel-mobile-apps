package com.floopel.feature.traveler.testing

import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import java.util.concurrent.atomic.AtomicInteger

/** Mutation metadata deliberately omits owner-read facts; this is a test-only domain boundary. */
class TravelerPublicationFixture {
    val base = TravelerFixture()
    val ownerReads = AtomicInteger()
    val planReads = AtomicInteger()
    val unpublishCalls = AtomicInteger()
    @Volatile var published = false
    var publishedSlug: String? = null
    var unpublishedChanges = false
    @Volatile var rejectOutdatedReview = false
    @Volatile var failOwnerRead = false
    @Volatile var failPlanRead = false
    var beforeOwnerRead: suspend () -> Unit = {}
    var beforePlanRead: suspend () -> Unit = {}
    var onPublished: () -> Unit = {}
    fun owner(id: String = base.planId) = ItineraryDistribution(id, base.plan.itinerary.title, base.plan.itinerary.description,
        if (published) "public" else "private", true, "active", unpublishedChanges, if (published) publishedSlug else null,
        if (base.publicationCalls.get() + unpublishCalls.get() == 0) "revision-1" else "revision-2",
        emptyList(), base.plan.stops.size)
    val itineraries = object : TravelerItineraryRepository by base.itineraries {
        override suspend fun detail(id: String): CatalogResult<OwnedItineraryDetail> {
            planReads.incrementAndGet(); beforePlanRead()
            if (failPlanRead) return CatalogResult.NetworkError
            return CatalogResult.Ready(base.plan.copy(itinerary = base.plan.itinerary.copy(id = id)))
        }
    }
    var history: TravelerItineraryDistributionRepository = base.distribution
    val distribution = object : TravelerItineraryDistributionRepository by base.distribution {
        override suspend fun versions(id: String, page: Int) = history.versions(id, page)
        override suspend fun version(id: String, publicationId: String) = history.version(id, publicationId)
        override suspend fun restoreVersion(preview: PublicVersionPreview, key: String) = history.restoreVersion(preview, key)
        override suspend fun read(id: String): CatalogResult<ItineraryDistribution> {
            ownerReads.incrementAndGet(); beforeOwnerRead()
            return if (failOwnerRead) CatalogResult.NetworkError else CatalogResult.Ready(owner(id))
        }
        override suspend fun publish(id: String, review: ItineraryPublicationReview, key: String): CatalogResult<ItineraryDistribution> {
            base.publicationCalls.incrementAndGet()
            if (rejectOutdatedReview) return CatalogResult.HttpError(409, code = "CONFLICT")
            published = true
            onPublished()
            return CatalogResult.Ready(owner(id).copy(updatedAt = null, stopCount = null))
        }
        override suspend fun unpublish(id: String, key: String): CatalogResult<ItineraryDistribution> {
            unpublishCalls.incrementAndGet(); published = false
            return CatalogResult.Ready(owner(id).copy(updatedAt = null, stopCount = null))
        }
    }
    var snapshot = base.publicSnapshot
    private val feed = object : TravelerPublicRepository by base.runtime.publicContent {
        override suspend fun itinerary(slug: String) = CatalogResult.Ready(snapshot)
        override suspend fun searchItineraries(query: String, locationId: String?, page: Int, filter: FeedFilter): CatalogResult<PublicFeedPage> {
            val own = base.publicPlan.copy(id = base.planId, slug = publishedSlug ?: base.publicPlan.slug, publishedAt = snapshot.publishedAt)
            return CatalogResult.Ready(PublicFeedPage(listOf(own), 1, 1))
        }
    }
    val runtime = base.runtime.let { r -> TravelerRuntime(r.identity, r.catalog, itineraries, distribution, r.trips,
        r.notifications, r.account, r.legal, r.registration, feed, r.savedSpots, r.questGroups, r.newOperationKey, r.startup) }
}
