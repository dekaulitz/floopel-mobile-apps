package com.floopel.feature.traveler.presentation

import androidx.lifecycle.viewModelScope
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerProfileBannerRepository
import com.floopel.feature.traveler.domain.repository.TripBannerCropper
import com.floopel.feature.traveler.presentation.account.*
import com.floopel.feature.traveler.testing.TravelerPhotoFixture
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileCoverViewModelTest {
    private val f = TravelerPhotoFixture()
    private val source = TravelerImage(byteArrayOf(1, 2), "image/jpeg")
    private val prepared = TravelerImage(byteArrayOf(3), "image/jpeg")
    private val epoch get() = f.base.identity.generation
    private var deletes = 0
    private val banners = object : TravelerProfileBannerRepository {
        override suspend fun uploadBanner(image: TravelerImage, generation: Long): CatalogResult<ProfilePhotoUpload> {
            assertSame(prepared, image)
            assertEquals(epoch, generation)
            f.uploadCalls.incrementAndGet()
            return f.uploadResult
        }
        override suspend fun bannerStatus(id: String, generation: Long): CatalogResult<ProfilePhotoUpload> {
            assertEquals(f.uploadId, id)
            f.statusCalls.incrementAndGet()
            f.beforeStatus()
            return f.statusResult
        }
        override suspend fun removeBanner(generation: Long): CatalogResult<Unit> {
            deletes++
            f.profile = f.profile.copy(bannerUrl = null)
            return CatalogResult.Ready(Unit)
        }
    }

    private fun runCase(test: suspend TestScope.(ProfileCoverViewModel) -> Unit) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val model = ProfileCoverViewModel(banners, f.account, f.legal, f.base.identity, TripBannerCropper { _, crop ->
            assertEquals(400f / 164f, crop.aspectRatio)
            TripBannerCropResult.Ready(prepared)
        }, dispatcher)
        f.profile = f.profile.copy(avatarUrl = "avatar", bannerUrl = "old")
        model.open(f.profile, epoch)
        try { test(model) } finally { model.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    private fun TestScope.preview(m: ProfileCoverViewModel) {
        m.select(source)
        m.adjust()
        m.ready(true)
        m.transform(m.state.value!!.crop.copy(zoom = 1.5f, panX = .12f))
        m.preview()
        runCurrent()
        assertEquals(CoverStep.PREVIEW, m.state.value?.step)
        assertEquals(0, f.uploadCalls.get())
    }

    @Test fun retryAfterAcceptanceOnlyPollsAndVerifiesTheOwner() = runCase { m ->
        preview(m)
        f.statusResult = CatalogResult.NetworkError
        m.save("id")
        m.save("id")
        runCurrent()
        assertEquals(CoverStep.FAILED, m.state.value?.step)
        assertEquals(1.5f, m.state.value?.crop?.zoom)
        assertEquals("old", m.state.value?.owner?.bannerUrl)
        assertEquals(0, f.profileCalls.get())
        f.statusResult = CatalogResult.Ready(ProfilePhotoUpload(f.uploadId, ProfilePhotoStatus.READY))
        f.profileFailure = CatalogResult.NetworkError
        m.save("id")
        runCurrent()
        assertEquals(CoverStep.FAILED, m.state.value?.step)
        f.profileFailure = null
        f.profile = f.profile.copy(bannerUrl = "new")
        m.save("id")
        runCurrent()
        assertEquals(1, f.uploadCalls.get())
        assertEquals(2, f.statusCalls.get())
        assertEquals(f.profile, m.state.value?.confirmed)
        assertNull(m.state.value?.source)
    }

    @Test fun uncertainAdmissionDoesNotReplayPostOrClaimAnEarlierCover() = runCase { m ->
        preview(m)
        f.uploadResult = CatalogResult.NetworkError
        repeat(2) { m.save("en"); runCurrent() }
        assertEquals(CoverIssue.UNCERTAIN, m.state.value?.issue)
        assertNull(m.state.value?.confirmed)
        assertEquals(1, f.uploadCalls.get())
    }

    @Test fun changedIdentityCannotApplyAnAcceptedUpload() = runCase { m ->
        preview(m)
        f.beforeStatus = { f.base.identityState.value = TravelerIdentityView(generation = epoch + 1) }
        m.save("id")
        advanceUntilIdle()
        assertNull(m.state.value)
        assertEquals(0, f.profileCalls.get())
    }

    @Test fun explicitRemovalAndCancellationNeverChangeAvatar() = runCase { m ->
        m.confirmRemoval()
        m.back()
        assertEquals(0, deletes)
        m.confirmRemoval()
        m.save("id")
        m.save("id")
        runCurrent()
        assertEquals(1, deletes)
        assertEquals("avatar", m.state.value?.confirmed?.avatarUrl)
        assertNull(m.state.value?.confirmed?.bannerUrl)
        m.clear()
        assertNull(m.state.value)
    }

    @Test fun timeoutThenFailureKeepsTheCropAndNeverDuplicatesTheWrite() = runCase { m ->
        preview(m)
        m.save("id")
        advanceUntilIdle()
        assertEquals(CoverIssue.PROCESSING, m.state.value?.issue)
        f.statusResult = CatalogResult.Ready(ProfilePhotoUpload(f.uploadId, ProfilePhotoStatus.FAILED))
        m.save("id")
        runCurrent()
        assertEquals(CoverIssue.REJECTED, m.state.value?.issue)
        m.back()
        m.back()
        assertSame(source, m.state.value?.source)
        assertEquals(.12f, m.state.value?.crop?.panX)
        assertEquals(1, f.uploadCalls.get())
    }
}
