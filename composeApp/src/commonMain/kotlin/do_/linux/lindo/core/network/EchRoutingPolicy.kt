package do_.linux.lindo.core.network
import do_.linux.lindo.core.copy.platformCopy

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import do_.linux.lindo.core.NativeLindoCoreBridge
import do_.linux.lindo.core.runUiSafeStateWrite
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.net.InetAddress

const val ECH_ROUTING_MODE_PREF_KEY_V3 = "ech_routing_mode_v3"
const val ECH_ROUTING_MODE_PREF_KEY_V4 = "ech_routing_mode_v4"

private fun parseEchPrefValueFallback(raw: String?): EchRoutingMode = when (raw?.trim()?.lowercase()) {
    "system_default" -> EchRoutingMode.SYSTEM_DEFAULT
    "ech_force_direct", "force_direct" -> EchRoutingMode.FORCE_DIRECT
    "smart_auto", "ech_priority", "direct_only", "smart_bypass" -> EchRoutingMode.SMART_AUTO
    else -> EchRoutingMode.SMART_AUTO
}

fun resolveOrMigrateAndroidRoutingMode(
    storedV4Pref: String?,
    persistV4Pref: (String) -> Unit
): EchRoutingMode {
    val res = NativeLindoCoreBridge.callSyncObjectOrNull(
        "ug_ech_migrate_v126",
        buildJsonObject { put("storedV4Pref", storedV4Pref?.let(::JsonPrimitive) ?: JsonNull) }
    )
    val prefValue = res?.get("prefValue")?.jsonPrimitive?.contentOrNull
        ?: res?.get("mode")?.jsonPrimitive?.contentOrNull
    if (res == null || prefValue == null) {
        val clean = storedV4Pref?.trim().orEmpty()
        if (clean.isEmpty()) {
            persistV4Pref(EchRoutingMode.SMART_AUTO.prefValue)
            return EchRoutingMode.SMART_AUTO
        }
        return parseEchPrefValueFallback(clean)
    }
    val mode = when (prefValue) {
        "system_default" -> EchRoutingMode.SYSTEM_DEFAULT
        "ech_force_direct" -> EchRoutingMode.FORCE_DIRECT
        else -> EchRoutingMode.SMART_AUTO
    }
    if (res["persist"]?.jsonPrimitive?.booleanOrNull == true) {
        persistV4Pref(prefValue)
    }
    return mode
}

enum class EchRoutingMode(
    val prefValue: String,
    val labelZh: String,
    val descZh: String
) {
    SMART_AUTO(
        prefValue = "smart_auto",
        labelZh = platformCopy("代理优先", "Ưu tiên proxy"),
        descZh = platformCopy("默认推荐：优先使用系统代理或 VPN 原生浏览器通道（未开代理时不自动回退内置 ECH 直连）；如需直连请手动切换「内置直连」", "Khuyên dùng: Ưu tiên proxy hệ thống hoặc VPN. Khi tắt proxy, ứng dụng không tự chuyển sang ECH trực tiếp. Muốn kết nối trực tiếp, hãy chọn Kết nối trực tiếp tích hợp.")
    ),
    FORCE_DIRECT(
        prefValue = "ech_force_direct",
        labelZh = platformCopy("内置直连", "Kết nối trực tiếp tích hợp"),
        descZh = platformCopy("不推荐：强制启用内置 DoH + ECH 直连。为坚持完全合规、不踩红线，部分数据（如阅读计数、时长）上报可能无法通过验证；如必须使用，请配合直连和代理自行切换使用", "Không khuyến nghị: Buộc dùng DoH + ECH trực tiếp. Một số dữ liệu như lượt đọc và thời gian đọc có thể không được xác nhận. Hãy chuyển thủ công giữa kết nối trực tiếp và proxy khi cần.")
    ),
    SYSTEM_DEFAULT(
        prefValue = "system_default",
        labelZh = platformCopy("跟随系统网络", "Theo mạng hệ thống"),
        descZh = platformCopy("关闭内置 ECH 直连，完全沿用系统默认 DNS 与网络栈；切换实时生效，无需重启", "Tắt kết nối trực tiếp ECH tích hợp, dùng hoàn toàn DNS và ngăn xếp mạng mặc định của hệ thống; áp dụng ngay, không cần khởi động lại")
    );

    companion object {
        // Delegates mode normalization to crates/lindo-core (`ug_ech_parse_mode`).
        fun fromPref(raw: String?): EchRoutingMode {
            val parsed = NativeLindoCoreBridge.callSyncNullableString(
                "ug_ech_parse_mode",
                buildJsonObject { put("rawMode", raw.orEmpty()) }
            ) ?: return parseEchPrefValueFallback(raw)
            return when (parsed) {
                "system_default" -> SYSTEM_DEFAULT
                "ech_force_direct" -> FORCE_DIRECT
                else -> SMART_AUTO
            }
        }
    }
}

