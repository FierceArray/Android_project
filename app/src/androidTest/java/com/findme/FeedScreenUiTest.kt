package com.findme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.findme.ui.theme.FindMeTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FeedScreenUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testFoundItem = LostItem(
        id = "found_ui_1",
        type = ItemType.FOUND,
        category = "Найдена электроника",
        description = "Смартфон у метро Бауманская",
        location = "Район ст. м. Бауманская",
        createdAtMillis = 1_762_516_800_000L,
        ownerEmail = "a.smirnov@mephi.ru",
        isMine = false,
        isVerified = true,
        iconType = IconCategory.ELECTRONICS
    )

    @Test
    fun showsErrorAndRetryButtonWhenNetworkFails() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val expectedError = context.getString(R.string.error_network)

        composeRule.setContent {
            FindMeTheme(dynamicColor = false) {
                FeedListPane(
                    state = MainUiState(
                        selectedRole = AppRole.LOST_SOMETHING,
                        feedState = FeedState.Error(NetworkError.Unavailable)
                    ),
                    onAction = {},
                    onItemClick = {},
                    onShareItem = {}
                )
            }
        }

        composeRule.onNodeWithText(expectedError).assertIsDisplayed()
        composeRule.onNodeWithTag("retry_button").assertIsDisplayed()
    }

    @Test
    fun retryClickTransitionsFromErrorToContentAndSelectsItem() {
        var clickedItemId: String? = null
        var currentFeed by mutableStateOf<FeedState>(FeedState.Error(NetworkError.Unavailable))

        composeRule.setContent {
            FindMeTheme(dynamicColor = false) {
                FeedListPane(
                    state = MainUiState(
                        selectedRole = AppRole.LOST_SOMETHING,
                        feedState = currentFeed
                    ),
                    onAction = { action ->
                        if (action is MainAction.RetryLoad) {
                            currentFeed = FeedState.Content(items = listOf(testFoundItem))
                        }
                    },
                    onItemClick = { clickedItemId = it.id },
                    onShareItem = {}
                )
            }
        }

        composeRule.onNodeWithTag("retry_button").performClick()
        composeRule.onNodeWithText("Найдена электроника").assertIsDisplayed()
        composeRule.onNodeWithText("Найдена электроника").performClick()

        assertEquals("found_ui_1", clickedItemId)
    }

    @Test
    fun retryButtonAndBackIconMeetAccessibilityRequirements() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val backContentDescription = context.getString(R.string.cd_back)

        composeRule.setContent {
            FindMeTheme(dynamicColor = false) {
                FeedListPane(
                    state = MainUiState(
                        selectedRole = AppRole.LOST_SOMETHING,
                        feedState = FeedState.Error(NetworkError.Unavailable)
                    ),
                    onAction = {},
                    onItemClick = {},
                    onShareItem = {}
                )
            }
        }

        composeRule.onNodeWithContentDescription(backContentDescription).assertExists()
        composeRule.onNodeWithTag("retry_button")
            .assertHasClickAction()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
    }
}