package com.jrs8205.appletvremote.quick

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Color
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.core.graphics.ColorUtils
import com.jrs8205.appletvremote.R
import com.jrs8205.appletvremote.appContainer
import com.jrs8205.appletvremote.control.AppLibrary
import com.jrs8205.appletvremote.control.RemoteAction
import com.jrs8205.appletvremote.control.TvApp
import com.jrs8205.appletvremote.data.ColorWay
import com.jrs8205.appletvremote.remote.RemoteState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Everything the widget shows. Two of these are equal when the widget would look the same. */
data class WidgetContent(
    val state: RemoteState,
    val library: AppLibrary = AppLibrary(),
    val colorWay: ColorWay = ColorWay.DEFAULT,
    val opacity: Int = 100,
    val headline: String? = null,
    val detail: String? = null,
    val art: Bitmap? = null,
    /** Whether the title and cover are shown at all, and take the place of buttons where they need it. */
    val showPlaying: Boolean = true,
    val skipBackSeconds: Int = 10,
    val skipForwardSeconds: Int = 10,
    /** A colour of the cover to lay over the now playing widget's background; null for the plain look. */
    val tint: Int? = null,
    /** The cover in its own shape, for the now playing widget; [art] is a square cut from it. */
    val poster: Bitmap? = null,
    /** What the widgets offer to open; smaller ones show the first of these. */
    val apps: List<TvApp> = library.quickPicks(WIDGET_APPS_MAX),
)

/** Fills widgets that Android asks for, once the paired TV is known. */
internal fun AppWidgetProvider.fill(context: Context, manager: AppWidgetManager, ids: IntArray, build: (WidgetContent) -> RemoteViews) {
    val container = context.appContainer
    val pending = goAsync()
    container.appScope.launch {
        try {
            // Right after the process starts the paired TV is still being read from storage.
            val content = withTimeoutOrNull(READ_TIMEOUT_MS) { container.widgetContent.first { it.state.device != null } } ?: container.widgetContent.first()
            manager.updateAppWidget(ids, build(content))
        } finally {
            pending.finish()
        }
    }
}

private const val READ_TIMEOUT_MS = 2_000L

