@file:OptIn(ExperimentalCoroutinesApi::class, ExperimentalTestApi::class)

package br.com.mundomagia.app

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.ext.junit.rules.ActivityScenarioRule
import java.io.File
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher

/*
 * Keeps the composition on the UI thread, as the real app does. The ui-test default (Unconfined) lets whoever
 * resumes a coroutine continue it, so a Room transaction could measure the screen on its own thread
 * ("performMeasureAndLayout called during measure layout"). Tests must create their rules here.
 */
internal fun screenRule(): ComposeContentTestRule = onScreen { createComposeRule(screenConfig(it)) }
internal fun emptyScreenRule(): ComposeTestRule = onScreen { createEmptyComposeRule(screenConfig(it)) }
internal inline fun <reified A : ComponentActivity> activityRule(): AndroidComposeTestRule<ActivityScenarioRule<A>, A> =
    // These journeys begin inside; the gates have their own test.
    onScreen { CastleGate.passed = true; createAndroidComposeRule<A>(screenConfig(it)) }

/** The library ends a test after one minute, too short for a whole journey on a slow emulator. Each wait has its own limit. */
internal fun screenConfig(dispatcher: TestDispatcher) = ComposeUiTestConfig(effectContext = dispatcher, testTimeout = 20.minutes)

internal inline fun <R : ComposeTestRule> onScreen(create: (TestDispatcher) -> R): R {
    val dispatcher = StandardTestDispatcher()
    return create(dispatcher).also { it.registerIdlingResource(PendingScreenWork(it, dispatcher)) }
}

/** What a person does to enter a place: on a low screen or with large letters the names are a list, so scroll first. */
internal fun ComposeTestRule.enter(text: String) {
    val door = hasText(text) and hasClickAction()
    if (onAllNodes(door and hasAnyAncestor(hasScrollAction())).fetchSemanticsNodes().isNotEmpty()) onNode(door).performScrollTo()
    onNode(door).assertIsDisplayed().performClick()
}

/**
 * Draws the window straight into a file. captureToImage waits at most two seconds for a new frame, too short
 * for a slow emulator, and a photo must not decide whether a journey passes.
 */
internal fun Activity.photo(name: String) {
    val screen = window.decorView
    val picture = Bitmap.createBitmap(screen.width, screen.height, Bitmap.Config.ARGB_8888)
    screen.draw(Canvas(picture))
    File(getExternalFilesDir(null) ?: return, name).outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
}

/**
 * The queued dispatcher only works when the clock moves, and waitForIdle does not know its queue. Without this,
 * a second tap could arrive before the first one was handled. Asked by Espresso on the UI thread.
 */
internal class PendingScreenWork(private val rule: ComposeTestRule, private val dispatcher: TestDispatcher) : IdlingResource {
    override val isIdleNow: Boolean
        get() {
            if (!rule.mainClock.autoAdvance) return true
            dispatcher.scheduler.runCurrent()
            return !Snapshot.current.hasPendingChanges() && Recomposer.runningRecomposers.value.none { it.hasPendingWork }
        }
}
