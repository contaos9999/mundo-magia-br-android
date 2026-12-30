@file:OptIn(ExperimentalCoroutinesApi::class, ExperimentalTestApi::class)

package br.com.mundomagia.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.IdlingResource
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.ext.junit.rules.ActivityScenarioRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher

/*
 * Keeps the composition on the UI thread, as the real app does. The ui-test default (Unconfined) lets whoever
 * resumes a coroutine continue it, so a Room transaction could measure the screen on its own thread
 * ("performMeasureAndLayout called during measure layout"). Tests must create their rules here.
 */
internal fun screenRule(): ComposeContentTestRule = onScreen { createComposeRule(it) }
internal fun emptyScreenRule(): ComposeTestRule = onScreen { createEmptyComposeRule(it) }
internal inline fun <reified A : ComponentActivity> activityRule(): AndroidComposeTestRule<ActivityScenarioRule<A>, A> =
    onScreen { createAndroidComposeRule<A>(it) }

internal inline fun <R : ComposeTestRule> onScreen(create: (TestDispatcher) -> R): R {
    val dispatcher = StandardTestDispatcher()
    return create(dispatcher).also { it.registerIdlingResource(PendingScreenWork(it, dispatcher)) }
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