/** The home screen remote. One widget that rearranges itself from a row of buttons to a full remote as it is resized. */
class RemoteWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) =
        fill(context, manager, appWidgetIds) { build(context, it) }

    companion object {
        private const val OPAQUE = 0xFF000000.toInt()

        private val actions = mapOf(
            R.id.widget_up to RemoteAction.UP,
            R.id.widget_down to RemoteAction.DOWN,
            R.id.widget_left to RemoteAction.LEFT,
            R.id.widget_right to RemoteAction.RIGHT,
            R.id.widget_select to RemoteAction.SELECT,
            R.id.widget_back to RemoteAction.BACK,
            R.id.widget_home to RemoteAction.HOME,
            R.id.widget_play to RemoteAction.PLAY_PAUSE,
            R.id.widget_rewind to RemoteAction.SKIP_BACK,
            R.id.widget_forward to RemoteAction.SKIP_FORWARD,
            R.id.widget_volume_up to RemoteAction.VOLUME_UP,
            R.id.widget_volume_down to RemoteAction.VOLUME_DOWN,
            R.id.widget_mute to RemoteAction.MUTE,
            R.id.widget_power to RemoteAction.POWER,
        )
        private val appSlots = listOf(
            R.id.widget_app_1, R.id.widget_app_2, R.id.widget_app_3, R.id.widget_app_4,
            R.id.widget_app_5, R.id.widget_app_6, R.id.widget_app_7, R.id.widget_app_8,
        )
        private const val APPS_PER_ROW = 4

        /** How far a metal look's button is lightened before its shading is laid over it. */
        private const val GLOSS = 0.17f
        private val arrows = setOf(R.id.widget_up, R.id.widget_left, R.id.widget_select, R.id.widget_right, R.id.widget_down)
        private val volume = setOf(R.id.widget_volume_down, R.id.widget_volume_up)
        private val short = volume + R.id.widget_back + R.id.widget_play
        private val middle = short + R.id.widget_home + R.id.widget_mute
        private val skips = setOf(R.id.widget_rewind, R.id.widget_forward)
        private val all = arrows + middle + setOf(R.id.widget_power, R.id.widget_mic, R.id.widget_apps)

        /** The buttons in each layout. All sizes travel in one message of limited size, so nothing is sent for a button that is not there. */
        internal val buttons: Map<Int, Set<Int>> = mapOf(
            R.layout.widget_row_small to short,
            R.layout.widget_row_medium to short + R.id.widget_home,
            R.layout.widget_row to short + R.id.widget_home + R.id.widget_mic,
            R.layout.widget_row_playing to volume + R.id.widget_play,
            R.layout.widget_two_small to middle,
            R.layout.widget_two_wide to arrows + middle,
            R.layout.widget_two_wide_playing to short + R.id.widget_home,
            R.layout.widget_pad to arrows + short,
            R.layout.widget_pad_tall to arrows + middle + R.id.widget_power,
            R.layout.widget_tall to arrows + middle + R.id.widget_power,
            R.layout.widget_wide to all,
            R.layout.widget_wide_apps to all,
            R.layout.widget_wide_playing to arrows + middle,
            R.layout.widget_wide_apps_playing to arrows + middle,
            R.layout.widget_full to all,
            R.layout.widget_large to all,
            R.layout.widget_playing_row to skips + R.id.widget_play,
            R.layout.widget_playing_two to skips + R.id.widget_play,
            R.layout.widget_playing_three to skips + R.id.widget_play + volume + R.id.widget_mute,
            R.layout.widget_playing_tall to skips + R.id.widget_play + volume + R.id.widget_mute,
            R.layout.widget_playing_stack to skips + R.id.widget_play + volume + R.id.widget_mute,
            R.layout.widget_idle_two to skips + R.id.widget_play,
            R.layout.widget_idle_three to skips + R.id.widget_play + volume + R.id.widget_mute,
            R.layout.widget_idle_tall to skips + R.id.widget_play + volume + R.id.widget_mute,
            R.layout.widget_idle_few to skips + R.id.widget_play + volume + R.id.widget_mute,
            R.layout.widget_idle_high to skips + R.id.widget_play + volume + R.id.widget_mute,
        )

        /** Layouts whose mute button stands by itself; in the others it is part of the volume bar. */
        private val muteApart = setOf(R.layout.widget_pad_tall, R.layout.widget_tall, R.layout.widget_full)
        internal val everyButton: Set<Int> get() = all + skips

        /** Layouts whose title stands on a panel in the buttons' colour. */
        private val withPanel = setOf(R.layout.widget_wide_playing, R.layout.widget_wide_apps_playing)

        fun update(context: Context, content: WidgetContent) {
            val ids = ids(context)
            if (ids.isNotEmpty()) AppWidgetManager.getInstance(context).updateAppWidget(ids, build(context, content))
        }

        /** Asks the launcher to place the widget; false when the launcher cannot. */
        fun requestPin(context: Context, widget: Class<out AppWidgetProvider> = RemoteWidget::class.java): Boolean {
            val manager = AppWidgetManager.getInstance(context)
            return manager.isRequestPinAppWidgetSupported && manager.requestPinAppWidget(ComponentName(context, widget), null, null)
        }

        private fun ids(context: Context): IntArray =
            AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, RemoteWidget::class.java))

        /** Android shows the one of these that comes closest to the widget's size without being larger. */
        internal fun build(context: Context, content: WidgetContent): RemoteViews = RemoteViews(sizes(context, content))

        /**
         * Every width has an entry at every height, even where two share a layout: Android goes by the distance
         * to the widget's size, and a gap would let a layout that is far too low win over one that is a little
         * too narrow. It takes no more than 16 entries.
         */
        internal fun sizes(context: Context, content: WidgetContent): Map<SizeF, RemoteViews> {
            val shown = if (content.showPlaying) content else content.copy(headline = null, detail = null, art = null)
            val playing = shown.headline != null
            fun plain(layout: Int) = painted(context, shown, layout)
            fun titled(layout: Int, apps: Int = 0) = painted(context, shown, layout).apply {
                title(context, this, shown)
                if (apps > 0) apps(context, this, shown.apps, apps)
            }
            return mapOf(
                SizeF(150f, 48f) to plain(R.layout.widget_row_small),
                SizeF(210f, 48f) to plain(R.layout.widget_row_medium),
                SizeF(270f, 48f) to if (playing) titled(R.layout.widget_row_playing) else plain(R.layout.widget_row),
                SizeF(150f, 100f) to plain(R.layout.widget_two_small),
                SizeF(210f, 100f) to plain(R.layout.widget_two_small),
                SizeF(270f, 100f) to if (playing) titled(R.layout.widget_two_wide_playing) else plain(R.layout.widget_two_wide),
                SizeF(150f, 150f) to plain(R.layout.widget_pad),
                SizeF(210f, 150f) to plain(R.layout.widget_pad),
                SizeF(270f, 150f) to if (playing) titled(R.layout.widget_wide_playing) else plain(R.layout.widget_wide),
                SizeF(150f, 210f) to plain(R.layout.widget_pad_tall),
                SizeF(210f, 210f) to plain(R.layout.widget_pad_tall),
                SizeF(270f, 210f) to if (playing) titled(R.layout.widget_wide_apps_playing, apps = 4) else plain(R.layout.widget_wide_apps).apply { apps(context, this, shown.apps, 4) },
                SizeF(150f, 270f) to titled(R.layout.widget_tall, apps = 2),
                SizeF(210f, 270f) to titled(R.layout.widget_tall, apps = 3),
                SizeF(270f, 270f) to titled(R.layout.widget_full, apps = 4),
                SizeF(270f, 380f) to titled(R.layout.widget_large, apps = 8),
            )
        }

        internal fun painted(context: Context, content: WidgetContent, layout: Int): RemoteViews = layout(context, layout).also { views ->
            val palette = content.colorWay.palette
            paint(context, views, if (palette != null && content.tint != null) tinted(palette, content.tint) else palette, content.opacity * 255 / 100, layout, content.tint)
            if (R.id.widget_rewind in buttons.getValue(layout)) {
                views.setTextViewText(R.id.widget_rewind_seconds, content.skipBackSeconds.toString())
                views.setTextViewText(R.id.widget_forward_seconds, content.skipForwardSeconds.toString())
                views.setContentDescription(R.id.widget_rewind, context.getString(R.string.cd_skip_backward, content.skipBackSeconds))
                views.setContentDescription(R.id.widget_forward, context.getString(R.string.cd_skip_forward, content.skipForwardSeconds))
            }
        }

        /** As much of [tint] over [background] as leaves [text] easy to read. */
        private fun tinted(background: Int, tint: Int, text: Int): Int =
            (6 downTo 0).map { ColorUtils.blendARGB(background or OPAQUE, tint or OPAQUE, it * 0.05f) }.first { ColorUtils.calculateContrast(text or OPAQUE, it) >= 6.0 || it == background or OPAQUE }

        /** The look over a coloured background; its flat buttons follow, a metal look keeps its black ones. */
        private fun tinted(palette: ColorWay.Palette, tint: Int): ColorWay.Palette {
            val background = tinted(if (palette.dark) palette.top else palette.bottom, tint, palette.text)
            val soft = ColorUtils.blendARGB(background, palette.text or OPAQUE, if (palette.dark) 0.12f else 0.08f)
            return palette.copy(top = background, bottom = background, muted = palette.text, button = if (palette.metal) palette.button else soft, onButton = if (palette.metal) palette.onButton else palette.text)
        }

        private fun layout(context: Context, layout: Int): RemoteViews = RemoteViews(context.packageName, layout).apply {
            val present = buttons.getValue(layout)
            actions.forEach { (view, action) -> if (view in present) setOnClickPendingIntent(view, QuickControl.pendingIntent(context, action)) }
            if (R.id.widget_mic in present) setOnClickPendingIntent(R.id.widget_mic, QuickControl.voice(context))
            if (R.id.widget_apps in present) setOnClickPendingIntent(R.id.widget_apps, QuickControl.openApp(context, com.jrs8205.appletvremote.MainActivity.SCREEN_APPS))
        }

        /** A colour of the look, or for the look that follows the wallpaper a resource, which knows day and night. */
        private class Shade(private val rgb: Int?, private val resource: Int) {
            fun tint(views: RemoteViews, view: Int, method: String) =
                if (rgb == null) views.setColorStateList(view, method, resource) else views.setColorStateList(view, method, ColorStateList.valueOf(rgb or OPAQUE))

            fun text(views: RemoteViews, view: Int) =
                if (rgb == null) views.setColor(view, "setTextColor", resource) else views.setTextColor(view, rgb or OPAQUE)
        }

        /**
         * Sets every colour each time, also those a layout already starts with: a launcher keeps the views
         * when the look changes, and whatever is not set again stays as the look before left it.
         */
        private fun paint(context: Context, views: RemoteViews, palette: ColorWay.Palette?, alpha: Int, layout: Int, tint: Int?) {
            val metal = palette?.metal == true
            val button = Shade(palette?.button, R.color.widget_button)
            val onButton = Shade(palette?.onButton, R.color.widget_on_button)
            val main = Shade(palette?.accent, R.color.widget_accent)
            val onMain = Shade(palette?.onAccent, R.color.widget_on_accent)

            fun edge(view: Int) = if (palette == null && alpha == 255) {
                views.setColorStateList(view, "setForegroundTintList", R.color.widget_edge)
            } else {
                views.setColorStateList(view, "setForegroundTintList", ColorStateList.valueOf(edge(palette, alpha)))
            }

            fun fill(view: Int, shade: Shade, rgb: Int?, flat: Int, glossy: Int) {
                views.setInt(view, "setBackgroundResource", if (metal) glossy else flat)
                if (metal && rgb != null) {
                    views.setColorStateList(view, "setBackgroundTintList", ColorStateList.valueOf(ColorUtils.blendARGB(rgb or OPAQUE, Color.WHITE, GLOSS)))
                } else {
                    shade.tint(views, view, "setBackgroundTintList")
                }
                views.setBlendMode(view, "setBackgroundTintBlendMode", if (metal) BlendMode.MULTIPLY else BlendMode.SRC_IN)
                edge(view)
            }

            if (palette == null) {
                phoneBackground(context, views, alpha, tint)
            } else {
                val background = ColorUtils.setAlphaComponent((if (palette.dark) palette.top else palette.bottom) or OPAQUE, alpha)
                views.setColorStateList(android.R.id.background, "setBackgroundTintList", ColorStateList.valueOf(background))
            }
            val present = buttons.getValue(layout)
            val inBar = if (R.id.widget_volume_up in present && layout != R.layout.widget_pad) volume + (if (layout in muteApart) emptySet() else setOf(R.id.widget_mute) intersect present) else emptySet()
            if (inBar.isNotEmpty()) fill(R.id.widget_volume, button, palette?.button, R.drawable.widget_chip, R.drawable.widget_chip_metal)
            for (view in present - arrows - R.id.widget_play) {
                if (view !in inBar) fill(view, button, palette?.button, R.drawable.widget_chip, R.drawable.widget_chip_metal)
                onButton.tint(views, view, "setImageTintList")
            }
            if (R.id.widget_rewind in present) {
                onButton.text(views, R.id.widget_rewind_seconds)
                onButton.text(views, R.id.widget_forward_seconds)
            }
            // Play stands out, as in the app. A metal look's black accent gets the gloss of the other black buttons.
            val darkMain = palette != null && ColorUtils.calculateLuminance(palette.accent or OPAQUE) < 0.2
            fill(R.id.widget_play, main, palette?.accent, R.drawable.widget_button_main, if (darkMain) R.drawable.widget_chip_metal else R.drawable.widget_main_metal)
            onMain.tint(views, R.id.widget_play, "setImageTintList")
            if (R.id.widget_select in present) {
                Shade(palette?.pad, R.color.widget_button).tint(views, R.id.widget_dial, "setImageTintList")
                edge(R.id.widget_dial)
                views.setViewVisibility(R.id.widget_dial_metal, if (metal) View.VISIBLE else View.GONE)
                views.setViewVisibility(R.id.widget_dial_ring, if (metal) View.GONE else View.VISIBLE)
                onButton.tint(views, R.id.widget_dial_ring, "setImageTintList")
                onButton.tint(views, R.id.widget_dial_marks, "setImageTintList")
                onButton.text(views, R.id.widget_select)
            }
            val slots = when (layout) {
                R.layout.widget_large, R.layout.widget_idle_tall, R.layout.widget_idle_high -> 8
                R.layout.widget_full, R.layout.widget_wide_apps, R.layout.widget_wide_apps_playing, R.layout.widget_idle_few, R.layout.widget_idle_two, R.layout.widget_idle_three -> 4
                R.layout.widget_tall -> 3
                else -> 0
            }
            for (slot in appSlots.take(slots)) {
                fill(slot, button, palette?.button, R.drawable.widget_chip, R.drawable.widget_chip_metal)
                onButton.text(views, slot)
            }
            if (layout in withPanel) {
                fill(R.id.widget_title, button, palette?.button, R.drawable.widget_button, R.drawable.widget_button_metal)
                onButton.text(views, R.id.widget_name)
                Shade(palette?.onButtonMuted, R.color.widget_on_button).text(views, R.id.widget_status)
            } else {
                Shade(palette?.text, R.color.widget_text).text(views, R.id.widget_name)
                // The quieter colour is made for the widget's own background and gets lost on a wallpaper.
                val quiet = alpha == 255 && tint == null
                Shade(if (quiet) palette?.muted else palette?.text, if (quiet) R.color.widget_text_secondary else R.color.widget_text).text(views, R.id.widget_status)
            }
        }

        /** The line round a button, which has to show on any wallpaper once the widget's background does not cover it. */
        private fun edge(palette: ColorWay.Palette?, alpha: Int): Int = when {
            palette == null || alpha < 255 -> 0x8C808080.toInt()
            palette.metal -> 0x73000000
            palette.dark -> 0x1FFFFFFF
            else -> 0x1F000000
        }

        /** The layouts take the phone's colours from resources, which know day and night; a see-through or tinted one has to name both. */
        private fun phoneBackground(context: Context, views: RemoteViews, alpha: Int, tint: Int?) {
            if (alpha == 255 && tint == null) {
                views.setColorStateList(android.R.id.background, "setBackgroundTintList", R.color.widget_background)
                return
            }
            fun background(night: Int): ColorStateList {
                val configuration = Configuration(context.resources.configuration).apply { uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night }
                val then = context.createConfigurationContext(configuration)
                val plain = then.getColor(R.color.widget_background)
                return ColorStateList.valueOf(ColorUtils.setAlphaComponent(if (tint == null) plain else tinted(plain, tint, then.getColor(R.color.widget_text)), alpha))
            }
            views.setColorStateList(android.R.id.background, "setBackgroundTintList", background(Configuration.UI_MODE_NIGHT_NO), background(Configuration.UI_MODE_NIGHT_YES))
        }

        /** The title, or the TV's name, with the cover and a way into the app. */
        internal fun title(context: Context, views: RemoteViews, content: WidgetContent) {
            val state = content.state
            views.setTextViewText(R.id.widget_name, content.headline ?: state.device?.name ?: context.getString(R.string.app_name))
            views.setTextViewText(
                R.id.widget_status,
                content.detail?.takeIf { content.headline != null } ?: context.getString(if (state.device == null) R.string.tile_not_paired else QuickControlService.statusRes(state)),
            )
            // With very large text only the title fits.
            val large = context.resources.configuration.fontScale > 1.3f
            views.setViewVisibility(R.id.widget_status, if (large) View.GONE else View.VISIBLE)
            if (large) views.setInt(R.id.widget_name, "setMaxLines", 1)
            views.setViewVisibility(R.id.widget_art, if (content.art == null) View.GONE else View.VISIBLE)
            views.setImageViewBitmap(R.id.widget_art, content.art)
            views.setOnClickPendingIntent(R.id.widget_title, QuickControl.openApp(context))
        }

        /** Up to [count] apps, in rows of four. An empty row gives its place to the buttons. */
        /** Shows up to [count] of [apps], [perRow] beside each other. */
        internal fun apps(context: Context, views: RemoteViews, apps: List<TvApp>, count: Int, perRow: Int = APPS_PER_ROW) {
            val picks = apps.take(count)
            views.setViewVisibility(R.id.widget_app_row, if (picks.isEmpty()) View.GONE else View.VISIBLE)
            if (count > APPS_PER_ROW) views.setViewVisibility(R.id.widget_app_row_2, if (picks.size > perRow) View.VISIBLE else View.GONE)
            appSlots.take(maxOf(count, APPS_PER_ROW)).forEachIndexed { index, slot ->
                val place = index % APPS_PER_ROW
                val app = if (place < perRow) picks.getOrNull(index / APPS_PER_ROW * perRow + place) else null
                views.setViewVisibility(slot, if (app == null) View.GONE else View.VISIBLE)
                if (app != null) {
                    views.setTextViewText(slot, app.name)
                    views.setContentDescription(slot, context.getString(R.string.cd_open_app, app.name))
                    val open: PendingIntent = PendingIntent.getActivity(context, 0, OpenActivity.intent(context, app.id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                    views.setOnClickPendingIntent(slot, open)
                }
            }
        }
    }
}
