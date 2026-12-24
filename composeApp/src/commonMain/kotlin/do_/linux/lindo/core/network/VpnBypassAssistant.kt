package do_.linux.lindo.core.network

internal data class DetectedMobileVpnApp(
    val id: String,
    val name: String,
    val packageName: String,
    val guideZh: String,
    val ruleSnippet: String
)

internal data class MobileVpnBypassSnapshot(
    val appPackageName: String,
    val vpnTransportActive: Boolean,
    val installedApps: List<DetectedMobileVpnApp>
)

internal enum class VpnBypassRouteState {
    BYPASSED,
    BLOCKED,
    PROXY_MODE,
    NO_VPN
}

internal fun resolveVpnBypassRouteState(
    echSnapshot: EchRuntimeSnapshot,
    mobileSnapshot: MobileVpnBypassSnapshot?
): VpnBypassRouteState {
    val vpnActive = echSnapshot.vpnActive || mobileSnapshot?.vpnTransportActive == true
    return when {
        echSnapshot.vpnLockdownYielded ||
            (vpnActive && echSnapshot.mode == EchRoutingMode.FORCE_DIRECT && !echSnapshot.active && echSnapshot.supported) ->
            VpnBypassRouteState.BLOCKED
        vpnActive && echSnapshot.mode == EchRoutingMode.FORCE_DIRECT && echSnapshot.active ->
            VpnBypassRouteState.BYPASSED
        vpnActive && echSnapshot.mode != EchRoutingMode.FORCE_DIRECT ->
            VpnBypassRouteState.PROXY_MODE
        else -> VpnBypassRouteState.NO_VPN
    }
}

internal object VpnBypassAssistantBridge {
    @Volatile
    var scanProvider: (() -> MobileVpnBypassSnapshot)? = null

    @Volatile
    var openAppHandler: ((String) -> Boolean)? = null

    @Volatile
    var recheckHandler: (suspend () -> MobileVpnBypassSnapshot?)? = null

    fun resetForTest() {
        scanProvider = null
        openAppHandler = null
        recheckHandler = null
    }
}
