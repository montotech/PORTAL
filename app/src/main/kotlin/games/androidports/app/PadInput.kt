package games.androidports.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * Glue between the activity (which sees raw controller input) and the Compose UI.
 */
object PadInput {
    /**
     * Bumped when the controller might have lost its way into the UI: a controller connected, the screen was locked and
     * unlocked, the window came back. The UI then makes sure something holds focus so the D-pad works again.
     */
    var wakeups by mutableIntStateOf(0)
        private set
    fun wake() { wakeups++ }

    /** Kept up to date by the UI: true while anything in the main window has focus. */
    @Volatile var uiHasFocus = false

    /**
     * Set while the right stick scrolls the page. The next D-pad press then starts from what's on screen instead of
     * jumping back to the highlighted item that may have scrolled away.
     */
    @Volatile var stickScrolled = false

    /**
     * Something on screen that wants the right stick for itself (the cover flow turns with stick circles). Gets the
     * stick position (-1..1 on each axis); returns true while it's using it, so the page doesn't scroll too.
     */
    @Volatile var rightStick: ((x: Float, y: Float) -> Boolean)? = null

    /**
     * Set while a Library flow view has the highlight: a fresh push counts as up/down once it's 40° or more off level
     * (instead of 45°). Once moving sideways, it takes a firm push past 52° to switch to up/down.
     */
    @Volatile var horizontalBias = false

    /** True while the right stick is scrolling the page: pull-to-refresh ignores that scrolling. */
    @Volatile var stickScrolling = false

    /** True while a finger is on the screen (set by the activity). Only then can a page be pulled down to refresh. */
    @Volatile var touching = false

    /** Scrolls the main page by this many pixels (positive = down) without moving the highlight. */
    var scrollPage: ((Float) -> Unit)? = null

    /** What the controller's Refresh button does on the current page (its own pull-to-refresh), if it has one. */
    var pageRefresh: (() -> Unit)? = null
}

/**
 * Put on the scrolling content inside a pull-to-refresh box: only a finger can pull it down to refresh. Scrolling past
 * the top any other way (right stick, D-pad moving the highlight, left stick) is used up here, so the refresh circle
 * never even starts to peek in. The Refresh button still refreshes.
 */
object StickNoRefresh : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
    override fun onPostScroll(consumed: androidx.compose.ui.geometry.Offset, available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource) =
        if (PadInput.stickScrolling || !PadInput.touching) available else androidx.compose.ui.geometry.Offset.Zero

    override suspend fun onPostFling(consumed: androidx.compose.ui.unit.Velocity, available: androidx.compose.ui.unit.Velocity) =
        if (!PadInput.touching && PadInput.stickScrolling) available else androidx.compose.ui.unit.Velocity.Zero
}
