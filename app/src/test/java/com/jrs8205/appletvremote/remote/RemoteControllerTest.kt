package com.jrs8205.appletvremote.remote

import com.jrs8205.appletvremote.control.LinkResult
import com.jrs8205.appletvremote.control.TvApp
import com.jrs8205.appletvremote.data.DeviceRepository
import com.jrs8205.appletvremote.data.FakeDataStore
import com.jrs8205.appletvremote.data.IdentityRepository
import com.jrs8205.appletvremote.data.PairedDevice
import com.jrs8205.appletvremote.data.PlainCipher
import com.jrs8205.appletvremote.discovery.DeviceDiscovery
import com.jrs8205.appletvremote.discovery.DiscoveredDevice
import com.jrs8205.appletvremote.protocol.companion.ConnectionState
import com.jrs8205.appletvremote.protocol.companion.FakeAppleTv
import com.jrs8205.appletvremote.protocol.companion.HidButton
import com.jrs8205.appletvremote.protocol.companion.PlainSocketConnector
import com.jrs8205.appletvremote.protocol.crypto.Ed25519KeyPair
import com.jrs8205.appletvremote.protocol.crypto.SecureRandomSource
import com.jrs8205.appletvremote.protocol.pairing.ControllerIdentity
import com.jrs8205.appletvremote.protocol.pairing.Credentials
import com.jrs8205.appletvremote.protocol.pairing.FakeAccessory
import com.jrs8205.appletvremote.protocol.pairing.PairSetup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList

class RemoteControllerTest {

    private val identity = ControllerIdentity("3b1a0c2e-7d4f-4a2b-9c1d-5e6f7a8b9c0d", Ed25519KeyPair.generate(SecureRandomSource), "Remote")
    private val accessory = FakeAccessory()
    private val credentials: Credentials = PairSetup(identity, SecureRandomSource).let { setup ->
        val m4 = accessory.handleSetupM3(setup.m3(accessory.handleSetupM1(setup.m1()), "3939"))
        setup.finish(accessory.handleSetupM5(setup.m5(m4)))
    }
    private val tv = FakeAppleTv(accessory)
    private val dataStore = FakeDataStore()
    private val deviceRepository = DeviceRepository(dataStore, PlainCipher())
    private val discovered = MutableStateFlow<List<DiscoveredDevice>>(emptyList())
    private val lines = CopyOnWriteArrayList<String>()
    private val log = ConnectionLog(sink = lines::add, logcat = {})
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val timings = RemoteController.Timings(
        backgroundDisconnectMs = 200,
        wakeRetryDelayMs = 100,
        wakeConnectAttempts = 3,
        addressRefreshMs = 500,
        searchFieldMs = 2_000,
        searchPollMs = 50,
        playStateMs = 300,
        repeatGapMs = 5,
        statusMs = 300,
        settleMs = 20,
        promptMs = 50,
        appSearchMs = 1_500,
        appSearchOpenMs = 20,
        keyboardQuietMs = 20,
    )
    private val controller = RemoteController(
        scope = scope,
        deviceRepository = deviceRepository,
        identityRepository = IdentityRepository(dataStore),
        connector = PlainSocketConnector,
        discovery = DeviceDiscovery { discovered },
        clientName = "Remote",
        clientModel = "Test",
        log = log,
        timings = timings,
    )
    @After
    fun tearDown() {
        scope.cancel()
        tv.close()
    }

    private fun test(block: suspend () -> Unit) = runBlocking { withTimeout(10_000) { block() } }

    private suspend fun pairWith(port: Int = tv.port) {
        deviceRepository.save(PairedDevice("Living Room", "127.0.0.1", port, credentials))
        controller.state.first { it.device != null }
    }

    private suspend fun awaitConnection(expected: ConnectionState) = controller.state.first { it.connection == expected }

    private suspend fun awaitFailure() = controller.state.first { it.connection is ConnectionState.Failed }

    /** A port nobody listens on, so connecting fails at once. */
    private fun closedPort(): Int = ServerSocket(0).use { it.localPort }

    @Test
    fun connectOpensASessionWithThePairedTv() = test {
        pairWith()
        controller.connect()
        awaitConnection(ConnectionState.Ready)
        assertEquals(1, tv.connectionCount)
    }

    @Test
    fun aFailedClientLookupDoesNotStopTheQueue() = test {
        pairWith()
        dataStore.readFailure = IOException("settings unreadable")
        controller.press(HidButton.MENU)
        controller.state.first { it.lastError != null }
        dataStore.readFailure = null

        controller.press(HidButton.MENU)

        tv.awaitMessage("_hidC")
    }

