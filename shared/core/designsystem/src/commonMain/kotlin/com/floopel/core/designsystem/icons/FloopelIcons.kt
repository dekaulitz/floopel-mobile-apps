package com.floopel.core.designsystem.icons

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.automirrored.rounded.RotateLeft
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.ContactPhone
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MailOutline
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Canonical rounded glyph catalog; auto-mirrored controls retain native RTL direction. */
object FloopelIcons {
    val RotateLeft = Icons.AutoMirrored.Rounded.RotateLeft
    val Image = Icons.Rounded.Image
    val ArrowBack = Icons.AutoMirrored.Rounded.ArrowBack
    val ChatBubbleOutline = Icons.Rounded.ChatBubbleOutline
    val CheckCircle = Icons.Rounded.CheckCircle
    val Check = Icons.Rounded.Check
    val ChevronRight = Icons.Rounded.ChevronRight
    val CalendarMonth = Icons.Rounded.CalendarMonth
    val AccountBalance = Icons.Rounded.AccountBalance
    val Close = Icons.Rounded.Close
    val CollectionsBookmark = Icons.Rounded.CollectionsBookmark
    val ContactPhone = Icons.Rounded.ContactPhone
    val DeleteOutline = Icons.Rounded.DeleteOutline
    val EmojiEvents = Icons.Rounded.EmojiEvents
    val WorkspacePremium = Icons.Rounded.WorkspacePremium
    val Explore = Icons.Rounded.Explore
    val Bookmark = Icons.Rounded.Bookmark
    val BookmarkBorder = Icons.Rounded.BookmarkBorder
    val Favorite = Icons.Rounded.Favorite
    val FavoriteBorder = Icons.Rounded.FavoriteBorder
    val Groups = Icons.Rounded.Groups
    val Home = Icons.Rounded.Home
    val Language = Icons.Rounded.Language
    val LocationCity = Icons.Rounded.LocationCity
    val Lock = Icons.Rounded.Lock
    val MailOutline = Icons.Rounded.MailOutline
    val Map = Icons.Rounded.Map
    val MoreVert = Icons.Rounded.MoreVert
    val MyLocation = Icons.Rounded.MyLocation
    val NearMe = Icons.Rounded.NearMe
    val NotificationsNone = Icons.Rounded.NotificationsNone
    val PersonOutline = Icons.Rounded.PersonOutline
    val Route = Icons.Rounded.Route
    val Search = Icons.Rounded.Search
    val Send = Icons.AutoMirrored.Rounded.Send
    val Settings = Icons.Rounded.Settings
    val Share = Icons.Rounded.Share
    val Shield = Icons.Rounded.Shield
    val Star = Icons.Rounded.Star
    val Visibility = Icons.Rounded.Visibility
    val VisibilityOff = Icons.Rounded.VisibilityOff

    /** A passport booklet replaces the unrelated compass previously used for Passport. */
    val Passport: ImageVector =
        ImageVector.Builder("Floopel.Passport", 24.dp, 24.dp, 24f, 24f)
            .apply {
                path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
                    moveTo(7f, 2f)
                    lineTo(18f, 2f)
                    quadTo(20f, 2f, 20f, 4f)
                    lineTo(20f, 20f)
                    quadTo(20f, 22f, 18f, 22f)
                    lineTo(7f, 22f)
                    quadTo(4f, 22f, 4f, 19f)
                    lineTo(4f, 5f)
                    quadTo(4f, 2f, 7f, 2f)
                    close()
                    moveTo(7f, 4f)
                    lineTo(8f, 4f)
                    lineTo(8f, 20f)
                    lineTo(7f, 20f)
                    close()
                    moveTo(14f, 6f)
                    curveTo(18f, 6f, 18f, 12f, 14f, 12f)
                    curveTo(10f, 12f, 10f, 6f, 14f, 6f)
                    close()
                    moveTo(11f, 15f)
                    lineTo(17f, 15f)
                    lineTo(17f, 17f)
                    lineTo(11f, 17f)
                    close()
                }
            }
            .build()
}
