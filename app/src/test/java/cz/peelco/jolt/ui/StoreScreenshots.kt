package cz.peelco.jolt.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cz.peelco.jolt.app.JoltApplication
import cz.peelco.jolt.app.MainActivity
import cz.peelco.jolt.domain.model.Alarm
import cz.peelco.jolt.domain.model.AlarmLocation
import cz.peelco.jolt.domain.model.DismissChallenge
import cz.peelco.jolt.domain.model.StimulusConfig
import cz.peelco.jolt.domain.model.StimulusKind
import cz.peelco.jolt.domain.model.Weekday
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlarmManager
import java.io.File
import java.util.UUID

/**
 * Renders the Google Play phone screenshots from the app against the mock
 * server and the fake wearable, in the dark theme the remote is designed
 * around. Skipped in a normal test run; `bundle exec fastlane screenshots`
 * runs it on the release variant, so no debug-only controls show, and writes
 * them into `fastlane/metadata/android/en-US/images/phoneScreenshots`.
 *
 * 360 × 640 dp at xxhdpi is 1080 × 1920 px, inside Play's 2:1 limit.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = SnapshotApplication::class, qualifiers = "w360dp-h640dp-night-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StoreScreenshots {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val container get() = ApplicationProvider.getApplicationContext<JoltApplication>().container
    private val directory = System.getProperty(DIRECTORY_PROPERTY)?.let(::File)

    @Before
    fun onlyWhenAsked() {
        assumeTrue("Set -PstoreScreenshotsDir to render store screenshots", directory != null)
        // A phone that has granted "Alarms & reminders", as most have.
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    private fun shoot(name: String) {
        compose.waitForIdle()
        // captureToImage() waits for a hardware redraw Robolectric never
        // does, so the window is drawn onto a software canvas instead.
        val bitmap =
            compose.runOnUiThread {
                val view = compose.activity.window.decorView
                Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
            }
        // JPEG: Play takes screenshots as JPEG or PNG without alpha.
        val file = File(directory!!.apply { mkdirs() }, "$name.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
    }

    @Test
    fun remote() {
        shoot("1_remote")
    }

    @Test
    fun device() {
        compose.onNodeWithText("More info ›").performClick()
        shoot("2_device")
    }

    @Test
    fun friends() {
        compose.onNodeWithTag("tab_friends").performClick()
        shoot("3_friends")
    }

    @Test
    fun poke() {
        compose.onNodeWithTag("tab_friends").performClick()
        compose.onNodeWithTag("friend_alice").performClick()
        shoot("4_poke")
    }

    @Test
    fun activity() {
        compose.onNodeWithTag("tab_friends").performClick()
        compose.onNodeWithText("Poke activity").performClick()
        shoot("5_activity")
    }

    @Test
    fun alarms() {
        runBlocking {
            container.alarms.save(
                Alarm(
                    UUID.randomUUID(),
                    AlarmLocation.DEVICE,
                    6,
                    30,
                    repeatDays = Weekday.entries.filter { it != Weekday.SATURDAY && it != Weekday.SUNDAY }.toSet(),
                    label = "Wake up",
                    stimulus = StimulusConfig(StimulusKind.VIBE, 70, 3),
                ),
            )
            container.alarms.save(
                Alarm(
                    UUID.randomUUID(),
                    AlarmLocation.PHONE,
                    7,
                    15,
                    repeatDays = Weekday.entries.toSet(),
                    label = "Up for real",
                    stimulus = StimulusConfig(StimulusKind.ZAP, 30, 1),
                    dismissChallenge = DismissChallenge.MATH_PUZZLE,
                ),
            )
            container.alarms.save(Alarm(UUID.randomUUID(), AlarmLocation.PHONE, 22, 0, isEnabled = false, label = "Bedtime"))
        }
        compose.onNodeWithTag("tab_alarms").performClick()
        shoot("6_alarms")
    }

    @Test
    fun settings() {
        compose.onNodeWithTag("tab_settings").performClick()
        shoot("7_settings")
    }

    private companion object {
        const val DIRECTORY_PROPERTY = "jolt.storeScreenshotsDir"
    }
}