    @Test
    fun aSecondWakeUpWhileOneIsRunningIsIgnored() = test {
        pairWith()
        controller.wakeAndConnect()
        controller.wakeAndConnect()
        controller.press(HidButton.MENU)

        tv.awaitMessage("_hidC", timeoutMs = 8_000, skip = 2)

        val wakes = tv.messages.count { it.name == "_hidC" && it.content["_hidC"] == HidButton.WAKE.code.toLong() && it.content["_hBtS"] == 1L }
        assertEquals(1, wakes)
        assertEquals(1, lines.count { it.contains("wake-up started") })
    }

    @Test
    fun aPressLostToADroppedConnectionIsRetriedAtTheSameAddress() = test {
        pairWith()
        discovered.value = listOf(DiscoveredDevice("Living Room", "127.0.0.1", tv.port, "AppleTV14,1", null))
        controller.connect()
        awaitConnection(ConnectionState.Ready)
        var dropped = false
        tv.responder = { name, _ ->
            if (name == "_hidC" && !dropped) {
                dropped = true
                tv.closeConnection()
                null
            } else {
                tv.defaultReply(name)
            }
        }

        controller.press(HidButton.MENU)

        tv.awaitMessage("_hidC", skip = 1)
        assertEquals(2, tv.connectionCount)
    }

    @Test
    fun connectRequestsQueuedTogetherOpenOneSession() = test {
        // Accepts and hangs up a little later: a port that refuses at once could fail the first request before the second is made.
        val slow = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        kotlin.concurrent.thread(isDaemon = true) { runCatching { while (true) slow.accept().use { Thread.sleep(300) } } }
        pairWith(port = slow.localPort)
        controller.connect()
        controller.connect()
        awaitFailure()
        delay(1_500)
        slow.close()

        assertEquals(1, lines.count { it.contains("connecting to") })
    }

    @Test
    fun aFailedConnectDoesNotSearchForTheTv() = test {
        pairWith(port = closedPort())
        controller.connect()
        awaitFailure()
        delay(1_000)

        assertEquals(0, lines.count { it.contains("resolved by mDNS") })
    }

    @Test
    fun aFailedWakeUpIsNotRepeatedThroughAddressRecovery() = test {
        val asleep = closedPort()
        pairWith(port = asleep)
        discovered.value = listOf(DiscoveredDevice("Living Room", "127.0.0.1", asleep, "AppleTV14,1", null))

        controller.wakeAndConnect()

        controller.state.first { !it.wakingTv }
        delay(1_500)
        assertEquals(1, lines.count { it.contains("wake-up started") })
    }

    @Test
    fun aWakeUpTriesSeveralTimesAndSaysSinceWhen() = test {
        pairWith(port = closedPort())

        controller.wakeAndConnect()

        controller.state.first { it.wakeStartedAtMs != null }
        assertNull(controller.state.first { !it.wakingTv }.wakeStartedAtMs)
        assertEquals(timings.wakeConnectAttempts, lines.count { it.contains("Apple TV attempt") })
        assertTrue(lines.any { it.contains("wake-up failed") })
    }

    @Test
    fun aPowerTapWhileConnectingIsMarkedUntilTheWakeUpItStartsHasTakenOver() = test {
        // Accepts the connection and never answers, so the connect attempt stays in Connecting until pair-verify times out.
        ServerSocket(0).use { silent ->
            val held = CopyOnWriteArrayList<Socket>()
            Thread { runCatching { while (true) held += silent.accept() } }.apply { isDaemon = true }.start()
            pairWith(port = silent.localPort)
            controller.connect()
            awaitConnection(ConnectionState.Connecting)

            controller.togglePower()

            assertTrue("the queued power tap was not marked", controller.state.value.powerTapQueued)
            val handedOver = controller.state.first { !it.powerTapQueued }
            assertTrue("the mark was dropped before the wake-up had claimed the TV", handedOver.wakingTv)
            held.forEach { it.close() }
        }
    }

    @Test
    fun aPowerTapWhileConnectingIsUnmarkedOnceTheConnectedTvHasBeenToggled() = test {
        tv.responder = { name, _ ->
            if (name == "_systemInfo") Thread.sleep(800)
            tv.defaultReply(name)
        }
        pairWith()
        controller.connect()
        awaitConnection(ConnectionState.Connecting)

        controller.togglePower()

        assertTrue("the queued power tap was not marked", controller.state.value.powerTapQueued)
        val done = controller.state.first { !it.powerTapQueued }
        assertFalse(done.wakingTv)
        tv.awaitMessage("_hidC")
    }
    @Test
    fun aButtonHeldDownStaysDownUntilItIsReleased() = test {
        pairWith()
        controller.connect()
        awaitConnection(ConnectionState.Ready)

        controller.buttonDown(HidButton.RIGHT)
        tv.awaitMessage("_hidC")
        delay(300)
        assertEquals(listOf(1L), tv.messages.filter { it.name == "_hidC" }.map { it.content["_hBtS"] })
        controller.buttonUp(HidButton.RIGHT)

        val up = tv.awaitMessage("_hidC", skip = 1)
        assertEquals(HidButton.RIGHT.code.toLong(), up.content["_hidC"])
        assertEquals(2L, up.content["_hBtS"])
    }

