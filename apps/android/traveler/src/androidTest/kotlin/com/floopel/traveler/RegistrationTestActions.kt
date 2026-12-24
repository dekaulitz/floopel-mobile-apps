package com.floopel.traveler

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule

/** The initial year page follows the UTC clock, while the fixture date stays fixed. */
internal fun ComposeTestRule.chooseLeapDayBirthday() {
    onNodeWithTag("account-birthdate").performScrollTo().performClick()
    waitUntil(5_000) { onAllNodesWithTag("birthday-part-year").fetchSemanticsNodes().isNotEmpty() }
    var pages = 0
    while (onAllNodesWithTag("birthday-year-2000").fetchSemanticsNodes().isEmpty() && pages++ < 8) {
        onNodeWithTag("birthday-previous").performScrollTo().performClick()
    }
    onNodeWithTag("birthday-year-2000").performScrollTo().performClick()
    onNodeWithTag("birthday-month-2").performScrollTo().performClick()
    onNodeWithTag("birthday-date-2000-02-29").performScrollTo().performClick()
    onNodeWithTag("birthday-apply").assertIsEnabled().performClick()
    onNodeWithTag("account-birthdate").assertTextContains("29 Februari 2000")
}
