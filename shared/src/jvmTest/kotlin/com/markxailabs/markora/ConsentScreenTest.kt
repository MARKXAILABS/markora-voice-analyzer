package com.markxailabs.markora

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import com.markxailabs.markora.ui.DarkColors
import com.markxailabs.markora.ui.LightColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ConsentScreenTest {
    @Test
    fun notAcceptedShowsOnlyTheNoticeAndOneButton() = runComposeUiTest {
        var accepts = 0
        setContent { App(consentAccepted = false, onAccept = { accepts++ }, content = { Text("main-screen-status") }) }

        onNodeWithText(AppConfig.APP_NAME, substring = true).assertExists()
        onNodeWithText("Recording consent.", substring = true).assertExists()
        onNodeWithText("main-screen-status").assertDoesNotExist()
        onNodeWithText("I understand").assertExists().performClick()
        waitForIdle()
        assertEquals(1, accepts)
    }

    @Test
    fun acceptedShowsMainScreenWithoutNotice() = runComposeUiTest {
        setContent { App(consentAccepted = true, onAccept = {}, content = { Text("main-screen-status") }) }

        onNodeWithText("main-screen-status").assertExists()
        onNodeWithText("I understand").assertDoesNotExist()
        onNodeWithText("Recording consent.", substring = true).assertDoesNotExist()
    }

    /** C-13: once consent is given the slot owns the whole main screen, inside the app theme (02-02). */
    @Test
    fun contentSlotOwnsTheMainScreen() = runComposeUiTest {
        var shown by mutableStateOf(true)
        var scheme: ColorScheme? = null
        setContent {
            App(consentAccepted = true, onAccept = {}) {
                scheme = MaterialTheme.colorScheme
                if (shown) {
                    Text(AppConfig.APP_NAME)
                    Text("x")
                }
            }
        }
        onNodeWithText(AppConfig.APP_NAME).assertExists()
        onNodeWithText("x").assertExists()
        // AppTheme's own scheme (light or dark per the system), never MaterialTheme's baseline.
        assertTrue(scheme?.surface in setOf(LightColors.surface, DarkColors.surface), "content is outside AppTheme")

        shown = false // an empty slot: App adds nothing of its own
        waitForIdle()
        onNodeWithText(AppConfig.APP_NAME, substring = true).assertDoesNotExist()
        onNodeWithText("Recording consent.", substring = true).assertDoesNotExist()
        onNodeWithText("I understand").assertDoesNotExist()
    }
}
