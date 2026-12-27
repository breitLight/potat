package com.jrs8205.appletvremote.nowplaying

import com.jrs8205.appletvremote.data.AirPlayRepository
import com.jrs8205.appletvremote.data.DeviceRepository
import com.jrs8205.appletvremote.data.FakeDataStore
import com.jrs8205.appletvremote.data.IdentityRepository
import com.jrs8205.appletvremote.data.PairedDevice
import com.jrs8205.appletvremote.data.SecretCipher
import com.jrs8205.appletvremote.data.SettingsRepository
import com.jrs8205.appletvremote.discovery.DeviceDiscovery
import com.jrs8205.appletvremote.protocol.airplay.FakeAirPlayTv
import com.jrs8205.appletvremote.protocol.companion.FakeAppleTv
import com.jrs8205.appletvremote.protocol.companion.PlainSocketConnector
import com.jrs8205.appletvremote.protocol.crypto.Ed25519KeyPair
import com.jrs8205.appletvremote.protocol.crypto.SecureRandomSource
import com.jrs8205.appletvremote.protocol.pairing.ControllerIdentity
import com.jrs8205.appletvremote.protocol.pairing.FakeAccessory
import com.jrs8205.appletvremote.protocol.pairing.PairSetup
import com.jrs8205.appletvremote.remote.ConnectionLog
import com.jrs8205.appletvremote.remote.RemoteController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

@OptIn(ExperimentalStdlibApi::class)
class NowPlayingManagerTest {

