package com.floopel.feature.traveler.domain.model

/** Owner publication controls retain the working itinerary's current coverage. */
data class ItineraryDistribution(val id: String, val title: String, val description: String, val visibility: String,
    val allowClone: Boolean, val distributionStatus: String, val unpublishedChanges: Boolean, val publicSlug: String?,
    val updatedAt: String?, val coverUrls: List<String>, val stopCount: Int?, val coverPhotos: List<CatalogPhoto> = emptyList(),
    val locations: List<LocationReference> = emptyList(),
    val currentPublicationId: String? = null, val publicationVersion: Int? = null) {
    /** A private share link's generation and a draft revision do not identify the current public version. */
    val activeVersion: Int? get() = publicationVersion?.takeIf {
        it > 0 && visibility == "public" && distributionStatus == "active" &&
            !currentPublicationId.isNullOrBlank() && !publicSlug.isNullOrBlank()
    }
}

data class ItineraryPublicationReview(val expectedUpdatedAt: String, val allowClone: Boolean, val notesReviewed: Boolean, val piiAcknowledged: Boolean)

enum class CoverProcessing(val wire: String) { UPLOADED("uploaded"), PROCESSING("processing"), READY("ready"), FAILED("failed"), REUPLOAD_REQUIRED("reupload_required") }
data class ItineraryCoverStatus(val mediaId: String, val processing: CoverProcessing, val retryable: Boolean)

data class ItineraryShareLink(val id: String, val active: Boolean, val generation: Int, val hint: String, val url: String?) {
    override fun toString() = "ItineraryShareLink(id=$id, active=$active, generation=$generation, url=[redacted])"
}

/** A successful owner read can have no link yet. A pending write is still bound to its original key. */
data class ItineraryShareLinkStatus(val link: ItineraryShareLink?, val pending: PendingShareLinkAction? = null)

enum class ShareLinkAction { CREATE_OR_ROTATE, REVOKE }

data class PendingShareLinkAction(val action: ShareLinkAction, val expired: Boolean)

/** A version belongs to this itinerary. No private working fields are projected into history. */
data class PublicVersion(val itineraryId: String, val publicationId: String, val version: Int,
    val publishedAt: kotlin.time.Instant, val title: String, val stopCount: Int, val current: Boolean)

data class PublicVersionPage(val items: List<PublicVersion>, val page: Int, val total: Int, val totalPages: Int)

data class PublicVersionPreview(val version: PublicVersion, val description: String,
    val days: Map<Int, String>, val stops: List<PublicItineraryStop>, val draftToken: String) {
    override fun toString() = "PublicVersionPreview(version=${version.version}, stops=${stops.size})"
    fun matches(previous: PublicVersionPreview) = version == previous.version && draftToken == previous.draftToken
}