    private fun presses(button: HidButton) =
        tv.messages.count { it.name == "_hidC" && it.content["_hidC"] == button.code.toLong() && it.content["_hBtS"] == 1L }

    @Test
    fun listsAndLaunchesApps() = test {
        tv.responder = { name, _ ->
            if (name == "FetchLaunchableApplicationsEvent") mapOf("com.netflix.Netflix" to "Netflix") else tv.defaultReply(name)
        }
        pairWith()
        assertEquals(listOf(TvApp("com.netflix.Netflix", "Netflix")), controller.fetchApps())

        controller.launchApp("com.netflix.Netflix")

        assertEquals(mapOf("_bundleID" to "com.netflix.Netflix"), tv.awaitMessage("_launchApp").content)
    }

    @Test
    fun opensLinksAndSaysHowItWent() = test {
        pairWith()
        assertEquals(LinkResult.OPENED, controller.openLink(listOf("youtube://a", "youtube://b")))
        assertEquals(mapOf("_urlS" to "youtube://a"), tv.awaitMessage("_launchApp").content)

        tv.errorFor = mapOf("_launchApp" to "Open URL failed")
        assertEquals(LinkResult.REFUSED, controller.openLink(listOf("youtube://a", "youtube://b")))
        assertEquals(listOf("youtube://a", "youtube://a", "youtube://b"), tv.messages.filter { it.name == "_launchApp" }.map { it.content["_urlS"] })
    }

    @Test
    fun answersTheQuestionOnlyForAnAppsOwnLinks() = test {
        pairWith()
        controller.openLink(listOf("https://tv.apple.com/x"), answerPrompt = true)
        controller.openLink(listOf("plex://a"), answerPrompt = false)
        controller.press(HidButton.MENU)
        tv.awaitMessage("_hidC", skip = 1)
        assertEquals(0, presses(HidButton.SELECT))

        assertEquals(LinkResult.OPENED, controller.openLink(listOf("plex://a"), answerPrompt = true))
        tv.awaitMessage("_hidC", skip = 3)
        assertEquals(1, presses(HidButton.SELECT))
    }

    @Test
    fun knowsASleepingTvAndWakesIt() = test {
        tv.responder = { name, _ -> if (name == "FetchAttentionState") mapOf("state" to if (presses(HidButton.WAKE) > 0) 3L else 1L) else tv.defaultReply(name) }
        pairWith()
        assertEquals(Readiness.ASLEEP, controller.readiness())
        assertTrue(controller.wakeAndSettle())
        assertEquals(1, presses(HidButton.WAKE))
        assertEquals(Readiness.AWAKE, controller.readiness())
    }

    @Test
    fun anUnreachableTvIsNotReady() = test {
        pairWith()
        tv.close()
        assertEquals(Readiness.UNREACHABLE, controller.readiness())
        assertEquals(false, controller.wakeAndSettle())
    }

    @Test
    fun aLinkForAnUnreachableTvIsReported() = test {
        pairWith()
        tv.close()
        assertEquals(LinkResult.UNREACHABLE, controller.openLink(listOf("youtube://a")))
    }

    @Test
    fun pauseDoesNothingWhenTheTvIsAlreadyPaused() = test {
        pairWith()
        controller.connect()
        awaitConnection(ConnectionState.Ready)
        tv.sendEvent("_iMC", mapOf("_mcF" to 1L))
        controller.state.first { it.media.flags == 1L }

        controller.setPlaying(false)
        controller.press(HidButton.MENU)
        tv.awaitMessage("_hidC")
        assertEquals(0, presses(HidButton.PLAY_PAUSE))

        controller.setPlaying(true)
        controller.press(HidButton.MENU)
        tv.awaitMessage("_hidC", skip = 5)
        assertEquals(1, presses(HidButton.PLAY_PAUSE))
    }

    @Test
    fun pauseOnAFreshSessionPressesWhenTheTvSaysNothing() = test {
        pairWith()
        controller.setPlaying(false)
        tv.awaitMessage("_hidC", skip = 1)
        assertEquals(1, presses(HidButton.PLAY_PAUSE))
    }

