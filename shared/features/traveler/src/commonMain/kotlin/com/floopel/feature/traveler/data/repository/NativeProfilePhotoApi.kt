package com.floopel.feature.traveler.data.repository

import com.floopel.feature.traveler.core.network.ApiOutcome
import com.floopel.feature.traveler.core.network.FloopelRestClient
import com.floopel.feature.traveler.core.network.NativeAuthorizedRequests
import com.floopel.feature.traveler.core.network.RestMethod
import com.floopel.feature.traveler.data.dto.ProfilePhotoEnvelopeDto
import com.floopel.feature.traveler.data.remote.validAppsId
import com.floopel.feature.traveler.data.remote.requireCanonical
import com.floopel.feature.traveler.data.remote.canonicalAppsFailureCode
import com.floopel.feature.traveler.data.remote.isAppsSuccessEnvelope
import com.floopel.feature.traveler.domain.model.CatalogResult
import com.floopel.feature.traveler.domain.model.ProfilePhotoImage
import com.floopel.feature.traveler.domain.model.ProfilePhotoPolicy
import com.floopel.feature.traveler.domain.model.ProfilePhotoCodes
import com.floopel.feature.traveler.domain.model.ProfilePhotoStatus
import com.floopel.feature.traveler.domain.model.ProfilePhotoUpload
import com.floopel.feature.traveler.domain.model.TravelerImage
import com.floopel.feature.traveler.domain.repository.TravelerProfileBannerRepository
import com.floopel.feature.traveler.domain.repository.TravelerProfilePhotoRepository
import com.floopel.feature.traveler.feature.auth.TravelerSession
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/** Native-only photo contract on the single existing session; multipart writes are never silently replayed. */
internal class NativeProfilePhotoApi(private val rest: FloopelRestClient, session: TravelerSession) : TravelerProfilePhotoRepository, TravelerProfileBannerRepository {
    private val requests = NativeAuthorizedRequests(rest, session)
    private val json = Json { ignoreUnknownKeys = true }

    /** Performs one admission; HTTP202 must still report processing. */
    override suspend fun uploadProfilePhoto(image: ProfilePhotoImage): CatalogResult<ProfilePhotoUpload> {
        val bytes = image.bytes
        if (bytes.size > ProfilePhotoPolicy.MaxBytes) return CatalogResult.HttpError(413, code = ProfilePhotoCodes.PayloadTooLarge)
        if (bytes.isEmpty() || image.mimeType !in ProfilePhotoPolicy.MimeTypes) return CatalogResult.HttpError(422, code = ProfilePhotoCodes.Validation)
        return decode(requests.upload(UploadsPath, bytes, image.mimeType), Accepted)
    }

    /** A status read has no upload side effects and accepts only the returned resource ID. */
    override suspend fun profilePhotoUpload(id: String) = status(UploadsPath, id, null)

    override suspend fun uploadBanner(image: TravelerImage, generation: Long) =
        decode(requests.upload(BannerUploads, image.bytes(), image.mimeType, expectedGeneration = generation), Accepted)

    override suspend fun bannerStatus(id: String, generation: Long) = status(BannerUploads, id, generation)

    override suspend fun removeBanner(generation: Long): CatalogResult<Unit> =
        when (val result = requests.execute(RestMethod.DELETE, "/api/apps/v1/me/profile-banner", expectedGeneration = generation)) {
            is ApiOutcome.Success -> if (result.status == 204) {
                rest.invalidatePageReads()
                CatalogResult.Ready(Unit)
            } else CatalogResult.InvalidResponse
            is ApiOutcome.HttpFailure -> CatalogResult.HttpError(result.status, result.retryAfterSeconds,
                result.code ?: canonicalAppsFailureCode(result.jsonErrorBody, result.status))
            is ApiOutcome.Unavailable -> CatalogResult.Maintenance(result.retryAfterSeconds)
            ApiOutcome.NetworkFailure -> CatalogResult.NetworkError
        }

    private suspend fun status(path: String, id: String, generation: Long?): CatalogResult<ProfilePhotoUpload> {
        if (!validAppsId(id)) return CatalogResult.HttpError(422, code = ProfilePhotoCodes.Validation)
        val result = decode(requests.execute(RestMethod.GET, "$path/$id", expectedGeneration = generation), ReadOK)
        if (result is CatalogResult.Ready) {
            if (result.value.id != id) return CatalogResult.InvalidResponse
            if (result.value.status == ProfilePhotoStatus.READY) rest.invalidatePageReads()
        }
        return result
    }

    /** Canonical success parsing is pure and cannot swallow coroutine cancellation from HTTP/session calls. */
    private fun decode(outcome: ApiOutcome, expectedStatus: Int): CatalogResult<ProfilePhotoUpload> = when (outcome) {
        is ApiOutcome.Success -> runCatching {
            require(outcome.status == expectedStatus)
            val root = json.parseToJsonElement(outcome.responseBody).jsonObject
            require(root.isAppsSuccessEnvelope())
            val envelope = json.decodeFromJsonElement(ProfilePhotoEnvelopeDto.serializer(), root)
            envelope.meta.requireCanonical()
            require(envelope.meta.code == "OK")
            val upload = envelope.data.toDomain()
            require(expectedStatus != Accepted || upload.status == ProfilePhotoStatus.PROCESSING)
            CatalogResult.Ready(upload)
        }.getOrElse { CatalogResult.InvalidResponse }
        is ApiOutcome.HttpFailure -> CatalogResult.HttpError(outcome.status, outcome.retryAfterSeconds,
            outcome.code ?: canonicalAppsFailureCode(outcome.jsonErrorBody, outcome.status))
        is ApiOutcome.Unavailable -> CatalogResult.Maintenance(outcome.retryAfterSeconds)
        ApiOutcome.NetworkFailure -> CatalogResult.NetworkError
    }

    private companion object {
        const val UploadsPath = "/api/apps/v1/me/profile-photo-uploads"
        const val BannerUploads = "/api/apps/v1/me/profile-banner-uploads"
        const val Accepted = 202
        const val ReadOK = 200
    }
}
