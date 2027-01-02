package com.floopel.feature.traveler.presentation.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.time.Clock

internal enum class CoverStep { MENU, SELECTED, CROP, PREVIEW, REMOVE, SAVING, FAILED, DONE }
internal enum class CoverIssue { IMAGE, CONSENT, NETWORK, PROCESSING, UNCERTAIN, REJECTED }

internal data class ProfileCoverState(
    val generation: Long,
    val owner: PersonalProfile,
    val step: CoverStep = CoverStep.MENU,
    val source: TravelerImage? = null,
    val crop: TripBannerCrop = TripBannerCrop(aspectRatio = 400f / 164f),
    val prepared: TravelerImage? = null,
    val previewReady: Boolean = false,
    val removing: Boolean = false,
    val working: Boolean = false,
    val issue: CoverIssue? = null,
    val confirmed: PersonalProfile? = null,
)

/** The draft lives only in memory. After 202 we retry reads, never the upload. */
internal class ProfileCoverViewModel(
    private val covers: TravelerProfileBannerRepository,
    private val account: TravelerAccountRepository,
    private val legal: TravelerLegalRepository,
    private val identity: TravelerIdentity,
    private val cropper: TripBannerCropper,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val mutable = MutableStateFlow<ProfileCoverState?>(null)
    val state = mutable.asStateFlow()
    private var operation: Job? = null
    private var uploadId: String? = null
    private var verifyOnly = false
    private var uncertain = false
    private var submittedCrop: TripBannerCrop? = null
    private var retryAt = 0L

    fun open(owner: PersonalProfile, generation: Long) {
        if (mutable.value != null || generation != identity.generation) return
        mutable.value = ProfileCoverState(generation, owner)
    }

    fun clear() {
        operation?.cancel()
        operation = null
        resetRequest()
        mutable.value = null
    }

    private fun resetRequest() {
        uploadId = null
        submittedCrop = null
        verifyOnly = false
        uncertain = false
        retryAt = 0
    }

    private fun edit(change: (ProfileCoverState) -> ProfileCoverState) {
        val s = mutable.value ?: return
        if (!s.working && s.generation == identity.generation) mutable.value = change(s)
    }

    fun cancel() { if (mutable.value?.working == false) clear() }

    fun back() {
        if (mutable.value?.step == CoverStep.MENU) return cancel()
        edit { s ->
            when (s.step) {
                CoverStep.REMOVE, CoverStep.SELECTED -> {
                    resetRequest()
                    ProfileCoverState(s.generation, s.owner)
                }
                CoverStep.CROP -> s.copy(step = CoverStep.SELECTED, issue = null)
                CoverStep.PREVIEW -> s.copy(step = CoverStep.CROP, prepared = null, previewReady = false)
                CoverStep.FAILED -> s.copy(step = if (s.removing) CoverStep.REMOVE else CoverStep.PREVIEW, issue = null)
                else -> s
            }
        }
    }

    fun confirmRemoval() = edit { s ->
        if (s.step == CoverStep.MENU && s.owner.bannerUrl != null) s.copy(step = CoverStep.REMOVE, removing = true) else s
    }

    fun select(image: TravelerImage) = edit { s ->
        resetRequest()
        ProfileCoverState(s.generation, s.owner, CoverStep.SELECTED, source = image)
    }

    fun selectionFailed() = edit { it.copy(issue = CoverIssue.IMAGE) }
    fun adjust() = edit { if (it.step == CoverStep.SELECTED) it.copy(step = CoverStep.CROP, issue = null) else it }
    fun ready(loaded: Boolean) = edit { if (it.step == CoverStep.CROP) it.copy(previewReady = loaded) else it }
    fun transform(crop: TripBannerCrop) = edit {
        if (it.step == CoverStep.CROP && it.previewReady) it.copy(crop = crop, issue = null) else it
    }

    fun preview() {
        val s = mutable.value ?: return
        val image = s.source ?: return
        if (s.working || !s.previewReady || s.step != CoverStep.CROP || s.generation != identity.generation) return
        mutable.value = s.copy(working = true)
        operation = viewModelScope.launch {
            val output = try { withContext(worker) { cropper.crop(image, s.crop) } }
                catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { TripBannerCropResult.Invalid }
            ensureActive()
            if (identity.generation != s.generation) return@launch clear()
            mutable.value = if (output is TripBannerCropResult.Ready)
                s.copy(step = CoverStep.PREVIEW, prepared = output.image, issue = null)
            else s.copy(issue = CoverIssue.IMAGE)
        }
    }

    fun save(language: String) {
        val s = mutable.value ?: return
        if (s.working || s.generation != identity.generation || s.step !in setOf(CoverStep.PREVIEW, CoverStep.REMOVE, CoverStep.FAILED)) return
        if (!s.removing && s.prepared == null) return
        mutable.value = s.copy(step = CoverStep.SAVING, working = true, issue = null)
        operation = viewModelScope.launch {
            try {
                val issue = submit(s, language)
                ensureActive()
                if (identity.generation != s.generation) clear()
                else if (issue != null) mutable.value = s.copy(step = CoverStep.FAILED, issue = issue)
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) {
                ensureActive()
                if (identity.generation != s.generation) clear()
                else mutable.value = s.copy(step = CoverStep.FAILED, issue = if (uncertain) CoverIssue.UNCERTAIN else CoverIssue.NETWORK)
            }
        }
    }

    private suspend fun submit(s: ProfileCoverState, language: String): CoverIssue? {
        val epoch = s.generation
        fun now() = Clock.System.now().toEpochMilliseconds()
        fun failure(result: CatalogResult<*>): CoverIssue {
            retryAt = result.photoFailure(now()).retryAtMillis
            return if (uncertain) CoverIssue.UNCERTAIN else CoverIssue.NETWORK
        }
        if (now() < retryAt) return CoverIssue.NETWORK
        // A deliberate new composition replaces a pending cover only after another explicit Save.
        if (!s.removing && submittedCrop != null && submittedCrop != s.crop) resetRequest()
        if (uploadId == null && !verifyOnly) {
            val pending = withContext(worker) { legal.pending(language) }
            if (pending !is CatalogResult.Ready) return failure(pending)
            if (pending.value.isNotEmpty()) return CoverIssue.CONSENT
            if (identity.generation != epoch) return CoverIssue.NETWORK
            // A lost response cannot justify replaying an unkeyed write on Retry.
            verifyOnly = true
            uncertain = true
            if (!s.removing) submittedCrop = s.crop
            val result = if (s.removing) withContext(worker) { covers.removeBanner(epoch) }
            else withContext(worker) { covers.uploadBanner(requireNotNull(s.prepared), epoch) }
            if (result !is CatalogResult.Ready) {
                if (result is CatalogResult.HttpError && result.status in 400..499) {
                    verifyOnly = false
                    uncertain = false
                    if (result.status == 413 || result.status == 422) return CoverIssue.IMAGE
                }
                return failure(result)
            }
            uncertain = false
            if (!s.removing) {
                uploadId = (result.value as? ProfilePhotoUpload)?.id ?: return CoverIssue.UNCERTAIN
                verifyOnly = false
            }
        }
        val accepted = uploadId
        if (accepted != null && !verifyOnly) {
            for (attempt in 0 until 9) {
                if (attempt > 0) delay(minOf(2000L, 400L * attempt))
                if (identity.generation != epoch) return CoverIssue.NETWORK
                val result = withContext(worker) { covers.bannerStatus(accepted, epoch) }
                if (result !is CatalogResult.Ready) return failure(result)
                if (result.value.id != accepted) return CoverIssue.NETWORK
                when (result.value.status) {
                    ProfilePhotoStatus.PROCESSING -> continue
                    ProfilePhotoStatus.READY -> { verifyOnly = true; break }
                    ProfilePhotoStatus.FAILED -> { resetRequest(); return CoverIssue.REJECTED }
                }
            }
            if (!verifyOnly) return CoverIssue.PROCESSING
        }
        if (identity.generation != epoch) return CoverIssue.NETWORK
        val profile = withContext(worker) { account.profile() }
        if (profile !is CatalogResult.Ready) return failure(profile)
        val current = profile.value
        if (identity.generation != epoch || current.username != s.owner.username ||
            (s.owner.profileId != null && current.profileId != s.owner.profileId)) return CoverIssue.NETWORK
        if (s.removing != current.bannerUrl.isNullOrBlank() || (uncertain && !s.removing)) return CoverIssue.UNCERTAIN
        mutable.value = ProfileCoverState(epoch, current, CoverStep.DONE, confirmed = current)
        return null
    }
}
