package com.floopel.traveler.platform.media

import android.graphics.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TripBannerCropper
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.min
import kotlin.math.roundToInt

object AndroidTripBannerCropper : TripBannerCropper {
    override suspend fun crop(image: TravelerImage, crop: TripBannerCrop): TripBannerCropResult = withContext(Dispatchers.Default) {
        val allocations = mutableListOf<Bitmap>()
        try {
            ensureActive()
            val decoded = decodePhotoBitmap(image.bytes()).also(allocations::add)
            val window = bannerCropWindow(decoded.width.toFloat(), decoded.height.toFloat(), crop)
            val rotated = if (crop.quarterTurns == 0) decoded else Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height,
                Matrix().apply { postRotate(crop.quarterTurns * 90f) }, true).also(allocations::add)
            ensureActive()
            val width = min(window.width.roundToInt(), TripBannerPolicy.MaxOutputWidth).coerceAtLeast(1)
            val height = (width / TripBannerPolicy.AspectRatio).roundToInt().coerceAtLeast(1)
            val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also(allocations::add)
            result.setHasAlpha(rotated.hasAlpha())
            Canvas(result).apply {
                scale(width / window.width, height / window.height)
                translate(-window.left, -window.top)
                drawBitmap(rotated, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            }
            val png = image.mimeType == "image/png" || result.hasAlpha()
            val output = ByteArrayOutputStream()
            require(result.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 92, output))
            ensureActive()
            if (output.size() > 5 * 1024 * 1024) TripBannerCropResult.TooLarge
            else TripBannerCropResult.Ready(TravelerImage(output.toByteArray(), if (png) "image/png" else "image/jpeg"))
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: OutOfMemoryError) { TripBannerCropResult.ResourceLimited }
        catch (_: IOException) { TripBannerCropResult.Invalid }
        catch (_: IllegalArgumentException) { TripBannerCropResult.Invalid }
        finally { allocations.distinct().forEach { if (!it.isRecycled) it.recycle() } }
    }
}
