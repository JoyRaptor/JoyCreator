package cc.joycreator.joybrush.android.quicksketch

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Build

/**
 * W1-P032: the Settings row's switch. "On" means the notes entry (the activity-alias that answers CREATE_NOTE) is
 * enabled, and a "Quick sketch" app shortcut is offered. Off (the default) removes both, so the phone's notes
 * button never finds Joy Creator. Needs no permission.
 */
object QuickSketchSwitch {
    const val ALIAS = "cc.joycreator.joybrush.android.quicksketch.QuickSketchNote"
    private const val SHORTCUT_ID = "quick_sketch"

    private fun alias(context: Context) = ComponentName(context.packageName, ALIAS)

    fun isOn(context: Context): Boolean = try {
        context.packageManager.getComponentEnabledSetting(alias(context)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    } catch (e: Exception) { false }

    /** Returns false when the phone would not change it (nothing to tell the person; the row just stays as it was). */
    fun set(context: Context, on: Boolean): Boolean {
        val enable = QuickSketchPolicy.aliasShouldBeEnabled(on)
        return try {
            context.packageManager.setComponentEnabledSetting(alias(context),
                if (enable) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP)
            setShortcut(context, enable)
            true
        } catch (e: Exception) { false }
    }

    private fun setShortcut(context: Context, on: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return
        try {
            if (!on) { manager.removeDynamicShortcuts(listOf(SHORTCUT_ID)); return }
            val open = Intent(QuickSketchPolicy.ACTION_CREATE_NOTE)
                .setComponent(ComponentName(context.packageName, QuickSketchActivity::class.java.name))
            val shortcut = ShortcutInfo.Builder(context, SHORTCUT_ID)
                .setShortLabel("Quick sketch")
                .setLongLabel("Quick sketch")
                .setIcon(Icon.createWithResource(context, context.applicationInfo.icon))
                .setIntent(open)
                .build()
            manager.addDynamicShortcuts(listOf(shortcut))
        } catch (e: Exception) { /* a launcher that refuses a shortcut is not a problem for the person */ }
    }
}
