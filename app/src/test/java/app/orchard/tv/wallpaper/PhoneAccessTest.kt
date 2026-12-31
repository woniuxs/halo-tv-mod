package app.orchard.tv.wallpaper

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PhoneAccessTest {
    @Test fun explicitResetOnlyAndNextStartKeepTheReplacement() {
        val ctx = RuntimeEnvironment.getApplication()
        val initial = PhoneAccess.token(ctx)
        assertTrue(PhoneServer.resetPhoneLink(ctx))
        val replacement = PhoneAccess.token(ctx)
        assertNotEquals(initial, replacement)
        assertEquals(8, replacement.length)
        assertEquals(replacement, PhoneAccess.token(ctx))
    }

    @Test fun legacyLinkSurvivesAndLongLinksMigrateOnlyOnce() {
        val ctx = RuntimeEnvironment.getApplication()
        val prefs = ctx.getSharedPreferences("phone_page", 0)
        prefs.edit().putString("token", "abcd2345").commit()
        assertEquals("abcd2345", PhoneAccess.token(ctx))
        for (length in listOf(22, 28)) {
            prefs.edit().putString("token", "b".repeat(length)).commit()
            val token = PhoneAccess.token(ctx)
            assertTrue(token.matches(Regex("[abcdefghjkmnpqrstuvwxyz23456789]{8}")))
            assertEquals(token, prefs.getString("token", null))
            assertEquals(token, PhoneAccess.token(ctx))
        }
    }

    @Test fun televisionFitsWholeQrModulesAndWhiteBorder() {
        assertEquals(145, PhoneAccess.qrSide(29 * 8, 206))
        assertEquals(116, PhoneAccess.qrSide(29 * 8, 156))
    }
}
