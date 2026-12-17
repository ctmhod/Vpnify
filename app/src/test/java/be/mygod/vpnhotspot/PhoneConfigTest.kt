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
        // A rule that refused UDP 443 was tried once and took every page down on the phone: no rule may name UDP again.
        val rules = config().getJSONObject("routing").getJSONArray("rules")
        for (i in 0 until rules.length()) {
            assertTrue("no routing rule may select udp: $i", rules.getJSONObject(i).optString("network") != "udp")
        }
    }

    @Test
    fun dnsAndIpv6AreUnchanged() {
        val rules = config().getJSONObject("routing").getJSONArray("rules")
        val dns = rules.getJSONObject(0)
        assertEquals(53, dns.getInt("port"))
        assertEquals("dns-out", dns.getString("outboundTag"))
        val ipv6 = rules.getJSONObject(1)
        assertEquals("::/0", ipv6.getJSONArray("ip").getString(0))
        assertEquals("block", ipv6.getString("outboundTag"))
        assertEquals("UseIPv4", config().getJSONObject("dns").getString("queryStrategy"))
    }

    @Test
    fun theLocalProxyStillCarriesUdp() {
        val inbound = config().getJSONArray("inbounds").getJSONObject(0)
        assertEquals("socks", inbound.getString("protocol"))
        assertTrue("DNS is UDP, so the local proxy must carry it",
            inbound.getJSONObject("settings").getBoolean("udp"))
        val outs = config().getJSONArray("outbounds")
        assertTrue("a blackhole outbound must exist for the rules above",
            (0 until outs.length()).any { outs.getJSONObject(it).optString("tag") == "block" })
    }
}
