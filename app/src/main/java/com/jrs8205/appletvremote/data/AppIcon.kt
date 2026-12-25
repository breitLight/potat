package com.jrs8205.appletvremote.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.jrs8205.appletvremote.R

/** The app's icon on the home screen. Each is an entry of its own in the manifest, and Android itself remembers which one is on. */
enum class AppIcon(private val alias: String, val label: Int, val background: Int, val foreground: Int) {
    /** The default, still under the name of the one it replaced: with a new name it would vanish from home screens. */
    DUSK("Graphite", R.string.look_dusk, R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground),
    GRAPHITE("Dusk", R.string.look_graphite, R.drawable.ic_launcher_background_graphite, R.drawable.ic_launcher_foreground),
    ALUMINUM("Aluminum", R.string.look_aluminum, R.drawable.ic_launcher_background_aluminum, R.drawable.ic_launcher_foreground_aluminum),
    MIDNIGHT("Midnight", R.string.look_midnight, R.drawable.ic_launcher_background_midnight, R.drawable.ic_launcher_foreground_midnight),
    PINE("Pine", R.string.look_pine, R.drawable.ic_launcher_background_pine, R.drawable.ic_launcher_foreground_pine),
    BERRY("Berry", R.string.look_berry, R.drawable.ic_launcher_background_berry, R.drawable.ic_launcher_foreground_berry),
    ;

    // The package of the code, which differs from the app's own ID.
    fun component(context: Context) = ComponentName(context.packageName, "com.jrs8205.appletvremote.icon.$alias")

    companion object {
        fun current(context: Context): AppIcon = entries.firstOrNull {
            it != DUSK && context.packageManager.getComponentEnabledSetting(it.component(context)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } ?: DUSK

        fun choose(context: Context, icon: AppIcon) {
            fun set(which: AppIcon, state: Int) = context.packageManager.setComponentEnabledSetting(which.component(context), state, PackageManager.DONT_KILL_APP)
            // The new one first, so that the app is never without an icon.
            set(icon, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
            entries.filter { it != icon }.forEach { set(it, PackageManager.COMPONENT_ENABLED_STATE_DISABLED) }
        }
    }
}