internal enum class SystemDnsClassification {
    FAKE_IP, PUBLIC, UNKNOWN;

    companion object {
        fun classify(addresses: List<InetAddress>): SystemDnsClassification {
            if (addresses.isEmpty()) return UNKNOWN
            val res = NativeLindoCoreBridge.callSyncStringOrNull(
                "ug_classify_system_dns",
                buildJsonObject {
                    put("addresses", buildJsonArray {
                        addresses.forEach { add(JsonPrimitive(it.hostAddress.orEmpty())) }
                    })
                }
            )
            return when (res) {
                "FAKE_IP" -> FAKE_IP
                "PUBLIC" -> PUBLIC
                else -> UNKNOWN
            }
        }
    }
}

internal class FakeIpProbeHistory(provisional: Boolean = false) : AutoCloseable {
    @Volatile private var handleId: Long = createNativeHandle(provisional)
    private val closed = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile private var cachedDetected: Boolean = provisional
    @Volatile private var cachedConfirmed: Boolean = !provisional
    @Volatile private var cachedAwaitingSecondPublic: Boolean = false

    private fun createNativeHandle(provisionalFlag: Boolean): Long =
        NativeLindoCoreBridge.callSyncLong(
            "ug_fakeip_create",
            buildJsonObject { put("provisional", provisionalFlag) }
        )

    private fun applySnapshot(snap: kotlinx.serialization.json.JsonObject) {
        if (snap.isEmpty()) return
        cachedDetected = snap["detected"]?.jsonPrimitive?.booleanOrNull ?: cachedDetected
        cachedConfirmed = snap["confirmed"]?.jsonPrimitive?.booleanOrNull ?: cachedConfirmed
        cachedAwaitingSecondPublic = snap["awaitingSecondPublic"]?.jsonPrimitive?.booleanOrNull ?: cachedAwaitingSecondPublic
    }

    private fun invokeNativeOrRehydrate(
        cmd: String,
        extra: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit = {}
    ): kotlinx.serialization.json.JsonObject? {
        if (handleId <= 0L) {
            handleId = createNativeHandle(!cachedConfirmed)
        }
        if (handleId <= 0L) return null
        val first = NativeLindoCoreBridge.callSync(
            cmd,
            buildJsonObject {
                put("handle", handleId)
                extra()
            }
        )
        if (first is kotlinx.serialization.json.JsonObject) {
            return first
        }
        // Handle was evicted by the bounded 256-entry LRU pool (or transient error): destroy old handle before rehydrating.
        val prevHandle = handleId
        if (prevHandle > 0L) {
            NativeLindoCoreBridge.callSync(
                "ug_fakeip_destroy",
                buildJsonObject { put("handle", prevHandle) }
            )
        }
        val nextHandle = createNativeHandle(!cachedConfirmed)
        handleId = nextHandle
        if (nextHandle <= 0L) return null
        if (cachedConfirmed && cachedDetected) {
            NativeLindoCoreBridge.callSync(
                "ug_fakeip_observe",
                buildJsonObject {
                    put("handle", nextHandle)
                    put("result", SystemDnsClassification.FAKE_IP.name)
                }
            )
            if (cachedAwaitingSecondPublic) {
                NativeLindoCoreBridge.callSync(
                    "ug_fakeip_observe",
                    buildJsonObject {
                        put("handle", nextHandle)
                        put("result", SystemDnsClassification.PUBLIC.name)
                    }
                )
            }
        }
        val retried = NativeLindoCoreBridge.callSync(
            cmd,
            buildJsonObject {
                put("handle", nextHandle)
                extra()
            }
        )
        return retried as? kotlinx.serialization.json.JsonObject
    }

