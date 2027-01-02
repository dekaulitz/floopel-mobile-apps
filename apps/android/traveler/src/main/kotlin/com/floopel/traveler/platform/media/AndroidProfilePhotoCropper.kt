package com.floopel.traveler.platform.media

import android.graphics.*
import androidx.core.graphics.scale
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.ProfilePhotoCropper
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.*

/** Bounded native decoding/export. Coordinates match the shared crop viewport, not screen pixels. */
object AndroidProfilePhotoCropper : ProfilePhotoCropper {
    override suspend fun crop(image: ProfilePhotoImage, crop: ProfilePhotoCrop): ProfilePhotoSelection = withContext(Dispatchers.Default) {
        val allocations = mutableListOf<Bitmap>()
        try {
            val bytes = image.bytes
            if (bytes.isEmpty() || image.mimeType !in ProfilePhotoPolicy.MimeTypes) return@withContext ProfilePhotoSelection.Invalid
            if (bytes.size > ProfilePhotoPolicy.MaxSourceBytes) return@withContext ProfilePhotoSelection.TooLarge
            ensureActive()
            val decoded = decodePhotoBitmap(bytes)
            allocations += decoded
            val rotated = if (crop.quarterTurns == 0) decoded else Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height,
                Matrix().apply { postRotate(crop.quarterTurns * 90f) }, true).also(allocations::add)
            ensureActive()
            val side = (min(rotated.width, rotated.height) / crop.zoom).roundToInt().coerceIn(1, min(rotated.width, rotated.height))
            val left = ((rotated.width - side) / 2f - crop.panX * side).roundToInt().coerceIn(0, rotated.width - side)
            val top = ((rotated.height - side) / 2f - crop.panY * side).roundToInt().coerceIn(0, rotated.height - side)
            val selected = Bitmap.createBitmap(rotated, left, top, side, side).also(allocations::add)
            val size = min(side, 1024)
            val result = selected.scale(size, size, true).also(allocations::add)
            val output = ByteArrayOutputStream()
            val png = image.mimeType == "image/png" || result.hasAlpha()
            require(result.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 90, output))
            ensureActive()
            if (output.size() > ProfilePhotoPolicy.MaxBytes) ProfilePhotoSelection.TooLarge
            else ProfilePhotoSelection.Loaded(ProfilePhotoImage(output.toByteArray(), if (png) "image/png" else "image/jpeg"))
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: OutOfMemoryError) { ProfilePhotoSelection.ResourceLimited }
        catch (_: IOException) { ProfilePhotoSelection.Invalid }
        catch (_: IllegalArgumentException) { ProfilePhotoSelection.Invalid }
        finally { allocations.distinct().forEach { if (!it.isRecycled) it.recycle() } }
    }

}
