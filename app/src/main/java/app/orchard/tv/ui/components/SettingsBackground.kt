package app.orchard.tv.ui.components

import android.app.Dialog
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import app.orchard.tv.ui.wallpaper.Day
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal fun Modifier.settingsBackground(corner: Dp = 0.dp): Modifier =
    background(if (corner.value == 0f) Day.backdrop else Day.panel, RoundedCornerShape(corner))

/** Keep the platform's input, navigation and dialog sizing while sharing the settings material. */
internal fun Dialog.applySettingsBackground() {
    HaloSettingsMaterial.styleDialog(this)
}
