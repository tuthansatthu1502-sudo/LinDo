package do_.linux.lindo

import do_.linux.lindo.core.network.ApiFailureKind
import do_.linux.lindo.core.network.ApiReadException
import do_.linux.lindo.core.network.ApiWebViewRecyclePolicy
import do_.linux.lindo.core.network.checkedApiBody
import do_.linux.lindo.core.network.isLocalGatewayTransportFailure502
import do_.linux.lindo.core.network.requiresExternalStickyRotateForLocal502
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EchRecoveryAndWebViewPolicyTest {

    @Test
    fun localGateway502TransportFailuresAreClassifiedAsConnectionWhileHtmlAndJsonRemainServer() {
        val localGatewayBodies = listOf(
            "DoH unavailable and OS DNS failed for linux.do: offline",
            "DoH unavailable under bypass_vpn for linux.do (OS DNS fallback disabled): timeout",
            "upstream boringssl connect linux.do: Connection reset by peer (os error 104)",
            "upstream boringssl ECH rejected for linux.do",
            "upstream tcp connect 104.18.11.118:443: connection refused",
            "upstream tls handshake timeout for linux.do",
            "upstream ECH connect exhausted retries for linux.do",
            "pooled h2 send timeout",
            "h2 handshake: unexpected EOF",
            "system bridge tls connect (linux.do): reset"
        )
        for (body in localGatewayBodies) {
            assertTrue(
                isLocalGatewayTransportFailure502(502, body),
                "Expected local gateway 502 classifier to match: $body"
            )
            val err = assertFailsWith<ApiReadException> { checkedApiBody(502 to body) }
            assertEquals(ApiFailureKind.Connection, err.kind, "Expected Connection failure for: $body")
        }

        // Genuine origin/Cloudflare HTML or JSON 502 pages must NOT be treated as local ECH gateway errors
        assertFalse(isLocalGatewayTransportFailure502(502, "<!DOCTYPE html><html><title>502 Bad Gateway</title></html>"))
        assertFalse(isLocalGatewayTransportFailure502(502, """{"errors":["Bad gateway"]}"""))
        assertFalse(isLocalGatewayTransportFailure502(500, "upstream boringssl connect linux.do: reset"))

        val htmlErr = assertFailsWith<ApiReadException> {
            checkedApiBody(502 to "<!DOCTYPE html><html><title>502 Bad Gateway</title></html>")
        }
        assertEquals(ApiFailureKind.Server, htmlErr.kind)

        // Upstream boringssl/TCP errors are already rotated idempotently inside native-ech;
        // external Kotlin rotation MUST stay false to avoid double-rotating onto an untried IP.
        assertFalse(
            requiresExternalStickyRotateForLocal502(
                502,
                "upstream boringssl connect linux.do: Connection reset by peer (os error 104)"
            )
        )
        assertFalse(
            requiresExternalStickyRotateForLocal502(
                502,
                "upstream tcp connect 104.18.11.118:443: connection refused"
            )
        )
        // DoH bootstrap failure & dead pooled H2 sends still benefit from external sticky rotation.
        assertTrue(
            requiresExternalStickyRotateForLocal502(
                502,
                "DoH unavailable and OS DNS failed for linux.do: offline"
            )
        )
        assertTrue(requiresExternalStickyRotateForLocal502(502, "pooled h2 send timeout"))
    }

    @Test
    fun apiWebViewRecyclePolicyCoalescesOnResumeAndTrailingRestoreBurstIntoSingleRebuild() {
        // Replay exact 13:29:31 ~ 13:29:33 log scenario:
        // App went to background at t=100_000, paused for 339s until t=439_000.
        // At t=439_000 (272ms before onResume), routeChangedListener already rebuilt apiWebView on port 42075.
        val pausedAt = 100_000L
        val firstRebuildAt = 439_000L
        val routePort42075 = ApiWebViewRecyclePolicy.buildRouteSignature(
            echActive = true,
            echListenPort = 42075,
            echBridgePort = 0,
            networkSignature = "wifi:dns=192.168.31.1"
        )

        // 1. onResume arrives 272ms after routeChangedListener's fresh rebuild -> MUST NOT arm a 2nd rebuild
        assertFalse(
            ApiWebViewRecyclePolicy.shouldArmLongResumeRecycle(
                pausedAtMs = pausedAt,
                pausedMs = 339_272L,
                lastRebuildAtMs = firstRebuildAt,
                nowMs = firstRebuildAt + 272L
            )
        )

        // 2. trailingNetworkRestoreJob fires 2.14s later on the EXACT same settled route -> MUST skip 3rd rebuild
        assertTrue(
            ApiWebViewRecyclePolicy.shouldSkipRedundantNetworkRecycle(
                reason = "network_changed_recycle",
                hasReadyHealthyWebView = true,
                currentRouteSignature = routePort42075,
                lastBuiltRouteSignature = routePort42075,
                lastRebuildAtMs = firstRebuildAt,
                nowMs = firstRebuildAt + 2_140L
            )
        )

        // 3. Genuine route change (new ECH port 42099) within 2s -> MUST NOT skip rebuild!
        val routePort42099 = ApiWebViewRecyclePolicy.buildRouteSignature(
            echActive = true,
            echListenPort = 42099,
            echBridgePort = 0,
            networkSignature = "wifi:dns=192.168.31.1"
        )
        assertFalse(
            ApiWebViewRecyclePolicy.shouldSkipRedundantNetworkRecycle(
                reason = "network_changed_recycle",
                hasReadyHealthyWebView = true,
                currentRouteSignature = routePort42099,
                lastBuiltRouteSignature = routePort42075,
                lastRebuildAtMs = firstRebuildAt,
                nowMs = firstRebuildAt + 1_000L
            )
        )

        // 4. Genuine long sleep (>= 5 min) where NO rebuild happened since pause -> MUST arm recycle!
        assertTrue(
            ApiWebViewRecyclePolicy.shouldArmLongResumeRecycle(
                pausedAtMs = pausedAt,
                pausedMs = 339_000L,
                lastRebuildAtMs = pausedAt - 60_000L,
                nowMs = pausedAt + 339_000L
            )
        )

        // 5. Same route after the 5s coalesce window expires -> allow rebuild if explicitly requested
        assertFalse(
            ApiWebViewRecyclePolicy.shouldSkipRedundantNetworkRecycle(
                reason = "network_changed_recycle",
                hasReadyHealthyWebView = true,
                currentRouteSignature = routePort42075,
                lastBuiltRouteSignature = routePort42075,
                lastRebuildAtMs = firstRebuildAt,
                nowMs = firstRebuildAt + 6_000L
            )
        )
    }
}