    val detected: Boolean get() = cachedDetected
    val confirmed: Boolean get() = cachedConfirmed
    val awaitingSecondPublic: Boolean get() = cachedAwaitingSecondPublic

    fun discardHint() {
        if (closed.get()) return
        invokeNativeOrRehydrate("ug_fakeip_discard")?.let(::applySnapshot)
    }

    fun observe(result: SystemDnsClassification) {
        if (closed.get()) return
        invokeNativeOrRehydrate("ug_fakeip_observe") {
            put("result", result.name)
        }?.let(::applySnapshot)
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        val h = handleId
        handleId = 0L
        if (h > 0L) {
            NativeLindoCoreBridge.callSync(
                "ug_fakeip_destroy",
                buildJsonObject { put("handle", h) }
            )
        }
    }
}

data class EchRuntimeSnapshot(
    val supported: Boolean = false,
    val active: Boolean = false,
    val mode: EchRoutingMode = EchRoutingMode.SMART_AUTO,
    val listenPort: Int = 0,
    val okhttpBridgePort: Int = 0,
    val tlsBridgeOnly: Boolean = false,
    val stickyIp: String = "",
    val bypassVpnRequested: Boolean = false,
    val bypassVpnBound: Boolean = false,
    val physicalIface: String = "",
    val vpnActive: Boolean = false,
    val upstreamFakeIpDetected: Boolean = false,
    val vpnLockdownYielded: Boolean = false,
    val lastBindErrno: Int = 0,
    val echHandshakeCount: Long = 0L,
    val lastEchAccepted: Boolean = false,
    val lastError: String = "",
    val hasIpv4Route: Boolean = true,
    val privateDnsActive: Boolean = false
)

data class EchRouteDecision(
    val shouldRun: Boolean,
    val bypassVpn: Boolean,
    val yielded: Boolean
)

enum class ActiveEchDirectKeepaliveAction {
    KEEP_ACTIVE_AND_RETRY,
    BIND_READY,
    YIELD_TO_SYSTEM,
    NOT_APPLICABLE;

    companion object {
        fun fromWire(raw: String?): ActiveEchDirectKeepaliveAction = when (raw) {
            "KeepActiveAndRetry" -> KEEP_ACTIVE_AND_RETRY
            "BindReady" -> BIND_READY
            "YieldToSystem" -> YIELD_TO_SYSTEM
            else -> NOT_APPLICABLE
        }
    }
}

data class ActiveEchDirectKeepaliveDecision(
    val action: ActiveEchDirectKeepaliveAction,
    val keepActive: Boolean,
    val shouldYield: Boolean,
    val retryAfterMs: Long,
    val consecutiveTransientHits: Int,
    val reason: String
)

/**
 * Single-track Rust Core active-`EchDirect` transient keepalive evaluator
 * (`ug_evaluate_active_ech_direct_keepalive` in `crates/lindo-core/src/net/ech_routing.rs`).
 *
 * Called unconditionally on every reconcile pass so Rust Core tracks transient Doze-wake /
 * `cell <-> wifi` `physHandle == 0L` or `ENONET(64)/ENETUNREACH(101)` gaps (~1.4s grace across
 * 2 `+700ms` retries) and immediately resets when `physHandle` recovers, VPN turns off, or
 * user/rescue-bar switches `mode` away from `FORCE_DIRECT`.
 */
