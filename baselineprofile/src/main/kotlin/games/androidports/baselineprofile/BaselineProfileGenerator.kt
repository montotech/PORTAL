package games.androidports.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Run with: ./gradlew :app:generateBaselineProfile (a device or handheld connected over USB / Wi-Fi debugging). */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() = rule.collect(
        packageName = TARGET_PACKAGE,
        // The default is up to 15 repeats of the walkthrough; a few are plenty for an app this size.
        maxIterations = 4,
        stableIterations = 2,
        // Also used to lay out the startup code together in the dex files (dexLayoutOptimization in :app).
        includeInStartupProfile = true,
    ) {
        pressHome()
        startActivityAndWait()
        portalJourney()
    }
}
