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

    fun publish(context: Context, library: AppLibrary, onlyStarred: Boolean) {
        val shortcuts = buildList {
            add(
                shortcut(context, "play_pause", context.getString(R.string.cd_play_pause), IconCompat.createWithResource(context, R.drawable.ic_shortcut_play_pause))
                    .setIntent(actionIntent(context).putExtra(QuickControl.EXTRA_ACTION, RemoteAction.PLAY_PAUSE.name)).setRank(0).build(),
            )
            add(
                shortcut(context, "voice", context.getString(R.string.cd_voice), IconCompat.createWithResource(context, R.drawable.ic_shortcut_mic))
                    .setIntent(Intent(context, VoiceActivity::class.java).setAction(Intent.ACTION_VIEW)).setRank(1).build(),
            )
            library.quickPicks(APPS_IN_MENU, onlyStarred).forEachIndexed { index, app -> add(appShortcut(context, app).setRank(2 + index).build()) }
        }
        ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
    }

    /** Asks the launcher to add an icon that opens [app] on the TV; false when the launcher cannot. */
    fun pin(context: Context, app: TvApp): Boolean = pin(context, appShortcut(context, app))

    /** The same for an icon that opens [page] of [app]: its own letter, on the colour of its app. */
    fun pin(context: Context, app: TvApp, page: AppPage): Boolean =
        pin(context, appShortcut(context, TvApp(page.link, context.getString(page.title)), letterIcon(page.letter, app.name)))

    /** The same for an icon that asks what to look for in [app]. */
    fun pinSearch(context: Context, app: TvApp): Boolean = pin(context, searchShortcut(context, app))

    private fun pin(context: Context, shortcut: ShortcutInfoCompat.Builder): Boolean =
        ShortcutManagerCompat.isRequestPinShortcutSupported(context) && ShortcutManagerCompat.requestPinShortcut(context, shortcut.build(), null)

    private fun searchShortcut(context: Context, app: TvApp) =
        shortcut(context, "search:${app.id}", context.getString(R.string.app_search, app.name), IconCompat.createWithResource(context, R.drawable.ic_shortcut_search))
            .setIntent(SearchActivity.intent(context, app))

    private fun appShortcut(context: Context, app: TvApp, icon: IconCompat = letterIcon(app.name, app.name)) = shortcut(context, "app:${app.id}", app.name, icon)
        .setIntent(actionIntent(context).putExtra(QuickControl.EXTRA_APP_ID, app.id))

    private fun shortcut(context: Context, id: String, label: String, icon: IconCompat) =
        ShortcutInfoCompat.Builder(context, id).setShortLabel(label).setIcon(icon).setActivity(AppIcon.current(context).component(context))

    private fun actionIntent(context: Context) =
        Intent(context, ShortcutActivity::class.java).setAction(Intent.ACTION_VIEW).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

    /** The TV does not hand out app icons, so an app gets its first letter on a colour derived from its name. */
    private fun letterIcon(word: String, name: String): IconCompat {
        val size = 216
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val (top, bottom) = badgeColors(name)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), top, bottom, android.graphics.Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), bgPaint)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = size * 0.38f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        val baseline = size / 2f - (paint.ascent() + paint.descent()) / 2f
        canvas.drawText(word.take(1).uppercase(), size / 2f, baseline, paint)
        return IconCompat.createWithAdaptiveBitmap(bitmap)
    }

    /** Curated 10-hue palette with reliable contrast for white letters (avoids muddy HSV olives/browns). */
    private val BADGE_PALETTE = listOf(
        0xFF5B5BD6.toInt() to 0xFF3F3FB0.toInt(), // Indigo
        0xFFE05A7A.toInt() to 0xFFB83A5A.toInt(), // Rose
        0xFF2E9E8F.toInt() to 0xFF1D786C.toInt(), // Teal
        0xFF3B82C4.toInt() to 0xFF266099.toInt(), // Cobalt
        0xFFD97757.toInt() to 0xFFB65236.toInt(), // Terracotta
        0xFF8B5CF6.toInt() to 0xFF6D3FD4.toInt(), // Violet
        0xFFD98A2B.toInt() to 0xFFB36B16.toInt(), // Amber
        0xFF2F855A.toInt() to 0xFF1F6341.toInt(), // Emerald
        0xFFC2549A.toInt() to 0xFF993675.toInt(), // Plum
        0xFF3D7A9E.toInt() to 0xFF265A7A.toInt(), // Slate Blue
    )

    fun badgeColors(name: String): Pair<Int, Int> = BADGE_PALETTE[Math.floorMod(name.hashCode(), BADGE_PALETTE.size)]

}