fun evaluateActiveEchDirectKeepaliveFromCore(
    mode: EchRoutingMode,
    vpnNow: Boolean,
    echDirectAlreadyActive: Boolean,
    physHandle: Long,
    canBindPhys: Boolean,
    bindErrno: Int = 0,
    hasIpv4Route: Boolean = true,
    scope: String = "android",
    nowMs: Long? = null
): ActiveEchDirectKeepaliveDecision {
    val res = NativeLindoCoreBridge.callSyncObjectOrNull(
        "ug_evaluate_active_ech_direct_keepalive",
        buildJsonObject {
            put("scope", scope)
            put("mode", mode.prefValue)
            put("vpnNow", vpnNow)
            put("hasIpv4Route", hasIpv4Route)
            put("echDirectAlreadyActive", echDirectAlreadyActive)
            put("physHandle", physHandle)
            put("canBindPhys", canBindPhys)
            put("bindErrno", if (physHandle == 0L || canBindPhys) 0 else bindErrno)
            if (nowMs != null) {
                put("nowMs", nowMs)
            }
        }
    ) ?: return ActiveEchDirectKeepaliveDecision(
        action = ActiveEchDirectKeepaliveAction.NOT_APPLICABLE,
        keepActive = false,
        shouldYield = false,
        retryAfterMs = 0L,
        consecutiveTransientHits = 0,
        reason = "core_unavailable"
    )
    val actionStr = res["decision"]?.jsonPrimitive?.contentOrNull
        ?: res["action"]?.jsonPrimitive?.contentOrNull
    val action = ActiveEchDirectKeepaliveAction.fromWire(actionStr)
    val keepActive = res["keepActive"]?.jsonPrimitive?.booleanOrNull
        ?: (action == ActiveEchDirectKeepaliveAction.KEEP_ACTIVE_AND_RETRY)
    val shouldYield = res["shouldYield"]?.jsonPrimitive?.booleanOrNull
        ?: (action == ActiveEchDirectKeepaliveAction.YIELD_TO_SYSTEM)
    val retryAfterMs = (res["retryAfterMs"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L)
        .let { if (keepActive && it <= 0L) 700L else it }
    val hits = res["consecutiveTransientHits"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
    val reason = res["reason"]?.jsonPrimitive?.contentOrNull.orEmpty()
    return ActiveEchDirectKeepaliveDecision(
        action = action,
        keepActive = keepActive,
        shouldYield = shouldYield,
        retryAfterMs = retryAfterMs,
        consecutiveTransientHits = hits,
        reason = reason
    )
}

fun resetActiveEchDirectKeepaliveInCore(scope: String = "android") {
    if (!NativeLindoCoreBridge.loaded) return
    runCatching {
        NativeLindoCoreBridge.callSync(
            "ug_reset_active_ech_direct_keepalive",
            buildJsonObject { put("scope", scope) }
        )
    }
}

/**
 * Detects RFC 2544 / Clash / Mihomo / Sing-box Fake-IP & TUN ranges (`198.18.0.0/15` and `172.19.0.0/16`)
 * via `crates/lindo-core` (`ug_is_fake_or_tun_ipv4`).
 */
fun isFakeOrTunIpv4String(ip: String?): Boolean =
    NativeLindoCoreBridge.callSyncBool(
        "ug_is_fake_or_tun_ipv4",
        buildJsonObject { put("ip", ip.orEmpty()) }
    )

fun parseChromiumMajorVersion(versionName: String?): Int =
    NativeLindoCoreBridge.callSyncInt(
        "ug_parse_chromium_major_version",
        buildJsonObject { put("versionName", versionName.orEmpty()) }
    )

/**
 * Pure routing decision for the native BoringSSL ECH gateway, delegated to `crates/lindo-core`
 * (`ug_decide_ech_gateway_route`):
 * - `SYSTEM_DEFAULT`: always off.
 * - `SMART_AUTO`: starts direct ECH on an unproxied IPv4 route, yielding cleanly to any proxy/VPN/Fake-IP.
 * - `FORCE_DIRECT`: forces direct ECH + DoH over IPv4 even with proxy/Fake-IP; when an active VPN is
 *   present, binds all sockets (`linux.do` + `challenges.cloudflare.com`) to the physical NIC only when
 *   `canBindPhys == true`, yielding cleanly (`yielded = true`) on system VPN lockdown instead of splitting exits.
 */
fun decideEchGatewayRoute(
    mode: EchRoutingMode,
    vpnNow: Boolean,
    hasSysProxy: Boolean,
    upstreamFakeIpDetected: Boolean = false,
    hasIpv4Route: Boolean = true,
    canBindPhys: Boolean = false
): EchRouteDecision {
    val res = NativeLindoCoreBridge.callSyncObject(
        "ug_decide_ech_gateway_route",
        buildJsonObject {
            put("mode", mode.prefValue)
            put("vpnNow", vpnNow)
            put("hasSysProxy", hasSysProxy)
            put("upstreamFakeIpDetected", upstreamFakeIpDetected)
            put("hasIpv4Route", hasIpv4Route)
            put("canBindPhys", canBindPhys)
        }
    )
    return EchRouteDecision(
        shouldRun = res["shouldRun"]?.jsonPrimitive?.booleanOrNull ?: false,
        bypassVpn = res["bypassVpn"]?.jsonPrimitive?.booleanOrNull ?: false,
        yielded = res["yielded"]?.jsonPrimitive?.booleanOrNull ?: false
    )
}

data class RescueBannerCoreDecision(
    val emit: Boolean,
    val canForceDirect: Boolean,
    val recommendedMode: EchRoutingMode?,
    val showNativeButton: Boolean,
    val vpnYielded: Boolean
)

fun decideRescueBannerFromCore(
    reason: String,
    echSupported: Boolean,
    echActive: Boolean,
    echMode: EchRoutingMode,
    vpnYielded: Boolean,
    proxyOrVpnActive: Boolean
): RescueBannerCoreDecision {
    if (!NativeLindoCoreBridge.loaded) {
        val canForce = echSupported && !echActive && !vpnYielded && echMode != EchRoutingMode.FORCE_DIRECT
        val target = when {
            !echSupported -> null
            canForce -> EchRoutingMode.FORCE_DIRECT
            vpnYielded || proxyOrVpnActive -> EchRoutingMode.SMART_AUTO
            echMode == EchRoutingMode.FORCE_DIRECT || echActive -> EchRoutingMode.SYSTEM_DEFAULT
            else -> null
        }
        return RescueBannerCoreDecision(
            emit = true,
            canForceDirect = canForce,
            recommendedMode = target,
            showNativeButton = target != null,
            vpnYielded = vpnYielded
        )
    }
    val res = runCatching {
        NativeLindoCoreBridge.callSyncObject(
            "ug_decide_rescue_banner",
            buildJsonObject {
                put("reason", reason)
                put("echSupported", echSupported)
                put("echActive", echActive)
                put("echMode", echMode.prefValue)
                put("vpnYielded", vpnYielded)
                put("proxyOrVpnActive", proxyOrVpnActive)
            }
        )
    }.getOrNull() ?: return RescueBannerCoreDecision(
        emit = true,
        canForceDirect = false,
        recommendedMode = null,
        showNativeButton = false,
        vpnYielded = vpnYielded
    )
    val recPref = (res["recommendedMode"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.takeIf { it.isNotBlank() && it != "null" }
    return RescueBannerCoreDecision(
        emit = (res["emit"] as? kotlinx.serialization.json.JsonPrimitive)?.booleanOrNull ?: true,
        canForceDirect = (res["canForceDirect"] as? kotlinx.serialization.json.JsonPrimitive)?.booleanOrNull ?: false,
        recommendedMode = recPref?.let { EchRoutingMode.fromPref(it) },
        showNativeButton = (res["showNativeButton"] as? kotlinx.serialization.json.JsonPrimitive)?.booleanOrNull ?: false,
        vpnYielded = (res["vpnYielded"] as? kotlinx.serialization.json.JsonPrimitive)?.booleanOrNull ?: vpnYielded
    )
}

data class InPlaceNetworkSwitchDecision(
    val show: Boolean = false,
    val reason: String = "none",
    val currentMode: EchRoutingMode = EchRoutingMode.SMART_AUTO,
    val recommendedMode: EchRoutingMode? = null,
    val title: String = "",
    val subtitle: String = "",
    val primaryActionLabel: String = "",
    val availableModes: List<EchRoutingMode> = emptyList(),
    val suppressReason: String = ""
)

fun decideInPlaceNetworkSwitchFromCore(
    isBackground: Boolean = false,
    isOffline: Boolean = false,
    httpStatus: Int = 0,
    retryAfterSecs: Long = 0L,
    isCfChallenge: Boolean = false,
    errorText: String = "",
    echSupported: Boolean = EchRoutingPolicy.snapshot.supported,
    echMode: EchRoutingMode = EchRoutingPolicy.mode,
    proxyOrVpnActive: Boolean = EchRoutingPolicy.snapshot.vpnActive || EchRoutingPolicy.snapshot.upstreamFakeIpDetected,
    vpnYielded: Boolean = EchRoutingPolicy.snapshot.vpnLockdownYielded,
    hasIneffectiveClearanceOrLoop: Boolean = NetworkPolicyEngine.verifyCoordinator.hasUnresolvedIneffectiveClearance() ||
        NetworkPolicyEngine.challengeLoopDetector.isLoopDetected()
): InPlaceNetworkSwitchDecision {
    if (!NativeLindoCoreBridge.loaded) return InPlaceNetworkSwitchDecision()
    val res = runCatching {
        NativeLindoCoreBridge.callSyncObject(
            "ug_decide_in_place_network_switch",
            buildJsonObject {
                put("scope", LindoDiscourseClient.SCOPE)
                put("isBackground", isBackground)
                put("isOffline", isOffline)
                put("httpStatus", httpStatus)
                put("retryAfterSecs", retryAfterSecs)
                put("isCfChallenge", isCfChallenge)
                put("errorText", errorText)
                put("echSupported", echSupported)
                put("echMode", echMode.prefValue)
                put("proxyOrVpnActive", proxyOrVpnActive)
                put("vpnYielded", vpnYielded)
                put("hasIneffectiveClearanceOrLoop", hasIneffectiveClearanceOrLoop)
            }
        )
    }.getOrNull() ?: return InPlaceNetworkSwitchDecision()
    val show = (res["show"] as? kotlinx.serialization.json.JsonPrimitive)?.booleanOrNull ?: false
    if (!show) {
        return InPlaceNetworkSwitchDecision(
            show = false,
            suppressReason = (res["suppressReason"] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty()
        )
    }
    val recPref = (res["recommendedMode"] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty()
    val avail = (res["availableModes"] as? kotlinx.serialization.json.JsonArray)
        ?.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.let(EchRoutingMode::fromPref) }
        .orEmpty()
    return InPlaceNetworkSwitchDecision(
        show = true,
        reason = (res["reason"] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty(),
        currentMode = EchRoutingMode.fromPref((res["currentMode"] as? kotlinx.serialization.json.JsonPrimitive)?.content),
        recommendedMode = recPref.takeIf { it.isNotBlank() }?.let(EchRoutingMode::fromPref),
        title = (res["title"] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty(),
        subtitle = (res["subtitle"] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty(),
        primaryActionLabel = (res["primaryActionLabel"] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty(),
        availableModes = avail.ifEmpty { listOf(EchRoutingMode.SMART_AUTO, EchRoutingMode.FORCE_DIRECT, EchRoutingMode.SYSTEM_DEFAULT) }
    )
}

object EchRoutingPolicy {
    var mode by mutableStateOf(EchRoutingMode.SMART_AUTO)
        private set

    var snapshot by mutableStateOf(EchRuntimeSnapshot())
        private set

    @Volatile
    var onSelectMode: ((EchRoutingMode) -> Unit)? = null

    @Volatile
    var onRotateStickyIpForChallenge: (() -> Unit)? = null

    @Volatile var clearNetworkMemory: (() -> Boolean)? = null

    @Volatile
    var leafVerifier: ((derBytes: ByteArray, expectedHost: String) -> Boolean)? = null

    fun selectMode(next: EchRoutingMode) {
        runUiSafeStateWrite {
            mode = next
        }
        onSelectMode?.invoke(next)
    }

    fun publishSnapshot(next: EchRuntimeSnapshot) {
        runUiSafeStateWrite {
            mode = next.mode
            snapshot = next
        }
    }

    fun resetForTest() {
        onSelectMode = null
        onRotateStickyIpForChallenge = null
        clearNetworkMemory = null
        leafVerifier = null
        resetActiveEchDirectKeepaliveInCore("android")
        runUiSafeStateWrite {
            mode = EchRoutingMode.SMART_AUTO
            snapshot = EchRuntimeSnapshot()
        }
    }

    /**
     * Matches exact hosts routed through the local BoringSSL ECH terminator.
     * `challenges.cloudflare.com` and third-party domains intentionally return `false`
     * so Turnstile always runs end-to-end without TLS termination.
     */
    fun shouldMitmHost(host: String?): Boolean {
        val clean = host?.trim()?.trimEnd('.')?.lowercase().orEmpty()
        if (clean.isEmpty()) return false
        return clean == "linux.do" ||
            clean.endsWith(".linux.do") ||
            clean == "ldstatic.com" ||
            clean.endsWith(".ldstatic.com") ||
            clean == "idcflare.com" ||
            clean.endsWith(".idcflare.com")
    }

    /**
     * Returns the local BoringSSL gateway port to use for OkHttp requests to `shouldMitmHost` targets:
     * - Full ECH direct mode (`active == true`, `listenPort > 0`), or
     * - OkHttp-only `SystemTlsBridge` mode (`tlsBridgeOnly == true`, `okhttpBridgePort > 0`) when VPN /
     *   soft-router Fake-IP / system HTTP proxy is active, keeping WebView `ProxyController` untouched while
     *   eliminating raw Java Conscrypt TLS traffic to Cloudflare (`*.ldstatic.com` & `linux.do`).
     */
    fun activeOkHttpGatewayPort(snap: EchRuntimeSnapshot = snapshot): Int = when {
        snap.active && snap.listenPort > 0 -> snap.listenPort
        snap.tlsBridgeOnly && snap.okhttpBridgePort > 0 -> snap.okhttpBridgePort
        else -> 0
    }

    fun verifyGatewayLeaf(derBytes: ByteArray, expectedHost: String?): Boolean {
        val clean = expectedHost?.trim()?.trimEnd('.')?.lowercase().orEmpty()
        val gatewayAcceptsMitm = snapshot.active || (snapshot.tlsBridgeOnly && snapshot.okhttpBridgePort > 0)
        if (!gatewayAcceptsMitm || !shouldMitmHost(clean) || derBytes.isEmpty()) {
            return false
        }
        return leafVerifier?.invoke(derBytes, clean) == true
    }

    fun statusSubtitle(): String {
        val snap = snapshot
        if (!snap.supported) return platformCopy("当前平台不适用", "Không áp dụng cho nền tảng này")
        if (snap.lastError.isNotBlank() && !snap.active) {
            return platformCopy("网关异常：${snap.lastError.take(48)}", "Lỗi cổng: ${snap.lastError.take(48)}")
        }
        if (snap.mode == EchRoutingMode.SYSTEM_DEFAULT) {
            return platformCopy("已关闭 · 使用系统默认网络", "Đã tắt · Dùng mạng mặc định của hệ thống")
        }
        if (snap.mode == EchRoutingMode.FORCE_DIRECT && snap.vpnLockdownYielded && !snap.active) {
            return platformCopy("当前 VPN 禁止绕过 · 已回退代理通道（可将代理切为全局模式或对 Lindo 分应用放行）", "VPN hiện tại chặn bỏ qua · Đã quay lại kênh proxy (có thể chuyển proxy sang chế độ toàn cục hoặc cho phép riêng Lindo)")
        }
        if ((snap.mode == EchRoutingMode.SMART_AUTO || snap.mode == EchRoutingMode.FORCE_DIRECT) &&
            !snap.hasIpv4Route && !snap.active
        ) {
            return platformCopy("当前没有 IPv4 出站路由 · 跟随系统网络", "Hiện không có tuyến IPv4 ra ngoài · Theo mạng hệ thống")
        }
        if (snap.mode == EchRoutingMode.SMART_AUTO && !snap.active) {
            return if (snap.vpnActive || snap.upstreamFakeIpDetected || snap.vpnLockdownYielded) {
                platformCopy("检测到代理/VPN · 已优先走代理通道", "Đã phát hiện proxy/VPN · Ưu tiên proxy")
            } else {
                platformCopy("代理优先 · 使用系统代理或默认网络（不自动启用内置直连）", "Ưu tiên proxy · Dùng proxy hệ thống hoặc mạng mặc định, không tự bật kết nối trực tiếp")
            }
        }
        if (!snap.active) {
            return platformCopy("正在初始化 ECH 通道…", "Đang khởi tạo kênh ECH…")
        }
        val netPart = when {
            snap.bypassVpnRequested && snap.vpnActive && snap.physicalIface.isNotBlank() ->
                platformCopy("穿透 ${snap.physicalIface}", "Xuyên qua ${snap.physicalIface}")
            snap.physicalIface.isNotBlank() -> snap.physicalIface
            else -> platformCopy("直连", "Trực tiếp")
        }
        val ipPart = if (snap.stickyIp.isNotBlank()) platformCopy(" · 固定边缘 ${snap.stickyIp}", " · Edge cố định ${snap.stickyIp}") else ""
        return platformCopy("已开启直连 ($netPart$ipPart)", "Đã bật kết nối trực tiếp ($netPart$ipPart)")
    }

    fun toDiagnosticLine(): String {
        val s = snapshot
        if (!s.supported) return "unsupported"
        return "mode=${s.mode.prefValue} active=${s.active} port=${s.listenPort} " +
            "stickyIp=${s.stickyIp.ifBlank { "pending" }} vpn=${s.vpnActive} " +
            "bypassReq=${s.bypassVpnRequested} bypassBound=${s.bypassVpnBound} " +
            "vpnYield=${s.vpnLockdownYielded} bindErrno=${s.lastBindErrno} " +
            "iface=${s.physicalIface.ifBlank { "none" }} echCount=${s.echHandshakeCount} " +
            "lastEch=${s.lastEchAccepted}" +
            (if (s.upstreamFakeIpDetected) " fakeIp=true" else "") +
            (if (!s.hasIpv4Route) " ipv4=false" else "") +
            (if (s.privateDnsActive) " privateDns=true" else "") +
            (if (s.tlsBridgeOnly && s.okhttpBridgePort > 0) " tlsBridge=true bridgePort=${s.okhttpBridgePort}" else "") +
            if (s.lastError.isNotBlank()) " err=${s.lastError}" else ""
    }
}
