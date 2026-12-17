package be.mygod.vpnhotspot

import be.mygod.vpnhotspot.ui.VpnEngine
import be.mygod.vpnhotspot.xray.XrayController
import be.mygod.vpnhotspot.xray.XrayServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The automatic settling of a server, without a phone: which settings are measured and in what order, when switching is
 * worth it, and that a server is settled once and never again.
 *
 * The order matters: it is the order the app has always used, and nothing may quietly change which settings are tried
 * or in which order.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BackgroundCheckTest {

    private fun ws() = XrayServer(
        protocol = "vless", name = "test", host = "example.com", port = 443,
        id = "11111111-2222-3333-4444-555555555555",
        network = "ws", security = "tls", sni = "example.com", wsHost = "example.com",
        path = "/x", mux = true,
    )

    @Test
    fun nothingButTheSavedSettingsIsEverTried() {
        // Mahmoud's rule: the app never presents itself to the server as anything but what he saved. No other ALPN,
        // no other fingerprint, no other multiplexing — so the only thing measured is the link itself.
        assertEquals(listOf("as saved"), XrayController.candidates(ws()).map { it.first })
        assertEquals(listOf("as saved"), XrayController.candidates(ws().copy(mux = false)).map { it.first })
    }

    @Test
    fun theSameSettingsAreNeverMeasuredTwice() {
        val links = XrayController.candidates(ws()).map { it.second.toLink() }
        assertEquals(links.size, links.distinct().size)
        // with mux already off, "multiplexing off" is the saved link again and must not be measured again
        val noMux = XrayController.candidates(ws().copy(mux = false)).map { it.second.toLink() }
        assertEquals(noMux.size, noMux.distinct().size)
        assertTrue(
            "a plain server needs one measurement only",
            XrayController.candidates(ws().copy(network = "tcp", security = "reality", mux = false)).size == 1,
        )
    }

    @Test
    fun onlyAClearDifferenceIsWorthSwitching() {
        assertTrue("twice as fast is clearly faster", VpnEngine.clearlyFaster(2000, 1000))
        assertTrue("one and a half times is the line", VpnEngine.clearlyFaster(1500, 1000))
        assertFalse("a little faster is not worth a reconnect", VpnEngine.clearlyFaster(1499, 1000))
        assertFalse("no measurement on one side says nothing", VpnEngine.clearlyFaster(0, 1000))
        assertFalse("no measurement on the other side says nothing too", VpnEngine.clearlyFaster(2000, -1))
    }

    @Test
    fun editingTheSettingsByHandIsStillTheSameServer() {
        val edited = ws().copy(fingerprint = "chrome", alpn = "http/1.1", mux = false, sni = "other.example")
        assertEquals("a hand edit does not make it a new server", XrayController.serverIdentity(ws()), XrayController.serverIdentity(edited))
        assertNotEquals("another id is another server", XrayController.serverIdentity(ws()),
            XrayController.serverIdentity(ws().copy(id = "99999999-2222-3333-4444-555555555555")))
        assertNotEquals("another address is another server", XrayController.serverIdentity(ws()),
            XrayController.serverIdentity(ws().copy(host = "other.example")))
        assertNotEquals("another port is another server", XrayController.serverIdentity(ws()),
            XrayController.serverIdentity(ws().copy(port = 8443)))
    }

    @Test
    fun aServerIsSettledOnceAndKeepsItsOwnAnswer() {
        val first = ws()
        val second = ws().copy(host = "second.example")
        assertFalse("nothing is settled before the first connection", XrayController.isTuned(first))
        XrayController.markTuned(first)
        assertTrue("settled after the one measurement", XrayController.isTuned(first))
        assertFalse("the other server has its own answer", XrayController.isTuned(second))
        // and a hand edit afterwards does not open the door to measuring it again
        XrayController.markTuned(first.copy(fingerprint = "chrome", mux = false))
        assertTrue("still settled after he edits it himself", XrayController.isTuned(first))
    }
}
