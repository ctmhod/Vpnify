package be.mygod.vpnhotspot

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The launch path, on a real (Robolectric) Android runtime: the activity is created, the first screen is composed and
 * painted, and the picture of it is saved so it can be looked at instead of guessed about.
 *
 * This is the check that was missing when the app was reported as a black screen: a crash while opening, or a screen
 * that never draws, fails here.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class StartupTest {

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun theAppOpensOnItsMainScreen() {
        rule.waitForIdle()
        // The two things that must be there whatever the state: the name at the top and the Settings button.
        rule.onNodeWithText("Vpnify").assertExists()
        rule.onNodeWithContentDescription("Settings").assertExists()
        // And the picture, for a person to look at rather than trust.
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        val out = File("build/outputs/screens").apply { mkdirs() }
        File(out, "first-screen.png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
