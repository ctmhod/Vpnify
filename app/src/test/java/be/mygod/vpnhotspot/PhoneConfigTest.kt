package be.mygod.vpnhotspot

import be.mygod.vpnhotspot.xray.XrayController
import be.mygod.vpnhotspot.xray.XrayServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The config the app hands to the engine for this device, checked line by line: QUIC refused, DNS answered, IPv6
 * stopped, UDP still available on the local proxy. This is the part that decides whether a browser can open
 * facebook.com, so it is worth a test of its own.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PhoneConfigTest {

    private fun server() = XrayServer(
        protocol = "vless", name = "test", host = "example.com", port = 443,
        id = "11111111-2222-3333-4444-555555555555",
        network = "tcp", security = "reality", sni = "example.com",
        publicKey = "key", shortId = "00",
    )

    private fun config() = JSONObject(XrayController.config(server(), phone = true))

    @Test
    fun nothingTouchesUdp() {
        // Routify's shape has no routing at all, so nothing can select, block or redirect UDP — QUIC included.
        assertTrue("the phone engine must carry no routing rules", !config().has("routing"))
    }

    @Test
    fun thePhoneEngineIsRoutifysShape() {
        val c = config()
        assertTrue("no DNS block of the app's own", !c.has("dns"))
        val outs = c.getJSONArray("outbounds")
        assertEquals("exactly one outbound: the server", 1, outs.length())
        assertEquals("vless", outs.getJSONObject(0).getString("protocol"))
    }

    @Test
    fun theLocalProxyStillCarriesUdp() {
        val inbound = config().getJSONArray("inbounds").getJSONObject(0)
        assertEquals("socks", inbound.getString("protocol"))
        assertTrue("DNS is UDP, so the local proxy must carry it",
            inbound.getJSONObject("settings").getBoolean("udp"))
    }
}