    private val cipher = object : SecretCipher {
        override fun wrap(secret: ByteArray): String = secret.toHexString()
        override fun unwrap(wrapped: String): ByteArray = wrapped.hexToByteArray()
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val store = FakeDataStore()
    private val devices = DeviceRepository(store, cipher)
    private val remote = FakeAppleTv()
    private val tv = FakeAirPlayTv()
    private val log = ConnectionLog(logcat = {})
    private val fetched = CopyOnWriteArrayList<String>()
    private val failures = ArrayDeque<Exception>()
    private val controller = controller()
    private val manager = NowPlayingManager(
        scope, controller, AirPlayRepository(store, cipher), PlainSocketConnector, "Potat", log,
        coverDownloads = SettingsRepository(store).settings.map { it.coverDownloads }, fetchImage = { url -> fetched += url; failures.removeFirstOrNull()?.let { throw it }; url.toByteArray() }, port = { tv.port }, firstRetryMs = 50, lastRetryMs = 200, artworkPatienceMs = 50,
        artworkRetriesMs = List(6) { 100L }, downloadRetriesMs = listOf(20, 20, 20),
    )

    private fun controller() = RemoteController(
        scope = scope,
        deviceRepository = devices,
        identityRepository = IdentityRepository(store),
        connector = PlainSocketConnector,
        discovery = DeviceDiscovery { flowOf(emptyList()) },
        clientName = "Potat",
        clientModel = "Test",
        log = log,
    )

    @After
    fun tearDown() {
        scope.cancel()
        remote.close()
        tv.close()
    }

    private fun test(block: suspend () -> Unit) = runBlocking { withTimeout(20_000) { block() } }

    private suspend fun connectRemote() {
        val setup = PairSetup(ControllerIdentity("3b1a0c2e-7d4f-4a2b-9c1d-5e6f7a8b9c0d", Ed25519KeyPair.generate(SecureRandomSource), "Remote"), SecureRandomSource)
        val m4 = remote.accessory.handleSetupM3(setup.m3(remote.accessory.handleSetupM1(setup.m1()), "3939"))
        devices.save(PairedDevice("Living Room", "127.0.0.1", remote.port, setup.finish(remote.accessory.handleSetupM5(setup.m5(m4)))))
        controller.state.first { it.device != null }
        controller.connect()
    }

    private suspend fun setUp() {
        connectRemote()
        manager.state.first { it.link == NowPlayingLink.NOT_SET_UP }
        manager.startSetup()
        manager.setup.first { it is NowPlayingSetup.EnterPin }
        manager.submitPin("3939")
        manager.setup.first { it == NowPlayingSetup.Done }
        manager.state.first { it.link == NowPlayingLink.CONNECTED }
    }

    @Test
    fun pairsWithAPinAndShowsWhatPlays() = test {
        tv.artwork = byteArrayOf(1, 2, 3)
        setUp()
        assertNull(manager.state.value.playing)
        tv.play("The Ferry", 1200.0)

        val playing = manager.state.first { it.artwork != null }.playing!!

        assertEquals("Harbor Lights", playing.headline)
        assertEquals("S2 E3 · The Ferry", playing.detail)
        assertEquals("Netflix", playing.appName)
        assertEquals("The Ferry", manager.state.value.artwork!!.id)
        manager.seek(1500.0)
        while (tv.seeks.isEmpty()) delay(10)
        assertEquals(listOf(1500.0), tv.seeks.toList())
    }

    @Test
    fun aWrongPinShowsANewOne() = test {
        connectRemote()
        manager.startSetup()
        manager.setup.first { it == NowPlayingSetup.EnterPin(lastWasWrong = false) }
        manager.submitPin("1111")
        manager.setup.first { it == NowPlayingSetup.EnterPin(lastWasWrong = true) }
        assertEquals(2, tv.pinsShown)
        manager.submitPin("3939")
        manager.setup.first { it == NowPlayingSetup.Done }
    }

    @Test
    fun anOldPictureIsNotShownWithANewTitle() = test {
        tv.artwork = byteArrayOf(1)
        setUp()
        tv.play("One", 0.0)
        manager.state.first { it.artwork != null }
        tv.artwork = null
        tv.play("Two", 0.0)
        assertNull(manager.state.first { it.playing?.title == "Two" }.artwork)
    }

    @Test
    fun comesBackAfterTheConnectionDrops() = test {
        setUp()
        tv.play("The Ferry", 1200.0)
        manager.state.first { it.playing != null }
        tv.drop()
        manager.state.first { it.link != NowPlayingLink.CONNECTED }
        manager.state.first { it.playing != null }
        assertEquals(2, tv.sessions)
    }

    @Test
    fun otherSettingsDoNotRestartTheConnection() = test {
        setUp()
        repeat(3) { SettingsRepository(store).setReadyMinutes(it) }
        delay(300)
        assertEquals(NowPlayingLink.CONNECTED, manager.state.value.link)
        assertEquals(1, tv.sessions)
    }

    @Test
    fun aForgottenPairingAsksToBeSetUpAgain() = test {
        setUp()
        tv.accessory = FakeAccessory(tv.pin)
        tv.drop()
        manager.state.first { it.link == NowPlayingLink.REJECTED }
        manager.startSetup()
        manager.setup.first { it is NowPlayingSetup.EnterPin }
        manager.submitPin("3939")
        manager.state.first { it.link == NowPlayingLink.CONNECTED }
    }

    @Test
    fun stopsWithTheRemoteAndWhenTurnedOff() = test {
        setUp()
        controller.onAppForeground()
        controller.hold()
        controller.onAppBackground(keepAlive = false)
        controller.release()
        manager.state.first { it.link == NowPlayingLink.IDLE }
        controller.connect()
        manager.state.first { it.link == NowPlayingLink.CONNECTED }
        manager.turnOff()
        manager.state.first { it.link == NowPlayingLink.NOT_SET_UP }
        assertTrue(manager.state.value.playing == null)
    }

    @Test
    fun aCoverOnTheWebIsFetchedOnlyOnceTheUserAgrees() = test {
        val settings = SettingsRepository(store)
        setUp()
        tv.play("The Ferry", 1200.0, artworkUrl = "https://covers.example.com/ferry.jpg")

        assertEquals("covers.example.com", manager.coverQuestion.first { it != null })
        assertTrue("fetched before anyone agreed", fetched.isEmpty())
        settings.setCoverDownloads(true)
        assertEquals("The Ferry", manager.state.first { it.artwork != null }.artwork!!.id)
        assertNull(manager.coverQuestion.value)

        settings.setCoverDownloads(false)
        manager.state.first { it.artwork == null }
        tv.play("The Pier", 10.0, artworkUrl = "https://covers.example.com/pier.jpg")
        manager.state.first { it.playing?.title == "The Pier" }
        delay(300)
        assertEquals(listOf("https://covers.example.com/ferry.jpg"), fetched.toList())
        assertNull(manager.coverQuestion.value)
    }

    @Test
    fun aCoverIsAskedForEvenWhenTheAppDoesNotSayItHasOne() = test {
        tv.artwork = byteArrayOf(1)
        setUp()
        tv.play("The Ferry", 1200.0, artworkId = null)
        manager.state.first { it.artwork != null }
    }

    @Test
    fun theLogSaysHowACoverCameButNotWhatPlays() = test {
        val settings = SettingsRepository(store)
        settings.setCoverDownloads(true)
        setUp()
        tv.play("The Ferry", 1200.0, artworkUrl = "https://covers.example.com/ferry.jpg")
        manager.state.first { it.artwork != null }

        val lines = log.lines.value.filter { "cover: " in it }
        assertTrue("$lines", lines.any { "com.netflix.Netflix says cover=true, web=covers.example.com, id=cover" in it })
        assertTrue("$lines", lines.any { "from the TV, try 1: no picture" in it })
        assertTrue("$lines", lines.any { "from the web, try 1: " in it })
        assertTrue("$lines", lines.none { "ferry" in it.lowercase() })
    }

    @Test
    fun aCoverTheTvHasOnlyLaterStillArrives() = test {
        setUp()
        tv.play("The Ferry", 1200.0)
        log.lines.first { lines -> lines.any { "from the TV, try 4: no picture" in it } }
        tv.artwork = byteArrayOf(1)
        assertEquals("The Ferry", manager.state.first { it.artwork != null }.artwork!!.id)
    }

    @Test
    fun aDownloadThatFailsIsTriedAgainUnlessTheServerHasNoSuchCover() = test {
        SettingsRepository(store).setCoverDownloads(true)
        setUp()
        failures += listOf(IOException("covers.example.com/ferry.jpg"), CoverRefused("HTTP 503", final = false))
        tv.play("The Ferry", 1200.0, artworkUrl = "https://covers.example.com/ferry.jpg")
        manager.state.first { it.artwork != null }
        assertEquals(3, fetched.size)
        assertTrue(log.lines.value.none { "ferry" in it.lowercase() })

        failures += CoverRefused("HTTP 404", final = true)
        tv.play("The Pier", 10.0, artworkUrl = "https://covers.example.com/pier.jpg")
        log.lines.first { lines -> lines.any { "HTTP 404" in it } }
        delay(200)
        assertEquals(4, fetched.size)
    }

    @Test
    fun nobodyIsAskedWhenTheTvSendsTheCover() = test {
        tv.artwork = byteArrayOf(1)
        setUp()
        tv.play("The Ferry", 1200.0, artworkUrl = "https://covers.example.com/ferry.jpg")
        manager.state.first { it.artwork != null }
        delay(300)
        assertNull(manager.coverQuestion.value)
        assertTrue(fetched.isEmpty())
    }
}
