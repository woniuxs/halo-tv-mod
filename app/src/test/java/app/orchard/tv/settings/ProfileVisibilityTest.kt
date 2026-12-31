package app.orchard.tv.settings

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ProfileVisibilityTest {
    @Test fun editingAndTogglingKeepVisibilityAndTheSavedGreetingAcrossRestart() {
        val app = RuntimeEnvironment.getApplication()
        val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
        fun initialize() {
            ReflectionHelpers.setStaticField(AerialSettings::class.java, "started", false)
            AerialSettings.init(app)
        }
        prefs.edit().clear().putString("custom_greeting", "Hello TV")
            .putBoolean("use_custom_greeting", true).commit()
        try {
            initialize()
            assertTrue(AerialSettings.showHomeAvatar)
            AerialSettings.chooseShowHomeAvatar(false)
            assertTrue(AerialSettings.showHomeGreeting)
            AerialSettings.chooseShowHomeGreeting(false)
            AerialSettings.chooseCustomGreeting("See you tonight")

            initialize()
            assertFalse(AerialSettings.showHomeAvatar)
            assertFalse(AerialSettings.showHomeGreeting)
            AerialSettings.chooseShowHomeGreeting(true)
            assertFalse(AerialSettings.showHomeAvatar)
            assertTrue(AerialSettings.useCustomGreeting)
            assertEquals("See you tonight", AerialSettings.customGreeting)
        } finally {
            prefs.edit().clear().commit()
            initialize()
        }
    }
}
