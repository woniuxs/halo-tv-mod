package app.orchard.tv.system

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/** Play6 advertises an inert launcher activity. Only that exact component is skipped (#245). */
internal object XgimiPanel {
    val service = ComponentName("com.android.newsettings", "com.xgimi.newsettings.SettingService")
    private val placeholder = ComponentName("com.android.newsettings", "com.xgimi.newsettings.mock.MockActivity")
    const val MAIN = "Settings://com.xgimi.misckey.main/mainPage"

    fun isStub(component: ComponentName?) = component == placeholder
    fun isStub(pkg: String?, name: String?) = pkg == placeholder.packageName && name == placeholder.className

    fun intent(context: Context, page: String = MAIN): Intent? = runCatching {
        val intent = Intent("com.xgimi.settings.SETTINGS").setComponent(service)
            .putExtra("data", page).putExtra("packageName", "com.xgimi.misckey").putExtra("unlocked", false)
        val info = context.packageManager.resolveService(intent, 0)?.serviceInfo ?: return@runCatching null
        intent.takeIf { info.exported && info.enabled && info.applicationInfo.enabled &&
            (info.permission.isNullOrEmpty() ||
                context.checkCallingOrSelfPermission(info.permission) == PackageManager.PERMISSION_GRANTED) }
    }.getOrNull()
}
