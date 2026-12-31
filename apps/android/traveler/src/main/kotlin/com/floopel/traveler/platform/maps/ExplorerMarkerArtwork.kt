package com.floopel.traveler.platform.maps

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.PathParser
import androidx.core.graphics.withSave
import com.floopel.feature.traveler.ExplorerSpotMarker
import com.floopel.feature.traveler.domain.model.SpotMarkerStyle

// Floopel Traveler V2: qa/explorer-icons-v2/artwork.json, 24-unit paths, 2.1-unit stroke.
// Only local paths are parsed. A server category selects the artwork, never a URL or arbitrary SVG.
private class Artwork(val fill: Int, path: String) {
    val glyph: Path = PathParser.createPathFromPathData(path)
}

private val neutral = Artwork(0xFF586568.toInt(), "M12 6a5 5 0 1 0 0 10 5 5 0 0 0 0-10Z")
private val artwork = mapOf(
    "nature" to Artwork(0xFF177245.toInt(),
        "M5.8 18.2C-1 8.2 10 3.7 20.5 3.5C20.7 15.6 15 23 5.8 18.2ZM3 21L15.7 8.3M10 14H15"),
    "culture" to Artwork(0xFF7050A0.toInt(),
        "M10 20L22 9Q12-2 2 9L14 20M8 5L12 18L16 5"),
    "heritage" to Artwork(0xFFA95416.toInt(),
        "M2 21H22M4 21V13H20V21M6 13V9H18V13M9 9L12 3L15 9M10 21V17H14V21"),
    "landmark" to Artwork(0xFFB63E43.toInt(),
        "M3 21H19M6 21V17H16V21M8 17L9.5 7H12.5L14 17M11 7V2.5M18.5 4.5V9.5M16 7H21"),
    "food" to Artwork(0xFF956B08.toInt(),
        "M2 16H22L19 19H5ZM4 16C4 4 20 4 20 16M12 7V4M10 4H14"),
    "stay" to Artwork(0xFF445FAC.toInt(),
        "M3 20V13Q3 11 5 11H19Q21 11 21 13V20M3 16H21M5 11V6Q5 4 7 4H17Q19 4 19 6V11M12 8V11"),
    "viewpoint" to Artwork(0xFF0E7777.toInt(),
        "M2 14Q12 1 22 14Q12 27 2 14ZM15 14C15 18 9 18 9 14C9 10 15 10 15 14ZM12 2V4M4.5 4.5L6 6M19.5 4.5L18 6"),
    "activity-place" to Artwork(0xFF196CB0.toInt(),
        "M17 4.5C17 7.5 12.5 7.5 12.5 4.5C12.5 1.5 17 1.5 17 4.5ZM5 11L8 8H12L16 12H21M12 8L9.5 14L15 16.5L16 21M9.5 14L6 19H2.5"),
    "shopping" to Artwork(0xFFB93C70.toInt(),
        "M3 12V4.5Q3 3 4.5 3H12L21 12Q22 13 21 14L14 21Q13 22 12 21ZM10.1 8C10.1 10.8 5.9 10.8 5.9 8C5.9 5.2 10.1 5.2 10.1 8Z"),
    "community" to Artwork(0xFFA75022.toInt(),
        "M12 8C12 12.7 5 12.7 5 8C5 3.3 12 3.3 12 8ZM2 20C2 12 15 12 15 20M15.7 5C20.5 5.2 20.5 11 15.7 11M17.5 14.5Q22 15.3 22 20"),
    "transport-point" to Artwork(0xFF405E74.toInt(),
        "M5 18V7Q5 3 9 3H15Q19 3 19 7V18ZM5 11H19M2 8V11M22 8V11M8 18V21M16 18V21M8.5 14.5H9M15 14.5H15.5"),
    "wellness" to Artwork(0xFF59752B.toInt(),
        "M12 21C10 19 2 14 2 9C2 3.5 8 2 12 6.5C16 2 22 3.5 22 9C22 14 14 19 12 21ZM5 12H9L11 9L13.5 15L15.5 12H19"),
    "beach" to Artwork(0xFF147A62.toInt(),
        "M3 21Q12 17 21 21M10 19Q14 13 12 8M12 8Q6 3 2 10M12 8Q14 1 21 5M12 8Q20 6 22 13M12 8Q7 9 6 14M12 8Q11 3 7 2.5"),
    "mountain" to Artwork(0xFF526C96.toInt(),
        "M2 20L10 3L18 20ZM6.3 11L9 13L12 10M14.4 12L17.5 7L22 20H18"),
    "waterfall" to Artwork(0xFF247594.toInt(),
        "M2 4H13Q19 4 19 10V15M2 9H8V13Q8 18 4 19M9 4Q13 5 13 10V16M2 21Q5 18 9 20Q12 22 15 20Q19 18 22 21"),
    "lake" to Artwork(0xFF187776.toInt(),
        "M12 3V14H3L12 3ZM16 7L21 14H16M2 17.5H22L18 21H6Z"),
    "park" to Artwork(0xFF467D2C.toInt(),
        "M12 15C8 18 1 15 4 9C5 7 6 7 7 7C8 1 16 1 17 7C23 8 22 19 12 15ZM12 21V11M7 21H17"),
    "museum" to Artwork(0xFF865295.toInt(),
        "M8 3H16M10 3C10 8 6.5 9 6.5 13C6.5 17 10 17.5 10 21H14C14 17.5 17.5 17 17.5 13C17.5 9 14 8 14 3M8.5 8C1 5 1 14 6.5 14M15.5 8C23 5 23 14 17.5 14M7 12H17"),
    "religious-site" to Artwork(0xFF886923.toInt(),
        "M2 19L6.5 15L9.5 4Q12 1 12 5V15L7 21M22 19L17.5 15L14.5 4Q12 1 12 5M12 15L17 21M5 16.5L8.5 19.2M19 16.5L15.5 19.2"),
    "cafe" to Artwork(0xFF97551E.toInt(),
        "M3 9H16V14Q16 20 9.5 20Q3 20 3 14ZM16 10H18.5C23 10 23 16 18.5 16H16M7 6C5 4 8 4 7 2M12 6C10 4 13 4 12 2"),
)

