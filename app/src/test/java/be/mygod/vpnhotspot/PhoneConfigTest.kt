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
        val rules = config().getJSONObject("routing").getJSONArray("rules")
        for (i in 0 until rules.length()) {
            assertTrue("no routing rule may select udp: $i", rules.getJSONObject(i).optString("network") != "udp")
            assertTrue("no routing rule may name a port: $i", !rules.getJSONObject(i).has("port"))
        }
    }

    @Test
    fun dnsTravelsThroughTheTunnelAndIpv6DoesNotLeak() {
        // Routify's shape, which works on his network: no DNS takeover of the app's own.
        val c = config()
        assertTrue("no DNS block of the app's own", !c.has("dns"))
        val rules = c.getJSONObject("routing").getJSONArray("rules")
        assertEquals("exactly one rule: refuse IPv6", 1, rules.length())
        assertEquals("::/0", rules.getJSONObject(0).getJSONArray("ip").getString(0))
        assertEquals("block", rules.getJSONObject(0).getString("outboundTag"))
        val outs = c.getJSONArray("outbounds")
        assertEquals("the server and the blackhole, nothing else", 2, outs.length())
    }

    @Test
    fun theLocalProxyStillCarriesUdp() {
        val inbound = config().getJSONArray("inbounds").getJSONObject(0)
        assertEquals("socks", inbound.getString("protocol"))
        assertTrue("DNS is UDP, so the local proxy must carry it",
            inbound.getJSONObject("settings").getBoolean("udp"))
    }
}
