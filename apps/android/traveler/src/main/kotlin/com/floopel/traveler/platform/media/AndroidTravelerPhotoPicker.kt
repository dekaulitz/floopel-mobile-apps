package com.floopel.traveler.platform.media

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.floopel.feature.traveler.domain.model.TravelerImage
import com.floopel.feature.traveler.domain.model.ProfilePhotoSelection
import com.floopel.feature.traveler.domain.repository.ProfilePhotoSelectionReader
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Activity owns the launcher; the retained runtime never keeps a URI or Activity reference. */
class AndroidTravelerPhotoPicker(private val activity: ComponentActivity,
    private val profileReader: ProfilePhotoSelectionReader = AndroidProfilePhotoReader(activity.contentResolver),
    registry: ActivityResultRegistry = activity.activityResultRegistry) {
    private var pending: CancellableContinuation<Uri?>? = null
    private var outstanding = false
    private fun onSelected(uri: Uri?) {
        val continuation = pending
        pending = null
        outstanding = false
        if (continuation?.isActive == true) continuation.resume(uri)
    }
    // This receiver is ComponentActivity 1.12.4, with the resolved Fragment 1.5.7.
    @android.annotation.SuppressLint("InvalidFragmentVersionForActivityResult")
    private val launcher = activity.registerForActivityResult(ActivityResultContracts.PickVisualMedia(), registry, ::onSelected)
    @android.annotation.SuppressLint("InvalidFragmentVersionForActivityResult")
    private val files = activity.registerForActivityResult(ActivityResultContracts.OpenDocument(), registry, ::onSelected)

    private fun launchImagePicker() {
        try {
            launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        } catch (failure: RuntimeException) {
            // Some devices advertise a photo picker that cannot actually be launched.
            // Falling back requires a new explicit selection, never broad storage access.
            if (failure !is ActivityNotFoundException && failure !is SecurityException) throw failure
            files.launch(arrayOf("image/jpeg", "image/png", "image/webp"))
        }
    }
    init {
        activity.lifecycle.addObserver(LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_DESTROY) { pending?.cancel(); pending = null }
        })
    }
    private suspend fun selectUri(): Uri? = withContext(Dispatchers.Main.immediate) {
            check(!outstanding && activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
            suspendCancellableCoroutine<Uri?> { continuation ->
                pending = continuation
                continuation.invokeOnCancellation { activity.runOnUiThread { if (pending === continuation) pending = null } }
                outstanding = true
                try { launchImagePicker() }
                catch (cause: Exception) {
                    outstanding = false
                    if (pending === continuation) pending = null
                    if (continuation.isActive) continuation.resumeWithException(cause)
                }
            }
        }
    suspend fun selectProfile(): ProfilePhotoSelection? = selectUri()?.let { profileReader.readSelection(it.toString()) }
    suspend fun select(): TravelerImage? {
        val uri = selectUri() ?: return null
        return withContext(Dispatchers.IO) {
            val resolver = activity.contentResolver
            val mime = resolver.getType(uri)
            require(mime in setOf("image/jpeg", "image/png", "image/webp"))
            val output = ByteArrayOutputStream()
            resolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    require(output.size() + count <= 5 * 1024 * 1024)
                    output.write(buffer, 0, count)
                }
            } ?: error("Image unavailable")
            TravelerImage(output.toByteArray(), requireNotNull(mime))
        }
    }
}
