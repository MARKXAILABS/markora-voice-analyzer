package com.markxailabs.markora

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ConsentScreenTest {
    @Test
    fun notAcceptedShowsOnlyTheNoticeAndOneButton() = runComposeUiTest {
        var accepts = 0
        setContent { App(consentAccepted = false, onAccept = { accepts++ }, status = "main-screen-status") }

        onNodeWithText(AppConfig.APP_NAME, substring = true).assertExists()
        onNodeWithText("Recording consent.", substring = true).assertExists()
        onNodeWithText("main-screen-status").assertDoesNotExist()
        onNodeWithText("I understand").assertExists().performClick()
        waitForIdle()
        assertEquals(1, accepts)
    }

    @Test
    fun acceptedShowsMainScreenWithoutNotice() = runComposeUiTest {
        setContent { App(consentAccepted = true, onAccept = {}, status = "main-screen-status") }

        onNodeWithText(AppConfig.APP_NAME).assertExists()
        onNodeWithText("main-screen-status").assertExists()
        onNodeWithText("I understand").assertDoesNotExist()
        onNodeWithText("Recording consent.", substring = true).assertDoesNotExist()
    }
}
