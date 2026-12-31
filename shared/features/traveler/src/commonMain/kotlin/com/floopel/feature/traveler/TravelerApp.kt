package com.floopel.feature.traveler

import com.floopel.feature.traveler.presentation.LocalSheetBackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import com.floopel.feature.traveler.links.TravelerPublicLinks
import com.floopel.feature.traveler.links.TravelerIncomingLink
import com.floopel.core.designsystem.theme.FloopelTheme
import com.floopel.core.designsystem.component.LocalFloopelPressMotion
import com.floopel.core.model.AppProduct
import com.floopel.feature.traveler.presentation.LocalTravelerReduceMotion
import com.floopel.feature.traveler.presentation.TravelerRoot
import com.floopel.feature.traveler.presentation.SystemAvailabilityGate
import com.floopel.feature.traveler.domain.model.TravelerImage
import com.floopel.feature.traveler.domain.model.ProfilePhotoSelection
import com.floopel.feature.traveler.domain.repository.ProfilePhotoCropper
import com.floopel.feature.traveler.domain.repository.TripBannerCropper
import com.floopel.feature.traveler.domain.repository.TravelerDeviceNotifications
import com.floopel.feature.traveler.domain.repository.TravelerPushTap

/** Native hosts supply their retained runtime and platform effects; UI stays in commonMain. */
@Composable
fun TravelerApp(runtime: TravelerRuntime, share: (String) -> Unit,
    googleSignIn: (suspend (nonce: String) -> String?)? = null,
    photoPicker: (suspend () -> TravelerImage?)? = null,
    startupSurface: ((Boolean) -> Unit)? = null,
    language: String = "id",
    selectLanguage: ((String) -> Unit)? = null,
    profilePhotoPicker: (suspend () -> ProfilePhotoSelection?)? = null,
    profilePhotoCropper: ProfilePhotoCropper? = null,
    photoWindowStyle: @Composable (Boolean) -> Unit = {},
    mapRenderer: TravelerMapRenderer? = null,
    mapLocation: (suspend () -> com.floopel.feature.traveler.domain.model.GeoPoint?)? = null,
    mapLocationStatus: () -> TravelerMapLocationStatus = { TravelerMapLocationStatus.UNAVAILABLE },
    bannerCropper: TripBannerCropper? = null,
    publicWebOrigin: String = "",
    incomingLink: TravelerIncomingLink? = null,
    onLinkConsumed: (Long) -> Unit = {},
    openUpdate: (String) -> Boolean = { false },
    deviceNotifications: TravelerDeviceNotifications? = null,
    pushTap: TravelerPushTap? = null,
    onPushConsumed: (Long) -> Unit = {},
    reduceMotion: Boolean = true,
    copyPrivateLink: ((String) -> Boolean)? = null,
    automaticMapLocation: (suspend () -> com.floopel.feature.traveler.domain.model.GeoPoint?)? = mapLocation,
    backHandler: @Composable (Boolean, () -> Unit) -> Unit) {
    val publicLinks = remember(publicWebOrigin) { TravelerPublicLinks(publicWebOrigin) }
    FloopelTheme(product = AppProduct.TRAVELER) {
        CompositionLocalProvider(
            LocalTravelerReduceMotion provides reduceMotion,
            LocalFloopelPressMotion provides !reduceMotion,
            LocalSheetBackHandler provides backHandler,
        ) {
            SystemAvailabilityGate(runtime, backHandler, openUpdate) { blocked ->
                TravelerRoot(runtime, share, googleSignIn, photoPicker, startupSurface, language, selectLanguage,
                    profilePhotoPicker, profilePhotoCropper, photoWindowStyle, mapRenderer, mapLocation, mapLocationStatus, bannerCropper,
                    publicLinks, incomingLink.takeUnless { blocked }, onLinkConsumed, deviceNotifications, pushTap.takeUnless { blocked }, onPushConsumed, reduceMotion,
                    copyPrivateLink, automaticMapLocation, { enabled, back -> backHandler(enabled && !blocked, back) })
            }
        }
    }
}