internal fun categoryMarkerSize(selected: Boolean) = if (selected) 40f else 32f

/** Coordinates are in dp. The pin tip is one dp above the bottom of the bitmap. */
internal fun Canvas.drawCategoryMarker(center: Float, top: Float, spot: ExplorerSpotMarker, selected: Boolean) {
    // Apps 6.2 owns the category mapping. Slugs and local colors keep older servers usable.
    val slug = spot.categorySlug?.takeIf { it.isNotBlank() }
    val art = if (slug == null) neutral else artwork[spot.style?.iconKey] ?: artwork[slug] ?: neutral
    val tint = spot.style?.color?.takeIf { art !== neutral && SpotMarkerStyle.validColor(it) }?.let(Color::parseColor)
    val size = categoryMarkerSize(selected)
    val r = size * .41f
    val middle = size * .43f
    val base = middle + r * .93f
    val shape = Path().apply {
        moveTo(0f, size - 1f)
        lineTo(-size * .14f, base)
        cubicTo(-r * 1.45f, middle + r, -r * 1.35f, 1f, 0f, 1f)
        cubicTo(r * 1.35f, 1f, r * 1.45f, middle + r, size * .14f, base)
        close()
    }
    val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tint ?: art.fill }
    withSave {
        translate(center, top)
        drawPath(shape, brush)
        brush.style = Paint.Style.STROKE
        brush.color = if (selected) 0xFF253B40.toInt() else Color.WHITE
        brush.strokeWidth = if (selected) 2f else 1f
        drawPath(shape, brush)
        val glyph = size * .52f
        translate(-glyph / 2f, size * .14f)
        scale(glyph / 24f, glyph / 24f)
        brush.color = Color.WHITE
        brush.strokeWidth = 2.1f
        brush.strokeCap = Paint.Cap.ROUND
        brush.strokeJoin = Paint.Join.ROUND
        drawPath(art.glyph, brush)
    }
}
