package app.kuroiru.client

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.kuroiru.client.data.*
import coil3.SingletonImageLoader
import coil3.request.crossfade
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Walks the app against the real site and saves screenshots. Opt in with KUROIRU_LIVE=1. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "de-rDE-w411dp-h891dp-xhdpi")
class LiveScreensTest {
    companion object {
        // Robolectric's native library sometimes fails to find these on first use and aborts the JVM.
        init {
            for (t in listOf("", "Byte", "Char", "Short", "Int", "Long", "Float", "Double")) Class.forName("java.nio.${t}Buffer")
        }
    }

    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun optIn() {
        assumeTrue(System.getenv("KUROIRU_LIVE") == "1")
        System.setProperty("roborazzi.test.record", "true")
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun shot(name: String) {
        repeat(12) { Thread.sleep(250); rule.mainClock.advanceTimeBy(300); rule.waitForIdle() }
        captureScreenRoboImage("build/shots/$name.png")
    }

    private fun wait(text: String) = rule.waitUntil(20_000) {
        Thread.sleep(50)
        rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun tab(text: String) = rule.onNode(hasText(text) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))

    @Test fun walk() {
        val app = RuntimeEnvironment.getApplication() as App
        app.library.put(Entry(63382, Kind.ANIME, "Nia Liston: The Merciless Maiden", "/webp/1000/159223.webp", Status.WATCHING, 9, 25, 8))
        val now = System.currentTimeMillis() / 1000
        app.library.put(Entry(21, Kind.ANIME, "One Piece", "/webp/1244/138851.webp", Status.WATCHING, 1156, null, airs = Airs(1180, now + 4 * 86_400)))
        app.library.put(Entry(9001, Kind.ANIME, "A title without a date", null, Status.WATCHING, 0, null, airs = Airs()))
        app.library.put(Entry(9002, Kind.ANIME, "A finished title", null, Status.WATCHING, 8, 12, airs = Airs(12, finished = true)))
        app.library.put(Entry(9003, Kind.ANIME, "A watched title", null, Status.WATCHING, 12, 12, airs = Airs(12, finished = true)))
        app.library.put(Entry(2, Kind.MANGA, "Berserk", "/img/manga/1/157897.jpg", Status.WATCHING, 120, null, 10))
        // Crossfade runs on the real clock, which the test clock does not follow.
        SingletonImageLoader.setUnsafe(app.newImageLoader(app).newBuilder().crossfade(false).build())
        rule.setContent { KuroiruApp(app.api, app.library, app.sync) }

        wait("Weiterschauen"); shot("1-home")
        rule.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("Anime entdecken"))).performScrollToIndex(3); shot("1b-home-liste")
        rule.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("Bereit zum Bingen", substring = true))).performScrollToIndex(7); shot("2-home-trends")
        tab("Kalender").performClick(); wait("Heute"); shot("3-kalender-heute");
        tab("Entdecken").performClick(); shot("4-entdecken")
        rule.onNode(hasSetTextAction()).performTextInput("apothecary"); wait("Kusuriya"); shot("5-suche")
        rule.onAllNodesWithText("Kusuriya no Hitorigoto 3rd Season")[0].performClick(); wait("Handlung"); shot("6-detail")
        rule.onNodeWithText("Zur Liste").performClick(); wait("Schaue ich"); rule.onNodeWithText("Schaue ich").performClick(); shot("7-liste-bearbeiten")
        rule.runOnUiThread { (org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.activity.ComponentDialog).onBackPressedDispatcher.onBackPressed() }; shot("7b")
        rule.onNodeWithText("Reihe").performClick(); shot("8-reihe")
        rule.onNodeWithText("Musik & Links").performClick(); shot("9-musik")
        rule.onNodeWithContentDescription("Zurück").performClick(); rule.onNodeWithText("Meine Liste").performClick(); shot("10-meine-liste")
        tab("Entdecken").performClick(); rule.onNodeWithContentDescription("Leeren").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Seasons").performClick(); wait("Titel"); shot("11-season")
    }
}