    @Test
    fun repeatedPressesAreAllSent() = test {
        pairWith()
        controller.pressRepeatedly(HidButton.VOLUME_UP, 4)
        tv.awaitMessage("_hidC", skip = 7)
        assertEquals(4, presses(HidButton.VOLUME_UP))
    }

    @Test
    fun powerFromTheWidgetPutsAnAwakeTvToSleep() = test {
        pairWith()
        controller.togglePowerFromOutside()
        tv.awaitMessage("_hidC", skip = 1)
        assertEquals(1, presses(HidButton.SLEEP))
        assertEquals(0, presses(HidButton.WAKE))
    }

    @Test
    fun powerFromTheWidgetWakesATvThatDoesNotAnswer() = test {
        pairWith(port = closedPort())
        controller.togglePowerFromOutside()
        controller.state.first { it.wakingTv }
    }

    @Test
    fun searchOpensTheSearchAppAndWaitsForItsField() = test {
        var opened = false
        var polls = 0
        tv.responder = { name, _ ->
            when (name) {
                "_launchApp" -> { opened = true; emptyMap() }
                "_tiStart" -> if (opened && ++polls >= 3) mapOf("_tiD" to tv.focusedField()) else emptyMap()
                else -> tv.defaultReply(name)
            }
        }
        pairWith()
        controller.search("Severance")

        assertEquals(mapOf("_bundleID" to "com.apple.TVSearch"), tv.awaitMessage("_launchApp").content)
        tv.awaitMessage("_tiC", skip = 1)
        controller.state.first { it.lastError == null }
    }

    @Test
    fun okIsNotPressedOnATextField() = test {
        tv.responder = { name, _ -> if (name == "_tiStart") mapOf("_tiD" to tv.focusedField()) else tv.defaultReply(name) }
        pairWith()
        controller.openLink(listOf("plex://search"), answerPrompt = true)
        controller.press(HidButton.MENU)
        tv.awaitMessage("_hidC", skip = 1)
        assertEquals(0, presses(HidButton.SELECT))
    }

    @Test
    fun anAppsSearchIsFilledInOnceItsFieldAppears() = test {
        // Behind a choice of profiles: the field only comes after the user has pressed something.
        tv.responder = { name, _ -> if (name == "_tiStart" && presses(HidButton.RIGHT) > 0) mapOf("_tiD" to tv.focusedField()) else tv.defaultReply(name) }
        pairWith()
        val result = scope.async { controller.searchIn("Severance", answerPrompt = true) { controller.openLink(listOf("plex://search")) } }
        controller.state.first { it.searching }
        while (presses(HidButton.SELECT) == 0) delay(10)
        assertEquals(0, tv.messages.count { it.name == "_tiC" })
        controller.press(HidButton.RIGHT)
        assertEquals(LinkResult.OPENED, result.await())
        assertEquals(mapOf("_urlS" to "plex://search"), tv.awaitMessage("_launchApp").content)
        tv.awaitMessage("_tiC", skip = 1)
        assertEquals("the question is answered once", 1, presses(HidButton.SELECT))
        controller.state.first { !it.searching }
    }

    @Test
    fun anAppsSearchThatDoesNotComeIsReported() = test {
        pairWith()
        assertNull(controller.searchIn("Severance", answerPrompt = false) { controller.openLink(listOf("plex://search")) })
        assertEquals(0, presses(HidButton.SELECT))
        tv.errorFor = mapOf("_launchApp" to "Open URL failed")
        assertEquals(LinkResult.REFUSED, controller.searchIn("Severance", answerPrompt = false) { controller.openLink(listOf("plex://search")) })
        assertEquals(0, tv.messages.count { it.name == "_tiC" })
    }

    @Test
    fun searchReportsAFieldThatNeverAppears() = test {
        pairWith()
        controller.search("Severance")
        controller.state.first { it.lastError != null }
        assertEquals(0, tv.messages.count { it.name == "_tiC" })
    }

    @Test
    fun aHeldConnectionOutlivesTheAppScreenAndClosesOnRelease() = test {
        pairWith()
        controller.onAppForeground()
        awaitConnection(ConnectionState.Ready)
        controller.hold()
        controller.onAppBackground(keepAlive = false)
        delay(500)
        assertEquals(ConnectionState.Ready, controller.state.value.connection)

        controller.release()

        awaitConnection(ConnectionState.Disconnected)
    }

    @Test
    fun releaseKeepsTheConnectionWhileTheAppIsOnScreen() = test {
        pairWith()
        controller.onAppForeground()
        awaitConnection(ConnectionState.Ready)
        controller.hold()
        controller.release()
        delay(300)
        assertEquals(ConnectionState.Ready, controller.state.value.connection)
    }
}
