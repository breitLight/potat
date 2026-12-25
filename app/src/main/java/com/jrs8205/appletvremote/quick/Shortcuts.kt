package com.jrs8205.appletvremote.quick

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.jrs8205.appletvremote.R
import com.jrs8205.appletvremote.control.AppLibrary
import com.jrs8205.appletvremote.control.RemoteAction
import com.jrs8205.appletvremote.control.TvApp
import com.jrs8205.appletvremote.data.AppIcon
import com.jrs8205.appletvremote.voice.VoiceActivity

/** Shortcuts can only open activities, so this one passes the request on and is gone before it is drawn. */
class ShortcutActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra(QuickControl.EXTRA_APP_ID)
        if (id != null) startActivity(OpenActivity.intent(this, id)) else QuickControl.start(this, action = RemoteAction.fromName(intent.getStringExtra(QuickControl.EXTRA_ACTION)))
        finish()
    }
}

/** The menu that opens on a long press of the app icon, and app launchers pinned to the home screen. */
object Shortcuts {

    private const val APPS_IN_MENU = 2

    fun publish(context: Context, library: AppLibrary) {
        val shortcuts = buildList {
            add(
                shortcut(context, "play_pause", context.getString(R.string.cd_play_pause), IconCompat.createWithResource(context, R.drawable.ic_shortcut_play_pause))
                    .setIntent(actionIntent(context).putExtra(QuickControl.EXTRA_ACTION, RemoteAction.PLAY_PAUSE.name)).setRank(0).build(),
            )
            add(
                shortcut(context, "voice", context.getString(R.string.cd_voice), IconCompat.createWithResource(context, R.drawable.ic_shortcut_mic))
                    .setIntent(Intent(context, VoiceActivity::class.java).setAction(Intent.ACTION_VIEW)).setRank(1).build(),
            )
            library.quickPicks(APPS_IN_MENU).forEachIndexed { index, app -> add(appShortcut(context, app).setRank(2 + index).build()) }
        }
        ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
    }

    /** Asks the launcher to add an icon that opens [app] on the TV; false when the launcher cannot. */
    fun pin(context: Context, app: TvApp): Boolean = pin(context, appShortcut(context, app))

    /** The same for an icon that asks what to look for in [app]. */
    fun pinSearch(context: Context, app: TvApp): Boolean = pin(context, searchShortcut(context, app))

    private fun pin(context: Context, shortcut: ShortcutInfoCompat.Builder): Boolean =
        ShortcutManagerCompat.isRequestPinShortcutSupported(context) && ShortcutManagerCompat.requestPinShortcut(context, shortcut.build(), null)

    private fun searchShortcut(context: Context, app: TvApp) =
        shortcut(context, "search:${app.id}", context.getString(R.string.app_search, app.name), IconCompat.createWithResource(context, R.drawable.ic_shortcut_search))
            .setIntent(SearchActivity.intent(context, app))

    private fun appShortcut(context: Context, app: TvApp) = shortcut(context, "app:${app.id}", app.name, letterIcon(app.name))
        .setIntent(actionIntent(context).putExtra(QuickControl.EXTRA_APP_ID, app.id))

    private fun shortcut(context: Context, id: String, label: String, icon: IconCompat) =
        ShortcutInfoCompat.Builder(context, id).setShortLabel(label).setIcon(icon).setActivity(AppIcon.current(context).component(context))

    private fun actionIntent(context: Context) =
        Intent(context, ShortcutActivity::class.java).setAction(Intent.ACTION_VIEW).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

    /** The TV does not hand out app icons, so an app gets its first letter on a colour derived from its name. */
    private fun letterIcon(name: String): IconCompat {
        val size = 216
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.HSVToColor(floatArrayOf(hue(name), 0.55f, 0.55f)))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = size * 0.38f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        val baseline = size / 2f - (paint.ascent() + paint.descent()) / 2f
        canvas.drawText(name.take(1).uppercase(), size / 2f, baseline, paint)
        return IconCompat.createWithAdaptiveBitmap(bitmap)
    }

    fun hue(name: String): Float = Math.floorMod(name.hashCode(), 360).toFloat()
}
