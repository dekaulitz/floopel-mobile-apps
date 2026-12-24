package com.floopel.feature.traveler.presentation.trip

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TripBannerCropper
import com.floopel.feature.traveler.presentation.TravelerRoute
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal data class TripBannerCropState(val image: TravelerImage? = null, val crop: TripBannerCrop = TripBannerCrop(),
    val title: String = "", val owner: TravelerRoute? = null, val generation: Long = -1,
    val applying: Boolean = false, val failure: Boolean = false, val previewReady: Boolean = false)

/** Foreground, in-memory crop intent. The owner guard is checked again before delivering any bytes. */
internal class TripBannerCropViewModel(private val cropper: TripBannerCropper) : ViewModel() {
    private val mutable = MutableStateFlow(TripBannerCropState())
    val state = mutable.asStateFlow()
    private var sequence = 0L
    private var work: Job? = null
    private var confirmed: ((TravelerImage) -> Unit)? = null
    fun open(image: TravelerImage, owner: TravelerRoute, generation: Long, title: String, confirmed: (TravelerImage) -> Unit) {
        cancel()
        this.confirmed = confirmed
        mutable.value = TripBannerCropState(image = image, owner = owner, generation = generation, title = title)
    }
    fun invalidate(owner: TravelerRoute, generation: Long) {
        if (state.value.image != null && (state.value.owner != owner || state.value.generation != generation)) cancel()
    }
    fun transform(crop: TripBannerCrop) {
        if (state.value.image != null && !state.value.applying) mutable.update { it.copy(crop = crop, failure = false) }
    }
    fun previewReady(ready: Boolean) { mutable.update { it.copy(previewReady = ready) } }
    fun previewFailed() { mutable.update { it.copy(failure = true, previewReady = false) } }
    fun cancel() {
        sequence++; work?.cancel(); work = null; confirmed = null
        mutable.value = TripBannerCropState()
    }
    fun apply() {
        val current = state.value
        val image = current.image ?: return
        if (current.applying || !current.previewReady) return
        val version = ++sequence
        mutable.update { it.copy(applying = true, failure = false) }
        work = viewModelScope.launch {
            try {
                val result = cropper.crop(image, current.crop)
                currentCoroutineContext().ensureActive()
                if (version != sequence) return@launch
                if (result is TripBannerCropResult.Ready) {
                    val deliver = confirmed
                    confirmed = null
                    mutable.value = TripBannerCropState()
                    deliver?.invoke(result.image)
                } else mutable.update { it.copy(applying = false, failure = true) }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                if (version == sequence) mutable.update { it.copy(applying = false, failure = true) }
            }
        }
    }
}
