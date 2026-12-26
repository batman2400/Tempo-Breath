package lk.fade.tempobreath

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class HomeHeadingTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun homeHeadingIsDisplayedOnLaunchAndAfterWelcome() {
        composeRule
            .onNode(hasText("TempoBreath") and isHeading())
            .assertIsDisplayed()

        // If on S01 Welcome on fresh launch, continue to S02 Home and verify heading there too.
        val continueNodes = composeRule.onAllNodes(hasText("Continue")).fetchSemanticsNodes()
        if (continueNodes.isNotEmpty()) {
            composeRule.onNodeWithText("Continue").performClick()
            composeRule
                .onNode(hasText("TempoBreath") and isHeading())
                .assertIsDisplayed()
            composeRule.onNodeWithText("Start Run/Walk").assertIsDisplayed()
        }
    }
}
