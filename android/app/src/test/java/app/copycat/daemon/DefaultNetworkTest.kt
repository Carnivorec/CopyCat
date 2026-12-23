package app.copycat.daemon

import android.net.NetworkCapabilities
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DefaultNetworkTest {
    @Test fun onlySwitchAndRecoveryReconnect() {
        val network = DefaultNetwork(1)
        assertFalse(network.available(1))
        assertTrue(network.available(2))
        assertFalse(network.lost(1))
        assertFalse(network.available(2))
        assertTrue(network.lost(2))
        assertTrue(network.available(2))
        assertTrue(DefaultNetwork(null).available(1))
    }

    @Test fun vpnUnderlaySwitchReconnectsWithSameHandle() {
        val network = DefaultNetwork(1)
        val caps = ShadowNetworkCapabilities.newInstance()
        val shadow = shadowOf(caps)
        shadow.addTransportType(NetworkCapabilities.TRANSPORT_VPN)
        shadow.addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        assertFalse(network.capabilitiesChanged(1, caps))

        shadow.removeTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        shadow.addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
        assertTrue(network.capabilitiesChanged(1, caps))
        assertFalse(network.capabilitiesChanged(1, caps))

        shadow.removeTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
        shadow.addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        assertTrue(network.capabilitiesChanged(1, caps))
    }

    @Test fun unchangedTransportsAndStaleCallbacksDoNotReconnect() {
        val network = DefaultNetwork(1)
        val caps = ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        assertFalse(network.capabilitiesChanged(1, caps))
        repeat(5) {
            shadowOf(caps).setLinkDownstreamBandwidthKbps(10_000 + it)
            assertFalse(network.capabilitiesChanged(1, caps))
        }
        assertTrue(network.available(2))
        assertFalse(network.capabilitiesChanged(2, caps))
        shadowOf(caps).addTransportType(NetworkCapabilities.TRANSPORT_VPN)
        assertFalse(network.capabilitiesChanged(1, caps))
        assertTrue(network.capabilitiesChanged(2, caps))
    }
}
