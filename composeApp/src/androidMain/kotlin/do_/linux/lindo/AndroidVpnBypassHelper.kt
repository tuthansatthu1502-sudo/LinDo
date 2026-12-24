package do_.linux.lindo

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import do_.linux.lindo.core.network.DetectedMobileVpnApp
import do_.linux.lindo.core.network.MobileVpnBypassSnapshot
import do_.linux.lindo.core.network.VpnBypassAssistantBridge

internal object AndroidVpnBypassHelper {
    private data class KnownVpnApp(
        val id: String,
        val name: String,
        val packageName: String,
        val guideBuilder: (String) -> String,
        val snippetBuilder: (String) -> String
    )

    private val KNOWN_VPN_APPS: List<KnownVpnApp> = listOf(
        KnownVpnApp(
            id = "cmfa",
            name = "Clash Meta for Android",
            packageName = "com.github.metacubex.clash.meta",
            guideBuilder = { "Cài đặt → Mạng → Kiểm soát truy cập → Thêm Lindo vào danh sách chặn rồi kết nối lại" },
            snippetBuilder = { "rules:\n  - PROCESS-NAME,$it,DIRECT" }
        ),
        KnownVpnApp(
            id = "cfa",
            name = "Clash for Android",
            packageName = "com.github.kr328.clash",
            guideBuilder = { "Cài đặt → Mạng → Kiểm soát truy cập → Thêm Lindo vào danh sách chặn rồi kết nối lại" },
            snippetBuilder = { "rules:\n  - PROCESS-NAME,$it,DIRECT" }
        ),
        KnownVpnApp(
            id = "flclash",
            name = "FlClash",
            packageName = "com.follow.clash",
            guideBuilder = { "Công cụ → Kiểm soát truy cập → Thêm Lindo vào danh sách chặn rồi kết nối lại" },
            snippetBuilder = { "rules:\n  - PROCESS-NAME,$it,DIRECT" }
        ),
        KnownVpnApp(
            id = "clash_mi",
            name = "Clash Mi",
            packageName = "com.nebula.clashmi",
            guideBuilder = { "Cài đặt → Proxy theo ứng dụng → Loại trừ Lindo rồi kết nối lại" },
            snippetBuilder = { "rules:\n  - PROCESS-NAME,$it,DIRECT" }
        ),
        KnownVpnApp(
            id = "v2rayng",
            name = "v2rayNG",
            packageName = "com.v2ray.ang",
            guideBuilder = { "Cài đặt → Proxy theo ứng dụng → Chọn Lindo ở chế độ bỏ qua rồi kết nối lại" },
            snippetBuilder = { it }
        ),
        KnownVpnApp(
            id = "sfa",
            name = "sing-box",
            packageName = "io.nekohasekai.sfa",
            guideBuilder = { "Cài đặt → Proxy theo ứng dụng → Chọn Lindo trong Exclude rồi kết nối lại" },
            snippetBuilder = { "\"exclude_package\": [\"$it\"]" }
        ),
        KnownVpnApp(
            id = "nekobox",
            name = "NekoBox",
            packageName = "moe.nb4a",
            guideBuilder = { "Cài đặt → Proxy theo ứng dụng → Chọn Lindo ở chế độ bỏ qua rồi kết nối lại" },
            snippetBuilder = { "\"package_name\": [\"$it\"], \"outbound\": \"direct\"" }
        ),
        KnownVpnApp(
            id = "surfboard",
            name = "Surfboard",
            packageName = "com.getsurfboard",
            guideBuilder = { "Cài đặt → Cài đặt VPN → Chọn Lindo trong danh sách bỏ qua rồi kết nối lại" },
            snippetBuilder = { it }
        ),
        KnownVpnApp(
            id = "wireguard",
            name = "WireGuard",
            packageName = "com.wireguard.android",
            guideBuilder = { "Sửa đường hầm → Tất cả ứng dụng → Loại trừ Lindo rồi lưu" },
            snippetBuilder = { it }
        ),
        KnownVpnApp(
            id = "mullvad",
            name = "Mullvad VPN",
            packageName = "com.mullvad.mullvadvpn",
            guideBuilder = { "Cài đặt → Split tunneling → Loại trừ Lindo" },
            snippetBuilder = { it }
        )
    )

    fun register(context: Context) {
        val appContext = context.applicationContext
        VpnBypassAssistantBridge.scanProvider = { scan(appContext) }
        VpnBypassAssistantBridge.openAppHandler = { pkg -> openPackage(appContext, pkg) }
        VpnBypassAssistantBridge.recheckHandler = {
            do_.linux.lindo.ech.EchGatewayManager.awaitReconcileAndProxyReady(2_500L)
            scan(appContext)
        }
    }

    private fun scan(context: Context): MobileVpnBypassSnapshot {
        val selfPackage = context.packageName.ifBlank { "do_.linux.lindo" }
        val vpnActive = runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val active = cm?.activeNetwork
            val caps = active?.let { cm.getNetworkCapabilities(it) }
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        }.getOrDefault(false)
        val pm = context.packageManager
        val installed = KNOWN_VPN_APPS.mapNotNull { candidate ->
            val exists = runCatching {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(candidate.packageName, 0)
                true
            }.getOrDefault(false)
            if (!exists) null else DetectedMobileVpnApp(
                id = candidate.id,
                name = candidate.name,
                packageName = candidate.packageName,
                guideZh = candidate.guideBuilder(selfPackage),
                ruleSnippet = candidate.snippetBuilder(selfPackage)
            )
        }
        return MobileVpnBypassSnapshot(
            appPackageName = selfPackage,
            vpnTransportActive = vpnActive,
            installedApps = installed
        )
    }

    private fun openPackage(context: Context, packageName: String): Boolean {
        return runCatching {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
