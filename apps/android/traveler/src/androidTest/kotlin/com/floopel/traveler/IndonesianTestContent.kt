package com.floopel.traveler

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import android.os.LocaleList
import org.junit.rules.ExternalResource

/** Keep localized copy assertions reproducible on both English and Indonesian test devices. */
internal class IndonesianLocaleRule : ExternalResource() {
    private lateinit var previous: LocaleList
    override fun before() { previous = LocaleList.getDefault() }
    override fun after() { LocaleList.setDefault(previous) }
}

@Composable
internal fun IndonesianTestContent(content: @Composable () -> Unit) {
    // Android can reset the process locale while launching the test Activity.
    // Compose Text reads LocaleList.getDefault(), not only LocalConfiguration.
    val locales = LocaleList.forLanguageTags("id-ID")
    if (LocaleList.getDefault() != locales) LocaleList.setDefault(locales)
    val configuration = Configuration(LocalConfiguration.current).apply { setLocales(locales) }
    CompositionLocalProvider(LocalConfiguration provides configuration, content = content)
}
