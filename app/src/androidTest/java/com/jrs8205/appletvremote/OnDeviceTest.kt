package com.jrs8205.appletvremote

import com.jrs8205.appletvremote.nowplaying.Images
import android.widget.RemoteViews
import android.accessibilityservice.AccessibilityService
import android.app.ActivityManager
import android.app.Instrumentation
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import com.jrs8205.appletvremote.discovery.DiscoveredDevice
import com.jrs8205.appletvremote.discovery.DeviceDiscovery
import com.jrs8205.appletvremote.quick.WidgetSettingsActivity
import com.jrs8205.appletvremote.quick.WidgetContent
import com.jrs8205.appletvremote.protocol.airplay.FakeAirPlayTv
import com.jrs8205.appletvremote.protocol.airplay.AIRPLAY_PORT
import com.jrs8205.appletvremote.nowplaying.NowPlayingSetup
import com.jrs8205.appletvremote.nowplaying.NowPlayingLink
import android.graphics.Shader
import android.graphics.Paint
import android.graphics.Path
import android.graphics.LinearGradient
import android.graphics.Color
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.util.SizeF
import android.view.LayoutInflater
import android.view.View
import android.view.View.MeasureSpec
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.jrs8205.appletvremote.control.RemoteAction
import com.jrs8205.appletvremote.data.AppIcon
import com.jrs8205.appletvremote.data.ColorWay
import com.jrs8205.appletvremote.data.HapticStrength
import com.jrs8205.appletvremote.data.NavigationMode
import com.jrs8205.appletvremote.data.PairedDevice
import com.jrs8205.appletvremote.protocol.companion.ConnectionState
import com.jrs8205.appletvremote.protocol.companion.FakeAppleTv
import com.jrs8205.appletvremote.protocol.companion.HidButton
import com.jrs8205.appletvremote.protocol.crypto.Ed25519KeyPair
import com.jrs8205.appletvremote.protocol.crypto.SecureRandomSource
import com.jrs8205.appletvremote.control.TvApp
import com.jrs8205.appletvremote.control.TvLink
import com.jrs8205.appletvremote.protocol.pairing.ControllerIdentity
import com.jrs8205.appletvremote.protocol.pairing.FakeAccessory
import com.jrs8205.appletvremote.protocol.pairing.PairSetup
import com.jrs8205.appletvremote.quick.QuickControl
import com.jrs8205.appletvremote.quick.QuickControlService
import com.jrs8205.appletvremote.quick.PlayingWidget
import com.jrs8205.appletvremote.quick.RemoteWidget
import com.jrs8205.appletvremote.quick.SearchActivity
import com.jrs8205.appletvremote.quick.ShortcutActivity
import com.jrs8205.appletvremote.share.ShareActivity
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The app's outside controls on a real Android system, against a simulated Apple TV in the same process. */
@RunWith(AndroidJUnit4::class)
class OnDeviceTest {

    private val instrumentation: Instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val container get() = context.appContainer
    private val tv = FakeAppleTv()

    @Before
    fun pair() = waiting {
        tv.responder = { name, _ ->
            if (name == "FetchLaunchableApplicationsEvent") {
                mapOf("com.netflix.Netflix" to "Netflix", "com.google.ios.youtube" to "YouTube", "com.plexapp.plex" to "Plex", "com.apple.TVMusic" to "Music", "com.apple.TVSettings" to "Settings")
            } else {
                tv.defaultReply(name)
            }
        }
        val identity = ControllerIdentity("3b1a0c2e-7d4f-4a2b-9c1d-5e6f7a8b9c0d", Ed25519KeyPair.generate(SecureRandomSource), "Remote")
        val setup = PairSetup(identity, SecureRandomSource)
        val m4 = tv.accessory.handleSetupM3(setup.m3(tv.accessory.handleSetupM1(setup.m1()), "3939"))
        val credentials = setup.finish(tv.accessory.handleSetupM5(setup.m5(m4)))
        container.settingsRepository.setOnboardingSeen()
        container.settingsRepository.setNotificationsAsked()
        container.deviceRepository.save(PairedDevice("Living Room", "127.0.0.1", tv.port, credentials))
        container.remoteController.state.first { it.device?.port == tv.port }
    }

    @After
    fun tearDown() = waiting {
        // Android kills an app whose service is stopped between being asked for and showing its notification.
        val until = System.currentTimeMillis() + 15_000
        while (serviceStarting() && System.currentTimeMillis() < until) Thread.sleep(100)
        context.stopService(Intent(context, QuickControlService::class.java))
        container.remoteController.forget()
        tv.close()
    }

    @Suppress("DEPRECATION")
    private fun serviceStarting() = context.getSystemService(ActivityManager::class.java).getRunningServices(50)
        .any { it.service.className == QuickControlService::class.java.name && !it.foreground }

    private fun waiting(limitMs: Long = 90_000, block: suspend () -> Unit) = runBlocking { withTimeout(limitMs) { block() } }

