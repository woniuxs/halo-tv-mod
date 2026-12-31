package app.orchard.tv.lite

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class LitePhoneCardTest {
    @Test fun connectedSettingsAndMediaCardsDisplayTheAddressWithoutActions() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        try {
            Ui.init(activity)
            fun descendants(view: View): List<View> = listOf(view) + if (view is ViewGroup)
                (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()
            for (destination in listOf(PhoneDestination.Settings, PhoneDestination.Media)) {
                val card = LitePhoneCard(activity, destination = destination)
                val shown = "http://127.0.0.1:8790/abcd2345/"
                ReflectionHelpers.callInstanceMethod<Unit>(card, "renderLink",
                    ReflectionHelpers.ClassParameter.from(String::class.java, shown),
                    ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType, R.string.halo_phone_same_network))
                val views = descendants(card)
                assertTrue(views.any { it is TextView && it.text.toString() == shown })
                assertFalse(views.any { it is Chip })
            }
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
