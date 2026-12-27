package com.jrs8205.appletvremote.quick

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.util.SizeF
import android.util.TypedValue
import android.widget.RemoteViews
import com.jrs8205.appletvremote.MainActivity
import com.jrs8205.appletvremote.R

/** What is on the TV, with pause and skip. While nothing plays, or the TV is not connected, apps take the title's place. */
class PlayingWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) =
        fill(context, manager, appWidgetIds) { build(context, it) }

    companion object {
        private val LARGE_ICONS = mapOf(
            R.id.widget_rewind to R.drawable.ic_skip_back_large,
            R.id.widget_play to R.drawable.ic_play_pause_large,
            R.id.widget_forward to R.drawable.ic_skip_forward_large,
            R.id.widget_volume_down to R.drawable.ic_volume_down_large,
            R.id.widget_mute to R.drawable.ic_mute_large,
            R.id.widget_volume_up to R.drawable.ic_volume_up_large,
        )

        fun update(context: Context, content: WidgetContent) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, PlayingWidget::class.java))
            if (ids.isNotEmpty()) manager.updateAppWidget(ids, build(context, content))
        }

        internal fun build(context: Context, content: WidgetContent): RemoteViews = RemoteViews(sizes(context, content))

        /** Every width at every height, for the reason given at [RemoteWidget.sizes]. */
        internal fun sizes(context: Context, content: WidgetContent): Map<SizeF, RemoteViews> {
            // Showing what plays is this widget's purpose, whatever the remote widget is set to.
            val playing = content.headline != null
            val shown = if (playing && content.art != null) content else content.copy(tint = null)

            fun views(layout: Int) = RemoteWidget.painted(context, shown, layout).apply {
                RemoteWidget.title(context, this, shown)
                // A very large text size would leave room for no more than the first letters.
                if (context.resources.configuration.fontScale > 1.3f) setTextViewTextSize(R.id.widget_name, TypedValue.COMPLEX_UNIT_DIP, 20f)
                if (playing) {
                    val open = QuickControl.openApp(context, MainActivity.SCREEN_PLAYING)
                    setOnClickPendingIntent(R.id.widget_title, open)
                    setOnClickPendingIntent(R.id.widget_art, open)
                }
            }

            /** The cover may be [widest] dp wide, so that what is beside it keeps room. */
            fun cover(views: RemoteViews, widest: Float) {
                views.setImageViewBitmap(R.id.widget_art, shown.poster ?: shown.art)
                views.setInt(R.id.widget_art, "setMaxWidth", (widest * context.resources.displayMetrics.density).toInt())
            }

            /** The title gets [air] dp more than the buttons below it, or they would be higher than wide. */
            fun covered(layout: Int, widest: Float, air: Float = 0f) = views(layout).apply {
                setViewLayoutHeight(R.id.widget_title, air, TypedValue.COMPLEX_UNIT_DIP)
                cover(this, widest)
            }

            /** For widgets with room to spare: larger icons and text. */
            fun large(views: RemoteViews) = views.apply {
                setViewLayoutHeight(R.id.widget_volume, 62f, TypedValue.COMPLEX_UNIT_DIP)
                for ((view, icon) in LARGE_ICONS) setImageViewResource(view, icon)
                for (seconds in listOf(R.id.widget_rewind_seconds, R.id.widget_forward_seconds)) {
                    setTextViewTextSize(seconds, TypedValue.COMPLEX_UNIT_DIP, 10f)
                    setViewPadding(seconds, 0, (3 * context.resources.displayMetrics.density).toInt(), 0, 0)
                }
                if (context.resources.configuration.fontScale > 1.3f) return@apply
                setTextViewTextSize(R.id.widget_name, TypedValue.COMPLEX_UNIT_SP, 20f)
                setTextViewTextSize(R.id.widget_status, TypedValue.COMPLEX_UNIT_SP, 15f)
                setInt(R.id.widget_name, "setMaxLines", 2)
            }

            fun idle(layout: Int, apps: Int) = views(layout).also { RemoteWidget.apps(context, it, shown.apps, apps) }
            fun row() = views(R.layout.widget_playing_row).apply {
                // Without a cover the text stands where the corner is round.
                setViewLayoutMargin(R.id.widget_title, RemoteViews.MARGIN_START, if (shown.art == null) 8f else 0f, TypedValue.COMPLEX_UNIT_DIP)
            }
            /** Up to two apps would become huge on their own, so they share the height with the buttons. */
            fun few() = large(idle(R.layout.widget_idle_few, 2)).apply { setInt(R.id.widget_name, "setMaxLines", 1) }
            fun two(widest: Float) = if (playing) covered(R.layout.widget_playing_two, widest) else idle(R.layout.widget_idle_two, 4)
            fun three(widest: Float) = if (playing) covered(R.layout.widget_playing_three, widest) else if (shown.apps.isEmpty()) few() else idle(R.layout.widget_idle_three, 4)
            fun narrow() = if (playing) covered(R.layout.widget_playing_three, 64f, 40f) else if (shown.apps.isEmpty()) few() else idle(R.layout.widget_idle_tall, 8)
            fun tall(widest: Float, air: Float) = if (playing) large(covered(R.layout.widget_playing_three, widest, air)) else if (shown.apps.isEmpty()) few() else idle(R.layout.widget_idle_tall, 8)
            // Without a cover this much space would stay empty, so the apps fill it, in two rows from three apps on.
            fun high() = if (shown.apps.size <= 2) few() else large(views(R.layout.widget_idle_high)).apply {
                RemoteWidget.apps(context, this, shown.apps, 8, perRow = (minOf(shown.apps.size, 8) + 1) / 2)
                setInt(R.id.widget_name, "setMaxLines", 1)
            }
            fun taller(widest: Float) = if (shown.art == null) high() else large(
                views(R.layout.widget_playing_tall).apply { cover(this, widest) },
            )
            fun highest() = if (shown.art == null) high() else large(
                views(R.layout.widget_playing_stack).apply { setImageViewBitmap(R.id.widget_art, shown.poster ?: shown.art) },
            )
            return mapOf(
                SizeF(210f, 48f) to row(),
                SizeF(270f, 48f) to row(),
                SizeF(210f, 96f) to two(64f),
                SizeF(270f, 96f) to two(120f),
                SizeF(340f, 96f) to two(184f),
                SizeF(210f, 160f) to three(64f),
                SizeF(270f, 160f) to three(120f),
                SizeF(340f, 160f) to three(184f),
                SizeF(210f, 210f) to narrow(),
                SizeF(270f, 210f) to tall(120f, 20f),
                SizeF(340f, 210f) to tall(184f, 0f),
                SizeF(270f, 280f) to taller(130f),
                SizeF(340f, 280f) to taller(200f),
                SizeF(270f, 400f) to highest(),
                SizeF(340f, 400f) to highest(),
            )
        }
    }
}