    private fun awaitPress(button: HidButton) {
        val deadline = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < deadline) {
            if (tv.messages.any { it.name == "_hidC" && it.content["_hidC"] == button.code.toLong() && it.content["_hBtS"] == 1L }) return
            Thread.sleep(50)
        }
        error("no $button press; TV saw ${tv.messages.map { it.name }}; log ${container.connectionLog.lines.value.takeLast(15)}")
    }

    /** Inflates every widget size the way a launcher does and returns the views. */
    private fun widgets(content: WidgetContent = runBlocking { container.widgetContent.first() }, sizes: (Context, WidgetContent) -> Map<SizeF, RemoteViews> = RemoteWidget::sizes): Map<SizeF, View> {
        val density = context.resources.displayMetrics.density
        val views = mutableMapOf<SizeF, View>()
        instrumentation.runOnMainSync {
            sizes(context, content).forEach { (size, remoteViews) ->
                val view = remoteViews.apply(context, FrameLayout(context))
                val width = ((when { size.width < 200f -> 170f; size.width < 250f -> 215f; else -> 350f }) * density).toInt()
                val height = ((when { size.height < 100f -> 64f; size.height < 150f -> 112f; size.height < 200f -> 176f; size.height < 250f -> 240f; size.height < 300f -> 372f; else -> 440f }) * density).toInt()
                view.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
                view.layout(0, 0, width, height)
                views[size] = view
            }
        }
        return views
    }

    private fun save(name: String, bitmap: Bitmap) {
        val folder = File(context.getExternalFilesDir(null), "shots").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun tappingTheWidgetReachesTheTvAndKeepsTheConnection() = waiting {
        val pad = widgets().getValue(SizeF(150f, 150f))
        instrumentation.runOnMainSync { pad.findViewById<View>(R.id.widget_select).performClick() }
        awaitPress(HidButton.SELECT)

        val started = System.nanoTime()
        instrumentation.runOnMainSync { pad.findViewById<View>(R.id.widget_down).performClick() }
        awaitPress(HidButton.DOWN)
        val elapsedMs = (System.nanoTime() - started) / 1_000_000

        assertEquals("the second tap must not reconnect", 1, tv.connectionCount)
        println("second tap reached the TV in $elapsedMs ms")
        assertTrue("second tap took $elapsedMs ms", elapsedMs < 5_000)

        // A few more once everything is warmed up, which is what repeated presses feel like.
        val warm = listOf(R.id.widget_up to HidButton.UP, R.id.widget_left to HidButton.LEFT, R.id.widget_right to HidButton.RIGHT, R.id.widget_back to HidButton.MENU).map { (view, button) ->
            val from = System.nanoTime()
            instrumentation.runOnMainSync { pad.findViewById<View>(view).performClick() }
            awaitPress(button)
            (System.nanoTime() - from) / 1_000_000
        }
        println("later second taps in $warm ms")
        println(container.connectionLog.lines.value.takeLast(40).joinToString("\n", prefix = "second tap log\n"))
        assertEquals(1, tv.connectionCount)
    }

    @Test
    fun everyWidgetSizeDrawsAndTheAppButtonOpensTheApp() = waiting {
        container.remoteController.connect()
        container.appsRepository.library.first { it.apps.size == 5 }
        // A button that is in a layout but not in this list would neither be painted nor work.
        for ((layout, listed) in RemoteWidget.buttons) {
            lateinit var view: View
            instrumentation.runOnMainSync { view = LayoutInflater.from(context).inflate(layout, null) }
            assertEquals(context.resources.getResourceEntryName(layout), RemoteWidget.everyButton.filter { view.findViewById<View>(it) != null }.toSet(), listed)
        }
        val views = widgets()
        views.forEach { (size, view) ->
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            instrumentation.runOnMainSync { view.draw(Canvas(bitmap)) }
            save("widget_${size.width.toInt()}x${size.height.toInt()}", bitmap)
        }
        instrumentation.runOnMainSync { views.getValue(SizeF(270f, 270f)).findViewById<View>(R.id.widget_app_1).performClick() }
        assertEquals(mapOf("_bundleID" to "com.netflix.Netflix"), tv.awaitMessage("_launchApp", timeoutMs = 20_000).content)
    }

    @Test
    fun everyLookOnTheRemoteAndTheWidget() = waiting {
        val activity = instrumentation.startActivitySync(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        container.remoteController.state.first { it.connection == ConnectionState.Ready }
        container.appsRepository.library.first { it.apps.size == 5 }
        tv.sendEvent("_iMC", mapOf("_mcF" to 0x602L))
        container.remoteController.state.first { it.media.canSkipForward }
        for (way in ColorWay.entries) {
            container.settingsRepository.setColorWay(way)
            Thread.sleep(1_500)
            instrumentation.uiAutomation.takeScreenshot()?.let { save("look_${way.name}", it) }
            for ((size, view) in widgets(container.widgetContent.first().copy(colorWay = way))) {
                if (size !in listOf(SizeF(150f, 150f), SizeF(270f, 150f), SizeF(270f, 270f))) continue
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                instrumentation.runOnMainSync { view.draw(Canvas(bitmap)) }
                save("lookwidget_${way.name}_${size.width.toInt()}x${size.height.toInt()}", bitmap)
            }
        }
        container.settingsRepository.setColorWay(ColorWay.DEFAULT)
        instrumentation.runOnMainSync { activity.finish() }
    }

    @Test
    fun theDpadSaysWhatItsCentreDoesUntilItIsUsed() = waiting(limitMs = 180_000) {
        container.settingsRepository.setNavigationMode(NavigationMode.DPAD)
        try {
            val activity = instrumentation.startActivitySync(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            container.remoteController.state.first { it.connection == ConnectionState.Ready }
            Thread.sleep(1_500)
            shot("dpad_hint")
            val label = context.getString(R.string.cd_click_pad)
            val pad = Rect().also { bounds -> nodes().first { it.contentDescription?.toString() == label }.getBoundsInScreen(bounds) }
            // An arrow leaves the hint where it is.
            tap(pad.exactCenterX(), pad.top + pad.height() * 0.08f)
            awaitPress(HidButton.UP)
            Thread.sleep(500)
            assertFalse(container.settingsRepository.settings.first().padCenterUsed)
            tap(pad.exactCenterX(), pad.exactCenterY())
            awaitPress(HidButton.SELECT)
            container.settingsRepository.settings.first { it.padCenterUsed }
            Thread.sleep(1_500)
            shot("dpad_used")
            instrumentation.runOnMainSync { activity.finish() }
        } finally {
            container.settingsRepository.setNavigationMode(NavigationMode.TOUCHPAD)
        }
    }

    @Test
    fun nowPlayingFromPairingToEverySurface() = waiting(limitMs = 720_000) { // Reading the shade takes a minute each time without a graphics card.
        val poster = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888).also { bitmap ->
            val paint = Paint().apply { shader = LinearGradient(0f, 0f, 400f, 600f, Color.rgb(20, 60, 110), Color.rgb(240, 150, 70), Shader.TileMode.CLAMP) }
            Canvas(bitmap).drawRect(0f, 0f, 400f, 600f, paint)
        }
        val airPlay = FakeAirPlayTv()
        airPlay.artwork = ByteArrayOutputStream().also { poster.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
        container.airPlayPort = airPlay.port
        try {
            val activity = instrumentation.startActivitySync(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            container.nowPlaying.state.first { it.link == NowPlayingLink.NOT_SET_UP }
            container.remoteController.state.first { it.connection == ConnectionState.Ready }
            Thread.sleep(1_500)
            shot("playing_offer")
            container.nowPlaying.startSetup()
            container.nowPlaying.setup.first { it is NowPlayingSetup.EnterPin }
            Thread.sleep(1_500)
            shot("playing_pin")
            container.nowPlaying.submitPin("3939")
            container.nowPlaying.state.first { it.link == NowPlayingLink.CONNECTED }
            tv.sendEvent("_iMC", mapOf("_mcF" to 0x602L))
            airPlay.play("The Ferry", 1200.0)
            container.cover.first { it != null }
            Thread.sleep(2_000)
            shot("playing_card")
            val content = container.widgetContent.first { it.art != null }
            assertEquals("Harbor Lights", content.headline)
            for (opacity in listOf(100, 40)) {
                val view = widgets(content.copy(opacity = opacity)).getValue(SizeF(270f, 270f))
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                instrumentation.runOnMainSync { view.draw(Canvas(bitmap)) }
                save("playing_widget_$opacity", bitmap)
            }
            for (way in listOf(ColorWay.DUSK, ColorWay.ALUMINUM, ColorWay.PHONE)) for (shape in listOf(48f, 100f, 150f, 210f, 270f, 380f).map { SizeF(270f, it) }) {
                val view = widgets(content.copy(colorWay = way)).getValue(shape)
                assertEquals("Harbor Lights", view.findViewById<TextView>(R.id.widget_name).text.toString())
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                instrumentation.runOnMainSync { view.draw(Canvas(bitmap)) }
                save("playing_wide_${way.name}_${shape.height.toInt()}", bitmap)
            }
            for (way in listOf(ColorWay.DUSK, ColorWay.ALUMINUM, ColorWay.CHAMPAGNE, ColorWay.PORCELAIN, ColorWay.PHONE)) for (showPlaying in listOf(true, false)) for (opacity in listOf(100, 0)) {
                if (opacity == 0 && !showPlaying) continue
                for ((size, view) in widgets(content.copy(colorWay = way, showPlaying = showPlaying, opacity = opacity))) {
                    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                    instrumentation.runOnMainSync { view.draw(Canvas(bitmap)) }
                    save("sizes_${way.name}_${if (opacity == 0) "clear" else if (showPlaying) "playing" else "plain"}_${size.width.toInt()}x${size.height.toInt()}", bitmap)
                }
            }
            val off = widgets(content.copy(showPlaying = false))
            for ((size, view) in off) {
                assertNotEquals("switched off, no title at $size", "Harbor Lights", view.findViewById<TextView>(R.id.widget_name)?.text?.toString())
                view.findViewById<View>(R.id.widget_art)?.let { assertEquals("switched off, no cover at $size", View.GONE, it.visibility) }
            }
            // A launcher keeps the views when the look changes, so nothing of the look before may stay behind.
            for (size in listOf(SizeF(270f, 150f), SizeF(270f, 380f))) for (way in listOf(ColorWay.PHONE, ColorWay.DUSK)) {
                val fresh = widgets(content.copy(colorWay = way)).getValue(size)
                val reused = widgets(content.copy(colorWay = ColorWay.ALUMINUM)).getValue(size)
                instrumentation.runOnMainSync {
                    RemoteWidget.sizes(context, content.copy(colorWay = way)).getValue(size).reapply(context, reused)
                    reused.measure(MeasureSpec.makeMeasureSpec(fresh.width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(fresh.height, MeasureSpec.EXACTLY))
                    reused.layout(0, 0, fresh.width, fresh.height)
                }
                val (expected, actual) = listOf(fresh, reused).map { view ->
                    Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { instrumentation.runOnMainSync { view.draw(Canvas(it)) } }
                }
                assertTrue("$way after ALUMINUM at $size", expected.sameAs(actual))
            }
            // Android passes all sizes to the launcher in one message, which has a limit of its own.
            val parcel = Parcel.obtain()
            RemoteWidget.build(context, content).writeToParcel(parcel, 0)
            println("widget update: ${parcel.dataSize()} bytes")
            assertTrue("widget update of ${parcel.dataSize()} bytes", parcel.dataSize() < 400_000)
            parcel.recycle()
            assertNull("switched off, the buttons stay", widgets(content.copy(showPlaying = false)).getValue(SizeF(270f, 150f)).findViewById<TextView>(R.id.widget_name))

            // The now playing widget: every size draws and has the title, and its buttons and cover do what they say.
            val art = checkNotNull(content.art)
            for ((name, shown) in listOf("playing" to content, "tint" to content.copy(tint = Images.tint(art)), "idle" to content.copy(headline = null, detail = null, art = null))) {
                for ((size, view) in widgets(shown, PlayingWidget::sizes)) {
                    if (name != "idle") assertEquals("Harbor Lights", view.findViewById<TextView>(R.id.widget_name).text.toString())
                    for (id in listOf(R.id.widget_rewind, R.id.widget_play, R.id.widget_forward)) view.findViewById<View>(id).let { assertTrue("$name $size", it.width > 0 && it.height > 0) }
                    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                    instrumentation.runOnMainSync { view.draw(Canvas(bitmap)) }
                    save("nowplaying_${name}_${size.width.toInt()}x${size.height.toInt()}", bitmap)
                }
            }
            val nowPlayingWidget = widgets(content, PlayingWidget::sizes).getValue(SizeF(270f, 96f))
            for ((id, seconds) in listOf(R.id.widget_forward to 10.0, R.id.widget_rewind to -10.0)) {
                instrumentation.runOnMainSync { nowPlayingWidget.findViewById<View>(id).performClick() }
                val until = System.currentTimeMillis() + 20_000
                while (tv.messages.none { (it.content["_skpS"] as? Number)?.toDouble() == seconds }) {
                    if (System.currentTimeMillis() > until) error("no skip of $seconds; TV saw ${tv.messages.filter { it.name == "_mcc" }.map { it.content }}")
                    Thread.sleep(50)
                }
            }
            instrumentation.runOnMainSync { nowPlayingWidget.findViewById<View>(R.id.widget_art).performClick() }
            waitFor("Playing in Netflix")
            shot("nowplaying_opened")
            instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            Thread.sleep(1_500)
            val both = Parcel.obtain()
            PlayingWidget.build(context, content).writeToParcel(both, 0)
            assertTrue("now playing widget update of ${both.dataSize()} bytes", both.dataSize() < 400_000)
            both.recycle()

            // The playback controls in the shade carry volume buttons that reach the TV.
            fun system() = nodes().filter { it.packageName == "com.android.systemui" }
            fun openShade(action: Int, name: String) {
                val until = System.currentTimeMillis() + 120_000
                do {
                    instrumentation.uiAutomation.performGlobalAction(action)
                    Thread.sleep(3_000)
                } while (system().none { it.contentDescription?.toString() == "Volume up" } && System.currentTimeMillis() < until)
                shot(name)
            }
            openShade(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS, "playing_shade")
            if (system().none { it.contentDescription?.toString() == "Volume up" }) openShade(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS, "playing_shade_full")
            for ((label, button) in listOf("Volume up" to HidButton.VOLUME_UP, "Volume down" to HidButton.VOLUME_DOWN)) {
                val control = system().firstOrNull { it.contentDescription?.toString() == label }
                checkNotNull(control) { "no $label in the shade; it shows ${system().mapNotNull { it.contentDescription ?: it.text }}" }
                check(control.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { "$label could not be pressed" }
                awaitPress(button)
            }
            instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
            Thread.sleep(1_500)
            waitFor("Harbor Lights")
            val card = checkNotNull(find("Harbor Lights")) { "no card; screen shows ${texts()}" }
            val at = Rect().also(card::getBoundsInScreen)
            println("tapping the card at $at")
            tap(at.exactCenterX(), at.exactCenterY())
            val deadline = System.currentTimeMillis() + 10_000
            while (find("Playing in Netflix") == null) {
                check(System.currentTimeMillis() < deadline) { shot("playing_sheet"); "the full view did not open; screen shows ${texts()}" }
                Thread.sleep(200)
            }
            Thread.sleep(1_500)
            shot("playing_sheet")
            container.nowPlaying.seek(1500.0)
            while (airPlay.seeks.isEmpty()) Thread.sleep(50)
            instrumentation.runOnMainSync { activity.finish() }
        } finally {
            // Left open after a failure, it would cover every test after this one.
            instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
            container.nowPlaying.endSetup()
            container.nowPlaying.turnOff()
            container.airPlayPort = AIRPLAY_PORT
            airPlay.close()
        }
    }

    private fun waitFor(text: String) {
        val deadline = System.currentTimeMillis() + 15_000
        while (find(text) == null) {
            check(System.currentTimeMillis() < deadline) { "\"$text\" did not appear; screen shows ${texts()}" }
            Thread.sleep(200)
        }
    }

    /** Taps until it has had its effect: a busy emulator loses a touch now and then. */
    private fun tapUntil(text: String, done: () -> Boolean) {
        repeat(4) {
            tapText(text)
            val deadline = System.currentTimeMillis() + 6_000
            while (System.currentTimeMillis() < deadline) {
                if (done()) return
                Thread.sleep(200)
            }
            println("tapping \"$text\" had no effect")
        }
        error("\"$text\" does not react to taps; screen shows ${texts()}")
    }

    private fun tapText(text: String) {
        waitFor(text)
        val at = Rect().also(find(text)!!::getBoundsInScreen)
        println("tapping \"$text\" at $at")
        tap(at.exactCenterX(), at.exactCenterY())
    }

    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() }

    private fun demoBar(command: String) = shell("am broadcast -a com.android.systemui.demo -e command $command")

    /** A lighthouse at dusk, drawn here so that no picture shows anybody's film. */
    private fun poster(): Bitmap = Bitmap.createBitmap(800, 1200, Bitmap.Config.ARGB_8888).also { bitmap ->
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        fun fill(top: Float, bottom: Float, vararg colors: Int) {
            paint.shader = LinearGradient(0f, top, 0f, bottom, colors, null, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, top, 800f, bottom, paint)
        }
        fill(0f, 820f, Color.rgb(33, 24, 58), Color.rgb(108, 58, 98), Color.rgb(236, 124, 92), Color.rgb(255, 205, 140))
        fill(820f, 1200f, Color.rgb(150, 82, 92), Color.rgb(38, 26, 56))
        paint.shader = null
        paint.color = Color.rgb(255, 232, 190)
        canvas.drawArc(180f, 700f, 420f, 940f, 180f, 180f, true, paint)
        paint.color = Color.argb(90, 255, 232, 190)
        for (line in 0 until 6) canvas.drawRoundRect(200f + line * 14, 846f + line * 34, 400f - line * 14, 854f + line * 34, 4f, 4f, paint)
        paint.color = Color.argb(70, 255, 240, 200)
        canvas.drawPath(Path().apply { moveTo(585f, 372f); lineTo(0f, 190f); lineTo(0f, 420f); close() }, paint)
        paint.color = Color.rgb(24, 17, 38)
        canvas.drawPath(Path().apply { moveTo(400f, 1200f); lineTo(470f, 960f); quadTo(600f, 870f, 800f, 900f); lineTo(800f, 1200f); close() }, paint)
        canvas.drawPath(Path().apply { moveTo(556f, 420f); lineTo(634f, 420f); lineTo(660f, 910f); lineTo(530f, 910f); close() }, paint)
        canvas.drawRect(536f, 404f, 654f, 422f, paint)
        canvas.drawPath(Path().apply { moveTo(552f, 340f); lineTo(595f, 296f); lineTo(638f, 340f); close() }, paint)
        paint.color = Color.rgb(255, 226, 160)
        canvas.drawRect(566f, 340f, 624f, 404f, paint)
    }

    @Test
    fun coverQuestionAndStorePictures() = waiting(limitMs = 420_000) {
        val title = "youtube://www.youtube.com/watch?v=aqz-KE-bpKQ"
        val names = listOf("Matinee", "Reelhouse", "Vinyl Room", "Fieldcast", "Night Owl", "Storybook", "Trailhead", "Kitchen Table", "Arcade Row", "Weather")
        val usual = tv.responder
        tv.responder = { name, _ -> if (name == "FetchLaunchableApplicationsEvent") names.associateBy { "app.example." + it.filter(Char::isLetter) } else tv.defaultReply(name) }
        val airPlay = FakeAirPlayTv()
        container.airPlayPort = airPlay.port
        shell("settings put global sysui_demo_allowed 1")
        demoBar("clock -e hhmm 2130")
        demoBar("notifications -e visible false")
        demoBar("battery -e level 100 -e plugged false")
        demoBar("network -e wifi show -e level 4 -e fully true")
        demoBar("network -e mobile hide")
        try {
            fun open(screen: String) = instrumentation.startActivitySync(
                Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_SCREEN, screen).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            )
            open("remote")
            container.remoteController.state.first { it.connection == ConnectionState.Ready }
            container.refreshApps()
            val picks = names.take(4).map { "app.example." + it.filter(Char::isLetter) }
            picks.forEach { container.appsRepository.toggleFavorite(it) }
            container.nowPlaying.startSetup()
            container.nowPlaying.setup.first { it is NowPlayingSetup.EnterPin }
            container.nowPlaying.submitPin("3939")
            container.nowPlaying.state.first { it.link == NowPlayingLink.CONNECTED }
            tv.sendEvent("_iMC", mapOf("_mcF" to 0x602L))

            // The app on the TV names an address: the question comes up, and the answer is kept.
            airPlay.play("The Lamp Room", 600.0, artworkUrl = "https://covers.example.com/lamp.jpg", appName = "Matinee")
            waitFor("Download this cover?")
            Thread.sleep(1_000)
            shot("cover_question")
            tapUntil("Don’t download") { find("Don’t download") == null }
            assertEquals(false, container.settingsRepository.settings.first { it.coverDownloads != null }.coverDownloads)
            assertNull(container.nowPlaying.coverQuestion.first { it == null })

            airPlay.artwork = ByteArrayOutputStream().also { poster().compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()
            airPlay.play("The Ferry", 1200.0, appName = "Matinee")
            withTimeoutOrNull(30_000) { container.cover.first { it != null } }
                ?: error("no cover; playing ${container.nowPlaying.state.value.playing}; log ${container.connectionLog.lines.value.takeLast(15)}")
            Thread.sleep(2_500)
            shot("store_remote")
            val content = container.widgetContent.first { it.art != null }
            for ((size, view) in widgets(content)) {
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                instrumentation.runOnMainSync { view.draw(Canvas(bitmap)) }
                save("store_widget_${size.width.toInt()}x${size.height.toInt()}", bitmap)
            }
            for (way in ColorWay.entries) {
                val view = widgets(content.copy(colorWay = way)).getValue(SizeF(270f, 270f))
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                instrumentation.runOnMainSync { view.draw(Canvas(bitmap)) }
                save("store_look_${way.name}", bitmap)
            }
            // The store pictures show the look the app comes with; aluminum is kept as an extra.
            container.settingsRepository.setColorWay(ColorWay.ALUMINUM)
            Thread.sleep(3_000)
            shot("store_remote_ALUMINUM")
            for ((size, view) in widgets(content.copy(colorWay = ColorWay.ALUMINUM))) {
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                instrumentation.runOnMainSync { view.draw(Canvas(bitmap)) }
                save("store_widget_ALUMINUM_${size.width.toInt()}x${size.height.toInt()}", bitmap)
            }
            container.settingsRepository.setColorWay(ColorWay.DEFAULT)
            Thread.sleep(3_000)
            instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
            Thread.sleep(4_000)
            shot("store_shade")
            instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
            Thread.sleep(2_000)
            container.appsRepository.saveTitle(TvApp(title, "Building a lighthouse"))
            tapUntil("Harbor Lights") { find("Playing in Matinee") != null }
            Thread.sleep(1_500)
            shot("store_playing")
            for (screen in listOf(MainActivity.SCREEN_APPS, MainActivity.SCREEN_PRIVACY, MainActivity.SCREEN_ABOUT, MainActivity.SCREEN_SETTINGS)) {
                open(screen)
                Thread.sleep(3_000)
                shot("store_$screen")
            }
            context.startActivity(
                Intent(context, ShareActivity::class.java).setAction(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, title).putExtra(Intent.EXTRA_SUBJECT, "Building a lighthouse").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            waitFor("Sent to the TV.")
            Thread.sleep(2_000)
            shot("store_share")
            container.offerShared(null)
        } finally {
            withContext(NonCancellable) {
                container.nowPlaying.endSetup()
                container.nowPlaying.turnOff()
                container.airPlayPort = AIRPLAY_PORT
                airPlay.close()
                demoBar("exit")
                container.settingsRepository.setColorWay(ColorWay.DEFAULT)
                container.appsRepository.removeTitle(title)
                container.appsRepository.library.first().favoriteIds.forEach { container.appsRepository.toggleFavorite(it) }
                tv.responder = usual
                container.refreshApps()
            }
        }
    }

    /** Lets the TV fall asleep until its wake button is pressed once more. */
    private fun sleep() {
        val usual = tv.responder
        fun wakes() = tv.messages.count { it.name == "_hidC" && it.content["_hidC"] == HidButton.WAKE.code.toLong() }
        val before = wakes()
        tv.responder = { name, content -> if (name == "FetchAttentionState" && wakes() == before) mapOf("state" to 1L) else usual(name, content) }
    }

    @Test
    fun aSharedLinkOpensOnTheTvAndCanBeSaved() = waiting(limitMs = 300_000) {
        val saved = "youtube://www.youtube.com/watch?v=aqz-KE-bpKQ"
        // From outside the app, as YouTube does it, through the declared filter rather than the class name.
        fun share() = shell("am start -a android.intent.action.SEND -t text/plain -p ${context.packageName} --es android.intent.extra.TEXT https://youtu.be/aqz-KE-bpKQ?si=abc --es android.intent.extra.SUBJECT Bunny")
        fun launches() = tv.messages.count { it.name == "_launchApp" }
        share()
        assertEquals(mapOf("_urlS" to saved), tv.awaitMessage("_launchApp", timeoutMs = 30_000).content)
        waitFor("Sent to the TV.")
        for (seconds in listOf(1, 2, 4)) {
            Thread.sleep(seconds * 1_000L)
            shot("share_opened_$seconds")
        }
        try {
            // The remote is there; the note covers the TV's name but not the buttons.
            waitFor("Keyboard")
            tapText("Open again")
            tv.awaitMessage("_launchApp", timeoutMs = 20_000, skip = 1)
            tapText("Save")
            val library = withTimeoutOrNull(20_000) { container.appsRepository.library.first { it.titles.isNotEmpty() } }
                ?: error("nothing was saved; still offered: ${container.sharedTitle.value}; screen shows ${texts()}; log ${container.connectionLog.lines.value.takeLast(15)}")
            assertEquals(listOf(TvApp(saved, "Bunny")), library.titles)
            assertNull(container.sharedTitle.value)
            Thread.sleep(1_500)
            shot("share_saved")

            // Shared once more, there is nothing left to save, and the full sheet is a tap away.
            share()
            tv.awaitMessage("_launchApp", timeoutMs = 20_000, skip = 2)
            waitFor("More")
            assertNull(find("Save"))
            tapText("More")
            tapText("Open on the TV")
            tv.awaitMessage("_launchApp", timeoutMs = 20_000, skip = 3)
            waitFor("Sent to the TV.")
            tapText("Wrong title? Try another way")
            assertEquals(mapOf("_urlS" to "youtube://watch/aqz-KE-bpKQ"), tv.awaitMessage("_launchApp", timeoutMs = 20_000, skip = 4).content)
            waitFor("Sent to the TV.")
            tapText("Close")

            assertTrue("the TV's question is answered", tv.messages.any { it.name == "_hidC" && it.content["_hidC"] == HidButton.SELECT.code.toLong() })

            // Asleep, the TV is only turned on after a yes.
            sleep()
            val sent = launches()
            share()
            waitFor("The TV is asleep.")
            Thread.sleep(1_000)
            shot("share_asleep")
            assertEquals(sent, launches())
            tapText("Turn on and open")
            // The remote does not wait for the TV.
            waitFor("Keyboard")
            awaitPress(HidButton.WAKE)
            tv.awaitMessage("_launchApp", timeoutMs = 30_000, skip = sent)
            waitFor("Sent to the TV.")
            container.offerShared(null)

            // The TV says no.
            tv.errorFor = mapOf("_launchApp" to "Open URL failed")
            share()
            waitFor("The TV would not open this link. The app may not be installed there, or it does not take links like this one.")
            Thread.sleep(3_000)
            shot("share_refused")
            tv.errorFor = emptyMap()
            tapText("Close")

            // Starred, it takes a place on the widget and opens from there in the form that was chosen.
            container.remoteController.connect()
            container.appsRepository.library.first { it.apps.size == 5 }
            container.appsRepository.toggleFavorite(saved)
            container.appsRepository.library.first { saved in it.favoriteIds }
            val before = tv.messages.count { it.name == "_launchApp" }
            val view = widgets().getValue(SizeF(270f, 270f))
            instrumentation.runOnMainSync { view.findViewById<View>(R.id.widget_app_1).performClick() }
            assertEquals(mapOf("_urlS" to "youtube://watch/aqz-KE-bpKQ"), tv.awaitMessage("_launchApp", timeoutMs = 20_000, skip = before).content)
            val activity = instrumentation.startActivitySync(
                Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_SCREEN, MainActivity.SCREEN_APPS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            )
            waitFor("Bunny")
            shot("saved_titles")
            sleep()
            tapText("Bunny")
            waitFor("Turn the TV on?")
            Thread.sleep(1_000)
            shot("wake_question")
            val asked = tv.messages.count { it.name == "_launchApp" }
            tapText("Turn on and open")
            tv.awaitMessage("_launchApp", timeoutMs = 30_000, skip = asked)
            instrumentation.runOnMainSync { activity.finish() }
        } finally {
            withContext(NonCancellable) {
                tv.errorFor = emptyMap()
                container.offerShared(null)
                container.appsRepository.removeTitle(saved)
                container.appsRepository.setLinkForm(TvLink.Service.YOUTUBE, 0)
            }
        }
    }

    @Test
    fun pairingFromTheListToTheRemote() = waiting(limitMs = 240_000) {
        val usual = container.discovery
        val found = MutableStateFlow<List<DiscoveredDevice>>(emptyList())
        container.discovery = DeviceDiscovery { found }
        container.remoteController.forget()
        container.settingsRepository.setColorWay(ColorWay.DEFAULT)
        shell("settings put global sysui_demo_allowed 1")
        demoBar("clock -e hhmm 0930")
        demoBar("notifications -e visible false")
        demoBar("battery -e level 100 -e plugged false")
        demoBar("network -e wifi show -e level 4 -e fully true")
        demoBar("network -e mobile hide")
        try {
            val activity = instrumentation.startActivitySync(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            waitFor("Choose a TV")
            shot("store_pair_search")
            found.value = listOf(
                DiscoveredDevice("Living Room", "127.0.0.1", tv.port, "AppleTV14,1", null),
                DiscoveredDevice("Bedroom", "127.0.0.1", 1, "AppleTV5,3", null),
            )
            waitFor("Apple TV 4K")
            Thread.sleep(2_000)
            shot("store_pair_list")
            tapText("Living Room")
            waitFor("Enter the PIN shown on Living Room.")
            Thread.sleep(3_000)
            shot("store_pair_empty")
            shell("input text 393")
            Thread.sleep(2_000)
            shot("store_pair_pin")
            shell("input text 9")
            container.remoteController.state.first { it.device?.name == "Living Room" && it.connection == ConnectionState.Ready }
            Thread.sleep(2_000)
            shot("store_pair_done")
            instrumentation.runOnMainSync { activity.finish() }
        } finally {
            withContext(NonCancellable) {
                container.discovery = usual
                container.settingsRepository.setColorWay(ColorWay.DEFAULT)
                demoBar("exit")
            }
        }
    }

    @Test
    fun widgetSettingsOpen() = waiting {
        val activity = instrumentation.startActivitySync(Intent(context, WidgetSettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        Thread.sleep(1_500)
        shot("widget_settings")
        // Its own apps: starts from what the widgets show, and what is tapped goes last.
        container.remoteController.connect()
        val library = container.appsRepository.library.first { library -> library.apps.any { it.name == "Plex" } }
        val shown = library.quickPicks(8).map { it.id }
        val repository = container.settingsRepository
        try {
            tapText("Choose")
            waitFor("Plex Watchlist")
            Thread.sleep(1_000)
            assertEquals(shown, repository.settings.first { it.widgetApps != null }.widgetApps)
            tapText("Plex Watchlist")
            assertEquals(shown + "plex://watchlist", repository.settings.first { it.widgetApps != shown }.widgetApps)
            container.widgetContent.first { content -> content.apps.lastOrNull()?.name == "Plex Watchlist" }
            Thread.sleep(500)
            shot("widget_apps")
        } finally {
            repository.setWidgetApps(null)
        }
        instrumentation.runOnMainSync { activity.finish() }
    }

    private fun nodes(): List<AccessibilityNodeInfo> {
        val seen = visible()
        // The emulator's own launcher freezes now and then, and its dialog covers whatever is being tested.
        if (seen.none { it.text?.toString()?.let { text -> text.endsWith("isn't responding") && "Potat" !in text } == true }) return seen
        seen.firstOrNull { it.text?.toString() == "Wait" }?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        Thread.sleep(1_500)
        return visible()
    }

    private fun visible(): List<AccessibilityNodeInfo> {
        val found = ArrayList<AccessibilityNodeInfo>()
        fun visit(node: AccessibilityNodeInfo?) {
            if (node == null) return
            found += node
            for (index in 0 until node.childCount) visit(node.getChild(index))
        }
        visit(instrumentation.uiAutomation.rootInActiveWindow)
        return found
    }

    private fun texts() = nodes().mapNotNull { it.text?.toString() }
    private fun find(text: String) = nodes().firstOrNull { it.text?.toString() == text }

    private fun tap(x: Float, y: Float) {
        // Right after it starts, the emulator refuses a touch now and then. One it refused never reached the app, so it can be sent again.
        repeat(5) {
            val down = SystemClock.uptimeMillis()
            if (touch(MotionEvent.ACTION_DOWN, down, down, x, y)) {
                check(touch(MotionEvent.ACTION_UP, down, down + 60, x, y)) { "the finger was not lifted" }
                return
            }
            println("tap refused, trying again")
            Thread.sleep(1_000)
        }
        error("tap was not delivered")
    }

    private fun touch(action: Int, down: Long, time: Long, x: Float, y: Float): Boolean {
        val event = MotionEvent.obtain(down, time, action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        return instrumentation.uiAutomation.injectInputEvent(event, true).also { event.recycle() }
    }

    private fun shot(name: String) {
        instrumentation.uiAutomation.takeScreenshot()?.let { save(name, it) }
    }

    @Test
    fun plexIsSearchedFromThePhone() = waiting(limitMs = 180_000) {
        val plex = TvApp("com.plexapp.plex", "Plex")
        container.remoteController.connect()
        container.appsRepository.library.first { plex in it.apps }
        // Opened without a text, it asks for one; that comes from the phone's keyboard.
        context.startActivity(SearchActivity.intent(context, plex).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        waitFor("Search Plex")
        Thread.sleep(2_000)
        shot("search_plex")
        // One at a time: sent together, a busy emulator loses some of them on the way to the window.
        for (letter in "Severance") shell("input text $letter")
        waitFor("Severance")
        val usual = tv.responder
        tv.responder = { name, content -> if (name == "_tiStart" && tv.messages.any { it.content["_urlS"] == "plex://search" }) mapOf("_tiD" to tv.focusedField()) else usual(name, content) }
        tapText("Search")
        assertEquals(mapOf("_urlS" to "plex://search"), tv.awaitMessage("_launchApp", timeoutMs = 20_000).content)
        tv.awaitMessage("_tiC", timeoutMs = 20_000, skip = 1)
        waitFor("Keyboard")
        shot("search_plex_remote")
        assertTrue("OK would have typed a letter", tv.messages.none { it.name == "_hidC" && it.content["_hidC"] == HidButton.SELECT.code.toLong() })
    }

    @Test
    fun appsOfferTheirPages() = waiting(limitMs = 180_000) {
        val plex = TvApp("com.plexapp.plex", "Plex")
        container.remoteController.connect()
        container.appsRepository.library.first { plex in it.apps }
        val activity = instrumentation.startActivitySync(
            Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_SCREEN, MainActivity.SCREEN_APPS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        )
        fun hold() {
            waitFor("Plex")
            val row = generateSequence(find("Plex")) { it.parent }.firstOrNull { it.isLongClickable }
            check(checkNotNull(row) { "nothing to hold; screen shows ${texts()}" }.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) { "Plex could not be held" }
            waitFor("Plex Watchlist")
            Thread.sleep(1_000)
        }
        hold()
        assertTrue("${texts()}", texts().containsAll(listOf("Plex Home", "Search Plex", "Add to home screen")))
        shot("app_pages")
        val before = tv.messages.count { it.name == "_launchApp" }
        tapText("Plex Watchlist")
        assertEquals(mapOf("_urlS" to "plex://watchlist"), tv.awaitMessage("_launchApp", timeoutMs = 20_000, skip = before).content)
        hold()
        tapText("Add to home screen")
        waitFor("Cancel")
        Thread.sleep(1_000)
        assertTrue("${texts()}", texts().containsAll(listOf("Plex", "Plex Home", "Plex Watchlist", "Search Plex")))
        shot("app_pages_icon")
        tapText("Cancel")
        instrumentation.runOnMainSync { activity.finish() }
    }

    @Test
    fun iconShortcutsWork() = waiting {
        context.startActivity(
            Intent(context, ShortcutActivity::class.java).setAction(Intent.ACTION_VIEW).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(QuickControl.EXTRA_ACTION, RemoteAction.PLAY_PAUSE.name),
        )
        awaitPress(HidButton.PLAY_PAUSE)
    }

    @Test
    fun theIconCanBeChanged() {
        fun onHomeScreen() = context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName), 0).map { it.activityInfo.name }
            // The test app has a second icon, for the link board.
            .filterNot { ".board." in it }
        try {
            for (icon in AppIcon.entries) {
                container.setIcon(icon)
                assertEquals(icon, AppIcon.current(context))
                assertEquals(listOf(icon.component(context).className), onHomeScreen())
            }
        } finally {
            container.setIcon(AppIcon.DUSK)
        }
        assertEquals(listOf(AppIcon.DUSK.component(context).className), onHomeScreen())
    }

    @Test
    fun theScreensOpen() = waiting(limitMs = 180_000) {
        for (screen in listOf("remote", MainActivity.SCREEN_APPS, MainActivity.SCREEN_SETTINGS)) {
            val activity = instrumentation.startActivitySync(
                Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_SCREEN, screen).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            )
            assertNotNull(activity)
            container.remoteController.state.first { it.connection == ConnectionState.Ready }
            Thread.sleep(3_000)
            instrumentation.uiAutomation.takeScreenshot()?.let { save("screen_$screen", it) }
            if (screen == MainActivity.SCREEN_SETTINGS) {
                nodes().filter { it.isScrollable }.maxByOrNull { node -> Rect().also(node::getBoundsInScreen).height() }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                Thread.sleep(1_500)
                shot("screen_settings_haptics")
                var tries = 0
                do {
                    check(++tries <= 4) { shot("haptics_stuck"); "tapping Strong changed nothing; screen shows ${texts()}" }
                    tapText("Strong")
                    val chosen = withTimeoutOrNull(4_000) { container.settingsRepository.settings.first { it.hapticStrength == HapticStrength.STRONG } }
                } while (chosen == null)
                println("Strong was chosen after $tries tap(s)")
                container.settingsRepository.setHapticStrength(HapticStrength.LIGHT)
                val until = System.currentTimeMillis() + 40_000
                while (find("Version history") == null && System.currentTimeMillis() < until) {
                    nodes().filter { it.isScrollable }.maxByOrNull { node -> Rect().also(node::getBoundsInScreen).height() }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                    Thread.sleep(1_500)
                }
                tapText("Version history")
                val version = "The first version on Google Play"
                // The first version is at the end of a list that grows with every release, so it may need scrolling to.
                val untilFirst = System.currentTimeMillis() + 40_000
                while (texts().none { version in it }) {
                    check(System.currentTimeMillis() < untilFirst) { "no version history; screen shows ${texts()}" }
                    nodes().filter { it.isScrollable }.maxByOrNull { node -> Rect().also(node::getBoundsInScreen).height() }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                    Thread.sleep(1_000)
                }
                shot("history")
            }
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
}
