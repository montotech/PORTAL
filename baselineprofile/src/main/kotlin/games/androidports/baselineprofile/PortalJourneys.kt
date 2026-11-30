package games.androidports.baselineprofile

import android.util.Log
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until

const val TARGET_PACKAGE = "games.portallauncher.app"

private const val TAG = "PortalJourney"

/**
 * Where each step writes what it found. It's a file on the device (logcat's buffer is too small to keep it through a
 * long run). Read it with:  adb pull /sdcard/Download/portal-journey.txt
 */
private const val NOTES = "/sdcard/Download/portal-journey.txt"

/** Tab names as the dock labels them (MainTab.title). */
private val TABS = listOf("Home", "Play", "Games", "Devices", "Compatibility", "User")

private val UNSAFE_IN_SHELL = Regex("[^A-Za-z0-9 _.,:=()/\\[\\]+-]")
private var started = false
private var dumps = 0

/**
 * What people do in PORTAL, so the code behind it lands in the profile: start up, look at every tab, scroll rails and
 * lists, open a game and come back, open Settings.
 *
 * Needs the app to have been opened once on the device with the first-run setup finished (this never clears its data),
 * and the catalog downloaded (so be online the first time).
 *
 * Every step says what it found in [NOTES]; when a step can't find what it taps, or at the start, it also lists what
 * is on screen, so a miss can be diagnosed instead of silently making a thinner profile.
 */
fun MacrobenchmarkScope.portalJourney() {
    if (!started) {
        started = true
        runCatching { device.executeShellCommand("rm -f $NOTES") }
    }
    note("journey start, display ${device.displayWidth}x${device.displayHeight}")

    // Cold start: wait for the dock (its icons are labelled with the tab names) to show up.
    val dock = device.wait(Until.hasObject(By.desc("Home")), 20_000) ?: false
    note("dock showing: $dock")
    pause(1500)
    dumpNodes("after start")

    for (tab in TABS) {
        val opened = openTab(tab)
        note("tab $tab opened=$opened, front package=${device.currentPackageName}")
        if (opened) scrollAround(tab)
    }

    // A game's page: tap a cover on the Games tab, look around, go back.
    if (openTab("Games")) {
        val w = device.displayWidth
        val h = device.displayHeight
        device.click((w * 0.22f).toInt(), (h * 0.42f).toInt())
        pause(1500)
        note("tapped a cover; front package=${device.currentPackageName}")
        scrollAround("game page")
        device.pressBack()
        pause(800)
    }

    // Settings (the ⋮ menu): a big screen with a lot of controls.
    val more = findByDescOrText("More")
    note("menu button found=${more != null}")
    if (more == null) dumpNodes("no More button")
    more?.click()
    pause(800)
    val settings = device.findObject(By.text("Settings"))
    note("settings entry found=${settings != null}")
    settings?.click()
    pause(1500)
    scrollAround("settings")
    device.pressBack()
    pause(800)
    note("journey end")
}

/**
 * A fixed pause instead of UiAutomator's waitForIdle: PORTAL's background and covers animate all the time, so "idle"
 * never comes and every waitForIdle sat out its full timeout, which made one run take hours.
 */
private fun pause(ms: Long) = Thread.sleep(ms)

/** One line to logcat and to [NOTES]. */
private fun MacrobenchmarkScope.note(msg: String) {
    Log.i(TAG, msg)
    val clean = UNSAFE_IN_SHELL.replace(msg, "_").take(300)
    runCatching { device.executeShellCommand("echo '$clean' >> $NOTES") }
}

private fun MacrobenchmarkScope.findByDescOrText(name: String): UiObject2? =
    device.findObject(By.desc(name)) ?: device.findObject(By.text(name))

private fun MacrobenchmarkScope.openTab(name: String): Boolean {
    val t = findByDescOrText(name)
    if (t == null) {
        dumpNodes("tab $name not found")
        return false
    }
    t.click()
    // Let the page's covers load and its first frames draw.
    pause(1500)
    return true
}

/** Flings whatever scrolls on this page down and back up, then sideways (rails and carousels). */
private fun MacrobenchmarkScope.scrollAround(where: String) {
    val list = device.findObject(By.scrollable(true))
    note("scroll on $where: scrollable found=${list != null}")
    if (list == null) return
    list.setGestureMargin(device.displayWidth / 8)
    runCatching { list.fling(Direction.DOWN); pause(500) }
    runCatching { list.fling(Direction.UP); pause(500) }
    runCatching { list.fling(Direction.RIGHT); pause(500) }
    runCatching { list.fling(Direction.LEFT); pause(500) }
}

/** Lists what PORTAL shows on screen (names, labels, where, whether it can be tapped), at most three times a run. */
private fun MacrobenchmarkScope.dumpNodes(why: String) {
    if (dumps >= 3) return
    dumps++
    note("SCREEN ($why), front package=${device.currentPackageName}")
    runCatching {
        device.findObjects(By.pkg(TARGET_PACKAGE)).take(80).forEach { n ->
            note("  node cls=${n.className} desc=${n.contentDescription} text=${n.text} click=${n.isClickable} scroll=${n.isScrollable} at=${n.visibleBounds}")
        }
    }
}
