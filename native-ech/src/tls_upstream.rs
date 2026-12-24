use std::collections::HashMap;
#[cfg(not(any(target_os = "macos", target_os = "linux")))]
use std::io;
use std::net::{IpAddr, Ipv4Addr, SocketAddr};
use std::pin::Pin;
use std::sync::atomic::{AtomicBool, AtomicU32, AtomicU64, Ordering};
use std::sync::Arc;
use std::time::Duration;

#[cfg(not(any(target_os = "macos", target_os = "linux")))]
use boring2::ssl::{CertificateCompressionAlgorithm, CertificateCompressor};
use boring2::ssl::{SslConnector, SslConnectorBuilder, SslMethod, SslVerifyMode, SslVersion};
use boring2::x509::store::X509StoreBuilder;
use boring2::x509::X509;
use bytes::Bytes;
use http_body_util::combinators::BoxBody;
use http_body_util::BodyExt;
use hyper::body::Incoming;
use hyper::client::conn::{http1, http2};
use hyper::{Request, Response};
use hyper_util::rt::{TokioExecutor, TokioIo, TokioTimer};
use parking_lot::Mutex as SyncMutex;
use tokio::sync::Mutex as AsyncMutex;
use tokio::time::timeout;
use tokio_boring2::SslStream;

use crate::doh::DohResolver;
use crate::net_bind;
use crate::proxy::{SystemProxySpec, UpstreamProxy};

pub type BoxReqBody = BoxBody<Bytes, hyper::Error>;
pub type BoxRespBody = BoxBody<Bytes, hyper::Error>;

pub const H2_POOL_PROBE_TIMEOUT: Duration = Duration::from_secs(3);
/// Maximum wall-clock idle age for a pooled HTTP/2 sender before proactive eviction.
/// Uses `SystemTime` (`CLOCK_REALTIME`) rather than `Instant` (`CLOCK_MONOTONIC`) because
/// Linux/Android monotonic clocks pause during deep sleep while carrier NAT drops idle sockets.
pub const H2_POOL_MAX_IDLE_MS: u64 = 45_000;
/// Pooled ECH GET header failover budget: long enough that healthy 3–4.9s Discourse responses
/// (`/latest.json`, `/t/:id.json`) are never falsely aborted/duplicated, while genuinely blackholed
/// pooled sockets still fail over well before the 10s JS timeout.
pub const H2_POOL_GET_FAILOVER_TIMEOUT: Duration = Duration::from_secs(5);
pub const UPSTREAM_TCP_CONNECT_TIMEOUT: Duration = Duration::from_millis(3500);
pub const UPSTREAM_TLS_HANDSHAKE_TIMEOUT: Duration = Duration::from_millis(4000);
pub const HEDGED_TLS_BACKUP_DELAY: Duration = Duration::from_millis(1500);
/// Shorter backup hedge delay used immediately after evicting a timed-out pooled H2 sender:
/// if the current `sticky_ip` is healthy, fresh TLS+ECH reconnects in <800ms and preserves
/// `sticky_ip` / `cf_clearance`; if the edge truly blackholed, backup promotes within ~5.8s.
pub const HEDGED_TLS_AFTER_POOL_TIMEOUT_DELAY: Duration = Duration::from_millis(800);
pub const UPSTREAM_GET_HEADER_TIMEOUT: Duration = Duration::from_secs(8);

fn now_epoch_ms() -> u64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .unwrap_or_default()
        .as_millis() as u64
}

/// Validates that `bytes` is a syntactically well-formed RFC 9849 `ECHConfigList` (`0xfe0d`),
/// rejecting empty slices and BoringSSL's 5-byte `[0xfe, 0x0d, 0xff, 0xff, 0xff]` syntax-error placeholder.
pub fn is_valid_ech_config_list(bytes: &[u8]) -> bool {
    if bytes.len() < 6 {
        return false;
    }
    let list_len = usize::from(u16::from_be_bytes([bytes[0], bytes[1]]));
    if list_len == 0 || list_len + 2 != bytes.len() {
        return false;
    }
    let first_ver = u16::from_be_bytes([bytes[2], bytes[3]]);
    let first_len = usize::from(u16::from_be_bytes([bytes[4], bytes[5]]));
    first_ver == 0xfe0d && first_len > 0 && 4 + first_len <= list_len
}

fn is_ech_rejected_error(err: &boring2::ssl::Error) -> bool {
    err.ssl_error().is_some_and(|stack| {
        stack
            .errors()
            .iter()
            .any(|e| e.reason() == Some("ECH_REJECTED"))
    })
}

fn empty_req_body() -> BoxReqBody {
    http_body_util::Empty::<Bytes>::new()
        .map_err(|never| match never {})
        .boxed()
}

/// Computes response-header wait timeout for upstream ECH HTTP/1.1 & HTTP/2 requests.
/// Multipart `/uploads` streams full file bytes and waits for Discourse synchronous S3 processing before
/// response headers arrive, so it MUST NOT be capped at 8s; GET/HEAD/OPTIONS are converged to 8s
/// so degraded upstream streams fail faster than the WebView JS bridge timeout (10s).
pub fn upstream_send_timeout_for_path(method: &http::Method, path: &str) -> Duration {
    let lower_path = path.to_ascii_lowercase();
    if lower_path.contains("/uploads") {
        Duration::from_secs(95)
    } else if matches!(*method, http::Method::GET | http::Method::HEAD | http::Method::OPTIONS) {
        UPSTREAM_GET_HEADER_TIMEOUT
    } else {
        Duration::from_secs(25)
    }
}

static ECH_HANDSHAKE_COUNT: AtomicU64 = AtomicU64::new(0);
static LAST_ECH_ACCEPTED: AtomicBool = AtomicBool::new(false);

pub fn ech_handshake_count() -> u64 {
    ECH_HANDSHAKE_COUNT.load(Ordering::Relaxed)
}

pub fn last_ech_accepted() -> bool {
    LAST_ECH_ACCEPTED.load(Ordering::Relaxed)
}

pub fn reset_ech_handshake_stats() {
    ECH_HANDSHAKE_COUNT.store(0, Ordering::Relaxed);
    LAST_ECH_ACCEPTED.store(false, Ordering::Relaxed);
}

#[cfg(not(any(target_os = "macos", target_os = "linux")))]
struct BrotliCertDecompressor;

#[cfg(not(any(target_os = "macos", target_os = "linux")))]
impl CertificateCompressor for BrotliCertDecompressor {
    const ALGORITHM: CertificateCompressionAlgorithm = CertificateCompressionAlgorithm::BROTLI;
    const CAN_COMPRESS: bool = false;
    const CAN_DECOMPRESS: bool = true;

    fn compress<W>(&self, _input: &[u8], _output: &mut W) -> io::Result<()>
    where
        W: io::Write,
    {
        Err(io::Error::new(
            io::ErrorKind::Unsupported,
            "client does not compress server certs",
        ))
    }

    fn decompress<W>(&self, input: &[u8], output: &mut W) -> io::Result<()>
    where
        W: io::Write,
    {
        brotli_decompressor::BrotliDecompress(&mut io::Cursor::new(input), output)
    }
}

/// Optional deterministic target override used in offline unit/integration tests.
#[derive(Clone)]
pub struct TestTargetOverride {
    pub addr: SocketAddr,
    pub ech_config_list: Vec<u8>,
    pub ca_cert: X509,
}

#[derive(Clone, Hash, PartialEq, Eq)]
struct PoolKey {
    host: String,
    network_gen: u64,
    system_bridge: bool,
    proxy_spec: SystemProxySpec,
}

type H2Sender = http2::SendRequest<BoxReqBody>;

#[derive(Clone)]
struct PooledH2Entry {
    sender: H2Sender,
    last_used_epoch_ms: Arc<AtomicU64>,
    /// Cloudflare edge the session is connected to (EchDirect only). `PoolKey` deliberately has no
    /// IP so a healthy session survives a sticky-IP change; sessions are dropped once their edge is
    /// marked degraded (rotation / failed hedged primary) instead.
    edge_ip: Option<Ipv4Addr>,
}

pub struct UpstreamPool {
    connector: Arc<SslConnector>,
    doh: Arc<DohResolver>,
    h2_pool: SyncMutex<HashMap<PoolKey, PooledH2Entry>>,
    connect_locks: SyncMutex<HashMap<String, Arc<AsyncMutex<()>>>>,
    /// Chromium major the connector's TLS profile was built for (`0` = unknown/modern). Kept so
    /// per-connection ALPS codepoint selection matches the rest of the emulated ClientHello.
    chromium_major: u32,
    /// Single-flight guard for `spawn_hedged_primary_check`.
    hedged_primary_check_in_flight: Arc<AtomicBool>,
    test_override: Option<TestTargetOverride>,
    #[cfg(test)]
    test_ip_port_map: Option<HashMap<std::net::Ipv4Addr, SocketAddr>>,
    #[cfg(test)]
    test_tls_timeout: Option<Duration>,
}

impl UpstreamPool {
    pub fn new(doh: Arc<DohResolver>) -> Result<Arc<Self>, String> {
        let chromium_major = chromium_major_version();
        let builder = build_chromium_connector_builder_for_major(None, chromium_major)?;
        Ok(Arc::new(Self {
            connector: Arc::new(builder.build()),
            doh,
            h2_pool: SyncMutex::new(HashMap::new()),
            connect_locks: SyncMutex::new(HashMap::new()),
            chromium_major,
            hedged_primary_check_in_flight: Arc::new(AtomicBool::new(false)),
            test_override: None,
            #[cfg(test)]
            test_ip_port_map: None,
            #[cfg(test)]
            test_tls_timeout: None,
        }))
    }

    pub fn new_with_test_override(
        doh: Arc<DohResolver>,
        override_cfg: TestTargetOverride,
    ) -> Result<Arc<Self>, String> {
        let chromium_major = chromium_major_version();
        let builder = build_chromium_connector_builder_for_major(Some(&override_cfg.ca_cert), chromium_major)?;
        Ok(Arc::new(Self {
            connector: Arc::new(builder.build()),
            doh,
            h2_pool: SyncMutex::new(HashMap::new()),
            connect_locks: SyncMutex::new(HashMap::new()),
            chromium_major,
            hedged_primary_check_in_flight: Arc::new(AtomicBool::new(false)),
            test_override: Some(override_cfg),
            #[cfg(test)]
            test_ip_port_map: None,
            #[cfg(test)]
            test_tls_timeout: None,
        }))
    }

    #[cfg(test)]
    pub fn new_for_doh_rotation_test(
        doh: Arc<DohResolver>,
        ca_cert: &X509,
        ip_port_map: HashMap<std::net::Ipv4Addr, SocketAddr>,
        tls_timeout: Duration,
    ) -> Result<Arc<Self>, String> {
        let chromium_major = chromium_major_version();
        let builder = build_chromium_connector_builder_for_major(Some(ca_cert), chromium_major)?;
        Ok(Arc::new(Self {
            connector: Arc::new(builder.build()),
            doh,
            h2_pool: SyncMutex::new(HashMap::new()),
            connect_locks: SyncMutex::new(HashMap::new()),
            chromium_major,
            hedged_primary_check_in_flight: Arc::new(AtomicBool::new(false)),
            test_override: None,
            test_ip_port_map: Some(ip_port_map),
            test_tls_timeout: Some(tls_timeout),
        }))
    }

    fn host_connect_lock(&self, host: &str) -> Arc<AsyncMutex<()>> {
        let key = crate::ca::normalize_host(host);
        let mut guard = self.connect_locks.lock();
        if guard.len() > 64 {
            guard.retain(|_, lock| Arc::strong_count(lock) > 1);
        }
        Arc::clone(
            guard
                .entry(key)
                .or_insert_with(|| Arc::new(AsyncMutex::new(()))),
        )
    }

    async fn rotate_sticky_on_failure(&self, path: &str) {
        // MessageBus long-polls (`/message-bus/`) intentionally hold open for 20-30s on ping.linux.do;
        // never let a long-poll timeout poison `linux.do`'s healthy global sticky IP.
        if path.to_ascii_lowercase().contains("/message-bus/") {
            return;
        }
        if self.test_override.is_none() {
            let _ = self.doh.rotate_current_sticky_ip().await;
        }
    }

    /// Sends an HTTP request to `host` over BoringSSL TLS 1.3 + ECH + physical socket,
    /// reusing pooled HTTP/2 sessions per `(host, network_gen)` or falling back to HTTP/1.1.
    pub async fn send_request(
        &self,
        host: &str,
        req: Request<Incoming>,
    ) -> Result<Response<BoxRespBody>, String> {
        let is_bodyless = matches!(
            *req.method(),
            http::Method::GET | http::Method::HEAD | http::Method::OPTIONS
        );
        let req_path = req.uri().path().to_string();
        let send_timeout = upstream_send_timeout_for_path(req.method(), &req_path);

        let mut pooled_timed_out = false;
        if is_bodyless {
            let (parts, _incoming) = req.into_parts();
            let lower_path = req_path.to_ascii_lowercase();
            let skip_short_failover =
                lower_path.contains("/message-bus/") || lower_path.contains("/search");
            let pooled_get_timeout = if skip_short_failover {
                send_timeout
            } else {
                H2_POOL_GET_FAILOVER_TIMEOUT
            };
            if let Some((mut sender, last_used)) = self.take_ready_h2_sender(host) {
                if !sender.is_closed() {
                    match timeout(H2_POOL_PROBE_TIMEOUT, sender.ready()).await {
                        Ok(Ok(())) => {
                            let mut pooled_req =
                                Request::from_parts(parts.clone(), empty_req_body());
                            normalize_for_h2(host, &mut pooled_req);
                            match timeout(pooled_get_timeout, sender.send_request(pooled_req)).await
                            {
                                Ok(Ok(resp)) => {
                                    last_used.store(now_epoch_ms(), Ordering::Relaxed);
                                    return Ok(resp.map(|b| b.boxed()));
                                }
                                Ok(Err(_)) => {
                                    self.evict_h2_sender(host);
                                }
                                Err(_) => {
                                    // Evict the stale pooled socket WITHOUT rotating `sticky_ip`:
                                    // reconnect to the same `sticky_ip` first so carrier CG-NAT egress stays pinned.
                                    self.evict_h2_sender(host);
                                    pooled_timed_out = true;
                                    if skip_short_failover {
                                        return Err("pooled h2 send timeout".to_string());
                                    }
                                }
                            }
                        }
                        Ok(Err(_)) => {
                            self.evict_h2_sender(host);
                        }
                        Err(_) => {
                            self.evict_h2_sender(host);
                            pooled_timed_out = true;
                        }
                    }
                } else {
                    self.evict_h2_sender(host);
                }
            }
            let hedge_delay = if pooled_timed_out {
                HEDGED_TLS_AFTER_POOL_TIMEOUT_DELAY
            } else {
                HEDGED_TLS_BACKUP_DELAY
            };
            return self
                .connect_and_send_with_hedge(
                    host,
                    Request::from_parts(parts, empty_req_body()),
                    hedge_delay,
                )
                .await;
        }

        let mut boxed_req = req.map(|b| b.boxed());
        if let Some((mut sender, last_used)) = self.take_ready_h2_sender(host) {
            if !sender.is_closed() {
                match timeout(H2_POOL_PROBE_TIMEOUT, sender.ready()).await {
                    Ok(Ok(())) => {
                        normalize_for_h2(host, &mut boxed_req);
                        return match timeout(send_timeout, sender.send_request(boxed_req)).await {
                            Ok(Ok(resp)) => {
                                last_used.store(now_epoch_ms(), Ordering::Relaxed);
                                Ok(resp.map(|b| b.boxed()))
                            }
                            Ok(Err(e)) => {
                                self.evict_h2_sender(host);
                                Err(format!("pooled h2 send failed: {e}"))
                            }
                            Err(_) => {
                                self.evict_h2_sender(host);
                                Err("pooled h2 send timeout".to_string())
                            }
                        };
                    }
                    Ok(Err(_)) => {
                        self.evict_h2_sender(host);
                    }
                    Err(_) => {
                        self.evict_h2_sender(host);
                        pooled_timed_out = true;
                    }
                }
            } else {
                self.evict_h2_sender(host);
            }
        }

        let hedge_delay = if pooled_timed_out {
            HEDGED_TLS_AFTER_POOL_TIMEOUT_DELAY
        } else {
            HEDGED_TLS_BACKUP_DELAY
        };
        self.connect_and_send_with_hedge(host, boxed_req, hedge_delay)
            .await
    }

    /// Sends an HTTP request to `host` over BoringSSL TLS 1.3 + HTTP/2 using the host's normal
    /// OS/TUN routing table (including FakeIP) or explicit upstream `http_proxy`, without DoH ECH override.
    pub async fn send_request_via_system(
        &self,
        host: &str,
        req: Request<Incoming>,
        http_proxy: Option<SocketAddr>,
        listen_port: u16,
    ) -> Result<Response<BoxRespBody>, String> {
        let spec = match http_proxy {
            Some(addr) => SystemProxySpec::Proxy {
                proxy: UpstreamProxy::from_socket_addr(addr),
                bypass: Vec::new(),
            },
            None => SystemProxySpec::Direct,
        };
        self.send_request_via_system_spec(host, req, spec, listen_port)
            .await
    }

    pub async fn send_request_via_system_spec(
        &self,
        host: &str,
        req: Request<Incoming>,
        proxy_spec: SystemProxySpec,
        listen_port: u16,
    ) -> Result<Response<BoxRespBody>, String> {
        let is_bodyless = matches!(
            *req.method(),
            http::Method::GET | http::Method::HEAD | http::Method::OPTIONS
        );
        let send_timeout = upstream_send_timeout_for_path(req.method(), req.uri().path());

        if is_bodyless {
            let (parts, _incoming) = req.into_parts();
            if let Some((mut sender, last_used)) = self.take_ready_h2_sender_mode(host, true, &proxy_spec) {
                if !sender.is_closed() {
                    match timeout(H2_POOL_PROBE_TIMEOUT, sender.ready()).await {
                        Ok(Ok(())) => {
                            let mut pooled_req =
                                Request::from_parts(parts.clone(), empty_req_body());
                            normalize_for_h2(host, &mut pooled_req);
                            // On system-proxy/TUN routes there is no sticky_ip rotation; never abort and
                            // duplicate a healthy >3s GET while waiting for response headers.
                            match timeout(send_timeout, sender.send_request(pooled_req)).await {
                                Ok(Ok(resp)) => {
                                    last_used.store(now_epoch_ms(), Ordering::Relaxed);
                                    return Ok(resp.map(|b| b.boxed()));
                                }
                                Ok(Err(_)) => {
                                    self.evict_h2_sender_mode(host, true, &proxy_spec);
                                }
                                Err(_) => {
                                    self.evict_h2_sender_mode(host, true, &proxy_spec);
                                    return Err("pooled system h2 send timeout".to_string());
                                }
                            }
                        }
                        _ => self.evict_h2_sender_mode(host, true, &proxy_spec),
                    }
                } else {
                    self.evict_h2_sender_mode(host, true, &proxy_spec);
                }
            }
            return self
                .connect_and_send_system(
                    host,
                    Request::from_parts(parts, empty_req_body()),
                    &proxy_spec,
                    listen_port,
                )
                .await;
        }

        let mut boxed_req = req.map(|b| b.boxed());
        if let Some((mut sender, last_used)) = self.take_ready_h2_sender_mode(host, true, &proxy_spec) {
            if !sender.is_closed() {
                match timeout(H2_POOL_PROBE_TIMEOUT, sender.ready()).await {
                    Ok(Ok(())) => {
                        normalize_for_h2(host, &mut boxed_req);
                        return match timeout(send_timeout, sender.send_request(boxed_req)).await {
                            Ok(Ok(resp)) => {
                                last_used.store(now_epoch_ms(), Ordering::Relaxed);
                                Ok(resp.map(|b| b.boxed()))
                            }
                            Ok(Err(e)) => {
                                self.evict_h2_sender_mode(host, true, &proxy_spec);
                                Err(format!("pooled system h2 send failed: {e}"))
                            }
                            Err(_) => {
                                self.evict_h2_sender_mode(host, true, &proxy_spec);
                                Err("pooled system h2 send timeout".to_string())
                            }
                        };
                    }
                    _ => self.evict_h2_sender_mode(host, true, &proxy_spec),
                }
            } else {
                self.evict_h2_sender_mode(host, true, &proxy_spec);
            }
        }

        self.connect_and_send_system(host, boxed_req, &proxy_spec, listen_port)
            .await
    }

    fn take_ready_h2_sender(&self, host: &str) -> Option<(H2Sender, Arc<AtomicU64>)> {
        self.take_ready_h2_sender_mode(host, false, &SystemProxySpec::Direct)
    }

    fn take_ready_h2_sender_mode(
        &self,
        host: &str,
        system_bridge: bool,
        proxy_spec: &SystemProxySpec,
    ) -> Option<(H2Sender, Arc<AtomicU64>)> {
        let key = PoolKey {
            host: crate::ca::normalize_host(host),
            network_gen: net_bind::network_gen(),
            system_bridge,
            proxy_spec: proxy_spec.clone(),
        };
        let now_ms = now_epoch_ms();
        let mut guard = self.h2_pool.lock();
        if let Some(entry) = guard.get(&key) {
            let last_ms = entry.last_used_epoch_ms.load(Ordering::Relaxed);
            let expired = last_ms > 0
                && (now_ms.saturating_sub(last_ms) >= H2_POOL_MAX_IDLE_MS
                    || last_ms.saturating_sub(now_ms) >= H2_POOL_MAX_IDLE_MS);
            let edge_degraded = !system_bridge
                && entry.edge_ip.is_some_and(|ip| self.doh.is_ip_degraded(ip));
            if !entry.sender.is_closed() && !expired && !edge_degraded {
                return Some((entry.sender.clone(), Arc::clone(&entry.last_used_epoch_ms)));
            }
            guard.remove(&key);
        }
        None
    }

    fn store_h2_sender(
        &self,
        host: &str,
        net_gen: u64,
        edge_ip: Option<Ipv4Addr>,
        sender: H2Sender,
    ) -> Arc<AtomicU64> {
        self.store_h2_sender_entry(host, net_gen, false, &SystemProxySpec::Direct, edge_ip, sender)
    }

    fn store_h2_sender_mode(
        &self,
        host: &str,
        net_gen: u64,
        system_bridge: bool,
        proxy_spec: &SystemProxySpec,
        sender: H2Sender,
    ) -> Arc<AtomicU64> {
        self.store_h2_sender_entry(host, net_gen, system_bridge, proxy_spec, None, sender)
    }

    fn store_h2_sender_entry(
        &self,
        host: &str,
        net_gen: u64,
        system_bridge: bool,
        proxy_spec: &SystemProxySpec,
        edge_ip: Option<Ipv4Addr>,
        sender: H2Sender,
    ) -> Arc<AtomicU64> {
        let key = PoolKey {
            host: crate::ca::normalize_host(host),
            network_gen: net_gen,
            system_bridge,
            proxy_spec: proxy_spec.clone(),
        };
        let last_used = Arc::new(AtomicU64::new(now_epoch_ms()));
        self.h2_pool.lock().insert(
            key,
            PooledH2Entry {
                sender,
                last_used_epoch_ms: Arc::clone(&last_used),
                edge_ip,
            },
        );
        last_used
    }

    #[cfg(test)]
    pub fn backdate_pooled_h2_idle_for_test(&self, host: &str, age_ms: u64) {
        let clean = crate::ca::normalize_host(host);
        let target = now_epoch_ms().saturating_sub(age_ms);
        let guard = self.h2_pool.lock();
        for (k, entry) in guard.iter() {
            if k.host == clean {
                entry.last_used_epoch_ms.store(target, Ordering::Relaxed);
            }
        }
    }

    fn evict_h2_sender(&self, host: &str) {
        self.evict_h2_sender_mode(host, false, &SystemProxySpec::Direct);
    }

    fn evict_h2_sender_mode(
        &self,
        host: &str,
        system_bridge: bool,
        proxy_spec: &SystemProxySpec,
    ) {
        let clean = crate::ca::normalize_host(host);
        self.h2_pool.lock().retain(|k, _| {
            !(k.host == clean && k.system_bridge == system_bridge && &k.proxy_spec == proxy_spec)
        });
    }

    pub fn clear_h2_pool(&self) {
        self.h2_pool.lock().clear();
    }

    /// Drops only the EchDirect pooled sessions pinned to `edge_ip` (a rotated-away sticky IP),
    /// leaving sessions to other edges and every system-route session untouched.
    pub fn evict_h2_senders_for_edge_ip(&self, edge_ip: Ipv4Addr) {
        self.h2_pool
            .lock()
            .retain(|k, entry| k.system_bridge || entry.edge_ip != Some(edge_ip));
    }

    async fn connect_and_send_with_hedge(
        &self,
        host: &str,
        mut req: Request<BoxReqBody>,
        initial_hedge_delay: Duration,
    ) -> Result<Response<BoxRespBody>, String> {
        enum EstablishedSender {
            H2(http2::SendRequest<BoxReqBody>, Arc<AtomicU64>),
            H1(EstablishedTls),
        }

        let req_path = req.uri().path().to_string();
        let send_timeout = upstream_send_timeout_for_path(req.method(), &req_path);
        let clean_host = crate::ca::normalize_host(host);
        let host_lock = self.host_connect_lock(host);

        // Hold `host_lock` ONLY while establishing/coalescing the H2 session (TLS + H2 handshake + pool insert).
        // Release it strictly BEFORE `sender.send_request(req).await` so concurrent callers multiplex over H2
        // instead of serializing behind a slow 25s/95s upstream response.
        let established = {
            let _guard = host_lock.lock().await;
            let mut ready_h2: Option<(http2::SendRequest<BoxReqBody>, Arc<AtomicU64>)> = None;
            let mut effective_hedge_delay = initial_hedge_delay;
            if let Some((mut sender, last_used)) = self.take_ready_h2_sender(host) {
                if !sender.is_closed() {
                    match timeout(H2_POOL_PROBE_TIMEOUT, sender.ready()).await {
                        Ok(Ok(())) => {
                            ready_h2 = Some((sender, last_used));
                        }
                        Ok(Err(_)) => {
                            self.evict_h2_sender(host);
                        }
                        Err(_) => {
                            self.evict_h2_sender(host);
                            effective_hedge_delay = HEDGED_TLS_AFTER_POOL_TIMEOUT_DELAY;
                        }
                    }
                } else {
                    self.evict_h2_sender(host);
                }
            }

            if let Some((sender, last_used)) = ready_h2 {
                EstablishedSender::H2(sender, last_used)
            } else {
                let conn = self
                    .establish_tls_ech_with_hedge(host, effective_hedge_delay)
                    .await?;
                let net_gen = conn.network_gen;
                let edge_ip = conn.edge_ip;
                let alpn = conn
                    .tls
                    .ssl()
                    .selected_alpn_protocol()
                    .unwrap_or(b"http/1.1")
                    .to_vec();
                if alpn.as_slice() == b"h2" {
                    let io = TokioIo::new(conn.tls);
                    let mut h2_builder = http2::Builder::new(TokioExecutor::new());
                    #[cfg(any(target_os = "macos", target_os = "linux"))]
                    {
                        h2_builder
                            .timer(TokioTimer::new())
                            .max_frame_size(None)
                            .initial_stream_window_size(2_097_152)
                            .initial_connection_window_size(10_551_296)
                            .max_concurrent_streams(100)
                            .keep_alive_interval(Duration::from_secs(20))
                            .keep_alive_timeout(Duration::from_secs(5))
                            .keep_alive_while_idle(true);
                    }
                    #[cfg(not(any(target_os = "macos", target_os = "linux")))]
                    {
                        h2_builder
                            .timer(TokioTimer::new())
                            .max_frame_size(None)
                            .initial_stream_window_size(6_291_456)
                            .initial_connection_window_size(15_728_640)
                            .header_table_size(65_536)
                            .max_header_list_size(262_144)
                            .keep_alive_interval(Duration::from_secs(20))
                            .keep_alive_timeout(Duration::from_secs(5))
                            .keep_alive_while_idle(true);
                    }

                    let (mut sender, driver) = match timeout(
                        UPSTREAM_TLS_HANDSHAKE_TIMEOUT,
                        h2_builder.handshake::<_, BoxReqBody>(io),
                    )
                    .await
                    {
                        Ok(Ok(pair)) => pair,
                        Ok(Err(e)) => return Err(format!("h2 handshake: {e}")),
                        Err(_) => {
                            self.rotate_sticky_on_failure(&req_path).await;
                            return Err("h2 handshake timeout".to_string());
                        }
                    };
                    tokio::spawn(async move {
                        let _ = driver.await;
                    });
                    match timeout(H2_POOL_PROBE_TIMEOUT, sender.ready()).await {
                        Ok(Ok(())) => {}
                        Ok(Err(e)) => return Err(format!("h2 sender ready: {e}")),
                        Err(_) => {
                            self.rotate_sticky_on_failure(&req_path).await;
                            return Err("h2 sender ready timeout".to_string());
                        }
                    }
                    let last_used =
                        self.store_h2_sender(&clean_host, net_gen, edge_ip, sender.clone());
                    EstablishedSender::H2(sender, last_used)
                } else {
                    EstablishedSender::H1(conn)
                }
            }
        };

        match established {
            EstablishedSender::H2(mut sender, last_used) => {
                normalize_for_h2(host, &mut req);
                match timeout(send_timeout, sender.send_request(req)).await {
                    Ok(Ok(resp)) => {
                        last_used.store(now_epoch_ms(), Ordering::Relaxed);
                        Ok(resp.map(|b| b.boxed()))
                    }
                    Ok(Err(e)) => {
                        self.evict_h2_sender(&clean_host);
                        Err(format!("h2 send: {e}"))
                    }
                    Err(_) => {
                        // TLS + H2 to this edge just succeeded, so a response-header timeout is a
                        // slow origin (peak /search, big topics), not a dead edge: never rotate the
                        // sticky IP for it. Only connect/TLS/session-setup failures rotate.
                        self.evict_h2_sender(&clean_host);
                        Err("h2 send timeout".to_string())
                    }
                }
            }
            EstablishedSender::H1(conn) => {
                let io = TokioIo::new(conn.tls);
                let (mut sender, driver) = match timeout(
                    UPSTREAM_TLS_HANDSHAKE_TIMEOUT,
                    http1::Builder::new().handshake::<_, BoxReqBody>(io),
                )
                .await
                {
                    Ok(Ok(pair)) => pair,
                    Ok(Err(e)) => return Err(format!("http1 handshake: {e}")),
                    Err(_) => {
                        self.rotate_sticky_on_failure(&req_path).await;
                        return Err("http1 handshake timeout".to_string());
                    }
                };
                tokio::spawn(async move {
                    let _ = driver.await;
                });
                match timeout(H2_POOL_PROBE_TIMEOUT, sender.ready()).await {
                    Ok(Ok(())) => {}
                    Ok(Err(e)) => return Err(format!("http1 ready: {e}")),
                    Err(_) => {
                        self.rotate_sticky_on_failure(&req_path).await;
                        return Err("http1 ready timeout".to_string());
                    }
                }
                normalize_for_h1(host, &mut req);
                match timeout(send_timeout, sender.send_request(req)).await {
                    Ok(Ok(resp)) => Ok(resp.map(|b| b.boxed())),
                    Ok(Err(e)) => Err(format!("http1 send: {e}")),
                    Err(_) => {
                        // Slow origin on a freshly established connection; see the H2 branch.
                        Err("http1 send timeout".to_string())
                    }
                }
            }
        }
    }

    async fn connect_and_send_system(
        &self,
        host: &str,
        mut req: Request<BoxReqBody>,
        proxy_spec: &SystemProxySpec,
        listen_port: u16,
    ) -> Result<Response<BoxRespBody>, String> {
        enum EstablishedSender {
            H2(http2::SendRequest<BoxReqBody>, Arc<AtomicU64>),
            H1(EstablishedTls),
        }

        let send_timeout = upstream_send_timeout_for_path(req.method(), req.uri().path());
        let clean_host = crate::ca::normalize_host(host);
        let host_lock = self.host_connect_lock(host);

        let established = {
            let _guard = host_lock.lock().await;
            let mut ready_h2: Option<(http2::SendRequest<BoxReqBody>, Arc<AtomicU64>)> = None;
            if let Some((mut sender, last_used)) = self.take_ready_h2_sender_mode(host, true, proxy_spec) {
                if !sender.is_closed() {
                    match timeout(H2_POOL_PROBE_TIMEOUT, sender.ready()).await {
                        Ok(Ok(())) => {
                            ready_h2 = Some((sender, last_used));
                        }
                        _ => self.evict_h2_sender_mode(host, true, proxy_spec),
                    }
                } else {
                    self.evict_h2_sender_mode(host, true, proxy_spec);
                }
            }

            if let Some((sender, last_used)) = ready_h2 {
                EstablishedSender::H2(sender, last_used)
            } else {
                let conn = self
                    .establish_tls_system(host, proxy_spec, listen_port)
                    .await?;
                let net_gen = conn.network_gen;
                let alpn = conn
                    .tls
                    .ssl()
                    .selected_alpn_protocol()
                    .unwrap_or(b"http/1.1")
                    .to_vec();
                if alpn.as_slice() == b"h2" {
                    let io = TokioIo::new(conn.tls);
                    let mut h2_builder = http2::Builder::new(TokioExecutor::new());
                    #[cfg(any(target_os = "macos", target_os = "linux"))]
                    {
                        h2_builder
                            .timer(TokioTimer::new())
                            .max_frame_size(None)
                            .initial_stream_window_size(2_097_152)
                            .initial_connection_window_size(10_551_296)
                            .max_concurrent_streams(100)
                            .keep_alive_interval(Duration::from_secs(20))
                            .keep_alive_timeout(Duration::from_secs(5))
                            .keep_alive_while_idle(true);
                    }
                    #[cfg(not(any(target_os = "macos", target_os = "linux")))]
                    {
                        h2_builder
                            .timer(TokioTimer::new())
                            .max_frame_size(None)
                            .initial_stream_window_size(6_291_456)
                            .initial_connection_window_size(15_728_640)
                            .header_table_size(65_536)
                            .max_header_list_size(262_144)
                            .keep_alive_interval(Duration::from_secs(20))
                            .keep_alive_timeout(Duration::from_secs(5))
                            .keep_alive_while_idle(true);
                    }

                    let (mut sender, driver) = match timeout(
                        UPSTREAM_TLS_HANDSHAKE_TIMEOUT,
                        h2_builder.handshake::<_, BoxReqBody>(io),
                    )
                    .await
                    {
                        Ok(Ok(pair)) => pair,
                        Ok(Err(e)) => return Err(format!("system h2 handshake: {e}")),
                        Err(_) => return Err("system h2 handshake timeout".to_string()),
                    };
                    tokio::spawn(async move {
                        let _ = driver.await;
                    });
                    match timeout(H2_POOL_PROBE_TIMEOUT, sender.ready()).await {
                        Ok(Ok(())) => {}
                        Ok(Err(e)) => return Err(format!("system h2 sender ready: {e}")),
                        Err(_) => return Err("system h2 sender ready timeout".to_string()),
                    }
                    let last_used = self.store_h2_sender_mode(
                        &clean_host,
                        net_gen,
                        true,
                        proxy_spec,
                        sender.clone(),
                    );
                    EstablishedSender::H2(sender, last_used)
                } else {
                    EstablishedSender::H1(conn)
                }
            }
        };

        match established {
            EstablishedSender::H2(mut sender, last_used) => {
                normalize_for_h2(host, &mut req);
                match timeout(send_timeout, sender.send_request(req)).await {
                    Ok(Ok(resp)) => {
                        last_used.store(now_epoch_ms(), Ordering::Relaxed);
                        Ok(resp.map(|b| b.boxed()))
                    }
                    Ok(Err(e)) => {
                        self.evict_h2_sender_mode(&clean_host, true, proxy_spec);
                        Err(format!("system h2 send: {e}"))
                    }
                    Err(_) => {
                        self.evict_h2_sender_mode(&clean_host, true, proxy_spec);
                        Err("system h2 send timeout".to_string())
                    }
                }
            }
            EstablishedSender::H1(conn) => {
                let io = TokioIo::new(conn.tls);
                let (mut sender, driver) = match timeout(
                    UPSTREAM_TLS_HANDSHAKE_TIMEOUT,
                    http1::Builder::new().handshake::<_, BoxReqBody>(io),
                )
                .await
                {
                    Ok(Ok(pair)) => pair,
                    Ok(Err(e)) => return Err(format!("system http1 handshake: {e}")),
                    Err(_) => return Err("system http1 handshake timeout".to_string()),
                };
                tokio::spawn(async move {
                    let _ = driver.await;
                });
                match timeout(H2_POOL_PROBE_TIMEOUT, sender.ready()).await {
                    Ok(Ok(())) => {}
                    Ok(Err(e)) => return Err(format!("system http1 ready: {e}")),
                    Err(_) => return Err("system http1 ready timeout".to_string()),
                }
                normalize_for_h1(host, &mut req);
                match timeout(send_timeout, sender.send_request(req)).await {
                    Ok(Ok(resp)) => Ok(resp.map(|b| b.boxed())),
                    Ok(Err(e)) => Err(format!("system http1 send: {e}")),
                    Err(_) => Err("system http1 send timeout".to_string()),
                }
            }
        }
    }

    async fn establish_tls_system(
        &self,
        host: &str,
        proxy_spec: &SystemProxySpec,
        listen_port: u16,
    ) -> Result<EstablishedTls, String> {
        let net_gen = net_bind::network_gen();
        let sni_host = strip_default_https_port(host);
        let tcp =
            crate::proxy::connect_passthrough_with_spec(sni_host, 443, proxy_spec, listen_port)
                .await?;

        let mut cfg = self
            .connector
            .configure()
            .map_err(|e| format!("system bridge connector configure: {e}"))?;
        #[cfg(not(any(target_os = "macos", target_os = "linux")))]
        {
            let _ = cfg.add_application_settings(b"h2");
            cfg.set_alps_use_new_codepoint(chromium_alps_use_new_codepoint(self.chromium_major));
        }
        cfg.set_enable_ech_grease(true);

        let ssl = cfg
            .into_ssl(sni_host)
            .map_err(|e| format!("system bridge into_ssl({sni_host}): {e}"))?;
        let mut tls =
            SslStream::new(ssl, tcp).map_err(|e| format!("system bridge ssl stream: {e}"))?;

        let tls_handshake_timeout = {
            #[cfg(test)]
            {
                self.test_tls_timeout.unwrap_or(UPSTREAM_TLS_HANDSHAKE_TIMEOUT)
            }
            #[cfg(not(test))]
            {
                UPSTREAM_TLS_HANDSHAKE_TIMEOUT
            }
        };

        timeout(tls_handshake_timeout, Pin::new(&mut tls).connect())
            .await
            .map_err(|_| format!("system bridge tls handshake timeout for {sni_host}"))?
            .map_err(|e| format!("system bridge tls connect ({sni_host}): {e}"))?;

        Ok(EstablishedTls {
            tls,
            network_gen: net_gen,
            edge_ip: None,
        })
    }

    fn map_dial_addr(&self, addr: SocketAddr) -> SocketAddr {
        #[cfg(test)]
        {
            if let (Some(ref map), IpAddr::V4(v4)) = (&self.test_ip_port_map, addr.ip()) {
                return map.get(&v4).copied().unwrap_or(addr);
            }
        }
        addr
    }

    async fn connect_single_tls_ech(
        &self,
        host: &str,
        edge_ip: Option<Ipv4Addr>,
        dial_addr: SocketAddr,
        ech_list: &[u8],
        tls_handshake_timeout: Duration,
    ) -> Result<EstablishedTls, SingleHandshakeError> {
        handshake_tls_ech(
            &self.connector,
            self.chromium_major,
            host,
            edge_ip,
            dial_addr,
            ech_list,
            tls_handshake_timeout,
            true,
        )
        .await
    }

    /// After a hedged backup out-raced a still-pending primary, re-checks the primary edge with a
    /// fresh handshake in the background (at most one at a time). Only a real failure or timeout
    /// promotes the backup and degrades the primary; a slow-but-healthy primary keeps sticky.
    #[allow(clippy::too_many_arguments)]
    fn spawn_hedged_primary_check(
        &self,
        host: &str,
        primary_v4: Ipv4Addr,
        primary_dial: SocketAddr,
        ech_list: &[u8],
        tls_handshake_timeout: Duration,
        backup_v4: Ipv4Addr,
        lookup_gen: u64,
    ) {
        if self.hedged_primary_check_in_flight.swap(true, Ordering::AcqRel) {
            return;
        }
        let connector = Arc::clone(&self.connector);
        let doh = Arc::clone(&self.doh);
        let in_flight = Arc::clone(&self.hedged_primary_check_in_flight);
        let chromium_major = self.chromium_major;
        let host = host.to_string();
        let ech_list = ech_list.to_vec();
        tokio::spawn(async move {
            let res = handshake_tls_ech(
                &connector,
                chromium_major,
                &host,
                Some(primary_v4),
                primary_dial,
                &ech_list,
                tls_handshake_timeout,
                false,
            )
            .await;
            // ECH_REJECTED proves the edge answers; config staleness is fixed via retry_configs.
            let primary_failed =
                matches!(res, Err(ref e) if !matches!(e, SingleHandshakeError::EchRejected { .. }));
            if primary_failed && net_bind::network_gen() == lookup_gen {
                doh.promote_sticky_ip(primary_v4, backup_v4).await;
            }
            in_flight.store(false, Ordering::Release);
        });
    }

    async fn establish_tls_ech_with_hedge(
        &self,
        host: &str,
        hedge_delay: Duration,
    ) -> Result<EstablishedTls, String> {
        let lookup_gen = net_bind::network_gen();
        let (mut os_fallback_addrs, mut target_addr, mut ech_list) =
            if let Some(ref ov) = self.test_override {
                (Vec::new(), ov.addr, ov.ech_config_list.clone())
            } else {
                let resolved = self.doh.get_ech_and_sticky_ip().await;
                // A route change invalidates the lookup. It is not a DoH outage
                // and must not initiate ordinary TLS fallback on the new route.
                if net_bind::network_gen() != lookup_gen {
                    return Err("network changed during ECH lookup".into());
                }
                match resolved {
                    Ok((list, sticky)) => (
                        Vec::new(),
                        SocketAddr::new(IpAddr::V4(sticky), 443),
                        list,
                    ),
                    Err(doh_err) => {
                        if net_bind::bypass_vpn() {
                            return Err(format!(
                                "DoH unavailable under bypass_vpn for {host} (OS DNS fallback disabled): {doh_err}"
                            ));
                        }
                        // Fall back to standard OS DNS + TLS 1.3 only when bypass_vpn is off,
                        // filtering out Clash/Sing-box 198.18.0.0/15 FakeIPs.
                        let resolved: Vec<SocketAddr> = tokio::net::lookup_host((host, 443))
                            .await
                            .map_err(|e| format!("DoH unavailable and OS DNS failed for {host}: {e}"))?
                            .filter(|addr| match addr.ip() {
                                IpAddr::V4(v4) => {
                                    v4.is_loopback() || crate::doh::is_valid_public_ipv4(v4)
                                }
                                IpAddr::V6(v6) => !v6.is_unspecified(),
                            })
                            .collect();
                        let first = resolved
                            .first()
                            .copied()
                            .ok_or_else(|| format!("OS DNS yielded no clean public addresses for {host}"))?;
                        (resolved.into_iter().skip(1).collect(), first, Vec::new())
                    }
                }
            };

        let tls_handshake_timeout = {
            #[cfg(test)]
            {
                self.test_tls_timeout.unwrap_or(UPSTREAM_TLS_HANDSHAKE_TIMEOUT)
            }
            #[cfg(not(test))]
            {
                UPSTREAM_TLS_HANDSHAKE_TIMEOUT
            }
        };

        for attempt in 0..2 {
            if net_bind::network_gen() != lookup_gen {
                return Err("network changed before TLS handshake".into());
            }
            let dial_addr = self.map_dial_addr(target_addr);
            let hedged_backup_ip = if attempt == 0
                && self.test_override.is_none()
                && tls_handshake_timeout >= Duration::from_millis(2000)
            {
                if let IpAddr::V4(primary_v4) = target_addr.ip() {
                    self.doh.peek_alternate_sticky_ip(primary_v4).await
                } else {
                    None
                }
            } else {
                None
            };

            let outcome = if let Some(backup_v4) = hedged_backup_ip {
                let primary_v4 = match target_addr.ip() {
                    IpAddr::V4(v4) => v4,
                    IpAddr::V6(_) => backup_v4,
                };
                let backup_dial = self.map_dial_addr(SocketAddr::new(IpAddr::V4(backup_v4), 443));
                let ech_ref = ech_list.as_slice();
                let mut primary_fut = Box::pin(self.connect_single_tls_ech(
                    host,
                    Some(primary_v4),
                    dial_addr,
                    ech_ref,
                    tls_handshake_timeout,
                ));
                tokio::select! {
                    primary_res = &mut primary_fut => primary_res,
                    _ = tokio::time::sleep(hedge_delay) => {
                        // Primary stalled past hedge delay: race ongoing primary against backup Anycast IP
                        let mut backup_fut = Box::pin(self.connect_single_tls_ech(
                            host,
                            Some(backup_v4),
                            backup_dial,
                            ech_ref,
                            tls_handshake_timeout,
                        ));
                        tokio::select! {
                            primary_res = &mut primary_fut => match primary_res {
                                Ok(conn) => Ok(conn),
                                // The primary actually failed (error/timeout): the backup earns sticky.
                                Err(primary_err) => match backup_fut.await {
                                    Ok(conn) => {
                                        self.doh.promote_sticky_ip(primary_v4, backup_v4).await;
                                        Ok(conn)
                                    }
                                    Err(_) => Err(primary_err),
                                },
                            },
                            backup_res = &mut backup_fut => match backup_res {
                                Ok(conn) => {
                                    // The backup was merely faster; the primary has not failed. Serve
                                    // this connection from the backup but keep the sticky IP, and let
                                    // an independent check decide whether the primary is really bad.
                                    self.spawn_hedged_primary_check(
                                        host,
                                        primary_v4,
                                        dial_addr,
                                        &ech_list,
                                        tls_handshake_timeout,
                                        backup_v4,
                                        lookup_gen,
                                    );
                                    Ok(conn)
                                }
                                Err(_) => primary_fut.await,
                            },
                        }
                    }
                }
            } else {
                let edge_ip = match target_addr.ip() {
                    IpAddr::V4(v4) => Some(v4),
                    IpAddr::V6(_) => None,
                };
                self.connect_single_tls_ech(host, edge_ip, dial_addr, &ech_list, tls_handshake_timeout)
                    .await
            };

            if net_bind::network_gen() != lookup_gen {
                return Err("network changed during TLS handshake".into());
            }
            match outcome {
                Ok(conn) => return Ok(conn),
                Err(SingleHandshakeError::EchRejected { retry_configs }) if attempt == 0 => {
                    if self.test_override.is_none() {
                        self.doh
                            .update_ech_retry_configs(retry_configs.clone())
                            .await;
                    }
                    ech_list = retry_configs;
                    continue;
                }
                Err(err) => {
                    if self.test_override.is_none() {
                        if attempt == 0 && !os_fallback_addrs.is_empty() {
                            target_addr = os_fallback_addrs.remove(0);
                            continue;
                        }
                        if let IpAddr::V4(old_v4) = target_addr.ip() {
                            // Always mark & rotate away from the failed IP even on the final attempt
                            // so sticky_ip never stays pinned to a bad CF edge returning TLS RST (os error 104).
                            if let Some(next_ip) = self.doh.rotate_sticky_ip(old_v4).await {
                                if attempt == 0 {
                                    target_addr = SocketAddr::new(IpAddr::V4(next_ip), 443);
                                    continue;
                                }
                            }
                        }
                    }
                    return Err(match err {
                        SingleHandshakeError::Tcp(e) => {
                            format!("upstream tcp connect {target_addr}: {e}")
                        }
                        SingleHandshakeError::EchRejected { .. } => {
                            format!("upstream boringssl ECH rejected for {host}")
                        }
                        SingleHandshakeError::Tls(e) => {
                            format!("upstream boringssl connect {host}: {e}")
                        }
                        SingleHandshakeError::TlsTimeout => {
                            format!("upstream tls handshake timeout for {host}")
                        }
                    });
                }
            }
        }

        Err(format!("upstream ECH connect exhausted retries for {host}"))
    }
}

/// One TCP + BoringSSL TLS 1.3 (+ECH) handshake to `dial_addr`. `record_stats` is false for
/// background edge-health verifications so they do not skew the ECH handshake counters.
#[allow(clippy::too_many_arguments)]
async fn handshake_tls_ech(
    connector: &SslConnector,
    #[cfg_attr(any(target_os = "macos", target_os = "linux"), allow(unused_variables))]
    chromium_major: u32,
    host: &str,
    edge_ip: Option<Ipv4Addr>,
    dial_addr: SocketAddr,
    ech_list: &[u8],
    tls_handshake_timeout: Duration,
    record_stats: bool,
) -> Result<EstablishedTls, SingleHandshakeError> {
    let net_gen = net_bind::network_gen();
    let (tcp, _bound) = net_bind::connect_tcp(dial_addr, UPSTREAM_TCP_CONNECT_TIMEOUT)
        .await
        .map_err(|e| SingleHandshakeError::Tcp(e.to_string()))?;

    let mut cfg = connector
        .configure()
        .map_err(|e| SingleHandshakeError::Tls(format!("connector configure: {e}")))?;
    #[cfg(not(any(target_os = "macos", target_os = "linux")))]
    {
        let _ = cfg.add_application_settings(b"h2");
        cfg.set_alps_use_new_codepoint(chromium_alps_use_new_codepoint(chromium_major));
    }
    if !ech_list.is_empty() {
        cfg.set_ech_config_list(ech_list)
            .map_err(|e| SingleHandshakeError::Tls(format!("set_ech_config_list: {e}")))?;
    } else {
        cfg.set_enable_ech_grease(true);
    }

    let ssl = cfg
        .into_ssl(host)
        .map_err(|e| SingleHandshakeError::Tls(format!("into_ssl({host}): {e}")))?;
    let mut tls = SslStream::new(ssl, tcp)
        .map_err(|e| SingleHandshakeError::Tls(format!("ssl stream: {e}")))?;

    match timeout(tls_handshake_timeout, Pin::new(&mut tls).connect()).await {
        Ok(Ok(())) => {
            if record_stats {
                let accepted = tls.ssl().ech_accepted();
                LAST_ECH_ACCEPTED.store(accepted, Ordering::Relaxed);
                if accepted {
                    ECH_HANDSHAKE_COUNT.fetch_add(1, Ordering::Relaxed);
                }
            }
            Ok(EstablishedTls {
                tls,
                network_gen: net_gen,
                edge_ip,
            })
        }
        Ok(Err(err)) => {
            // CRITICAL: BoringSSL asserts / returns a 5-byte syntax-error placeholder if
            // `SSL_get0_ech_retry_configs` is called for anything other than `SSL_R_ECH_REJECTED`.
            if is_ech_rejected_error(&err) && tls.ssl().get_ech_name_override().is_some() {
                if let Some(retry) = tls.ssl().get_ech_retry_configs() {
                    if is_valid_ech_config_list(retry) {
                        return Err(SingleHandshakeError::EchRejected {
                            retry_configs: retry.to_vec(),
                        });
                    }
                }
            }
            Err(SingleHandshakeError::Tls(err.to_string()))
        }
        Err(_) => Err(SingleHandshakeError::TlsTimeout),
    }
}

enum SingleHandshakeError {
    Tcp(String),
    EchRejected { retry_configs: Vec<u8> },
    Tls(String),
    TlsTimeout,
}

struct EstablishedTls {
    tls: SslStream<tokio::net::TcpStream>,
    network_gen: u64,
    /// Logical (pre test-mapping) IPv4 edge this connection reached, for EchDirect pooling.
    edge_ip: Option<Ipv4Addr>,
}

static CHROMIUM_MAJOR_VERSION: AtomicU32 = AtomicU32::new(0);

pub fn set_chromium_major_version(major: u32) {
    CHROMIUM_MAJOR_VERSION.store(major, Ordering::Release);
}

pub fn chromium_major_version() -> u32 {
    CHROMIUM_MAJOR_VERSION.load(Ordering::Acquire)
}

/// Selects `(permute_extensions, curves_list)` matching the host Chromium WebView major version.
/// `0` means unspecified (modern default). Chrome enabled TLS extension permutation in M110 and
/// shipped final `X25519MLKEM768` (`0x11EC`) in M131; older WebViews (e.g. Chrome 116) must use
/// classic curves so JA4 matches the reported `Chrome/<major>` UA and native Turnstile TLS.
pub fn chromium_tls_profile(major: u32) -> (bool, &'static str) {
    let permute = major == 0 || major >= 110;
    let curves = if major == 0 || major >= 131 {
        "X25519MLKEM768:X25519:P-256:P-384"
    } else {
        "X25519:P-256:P-384"
    };
    (permute, curves)
}

/// Whether the emulated Chromium sends ALPS with the new codepoint (`17613`) instead of the
/// legacy one (`17513`). Chromium flipped the default in M134 (commit `90243a74`, "Enable Alps new
/// codepoint as default"); a WebView 110–133 that advertised the new codepoint would produce a JA4
/// that matches no real Chrome of the version its UA reports. `0` = unknown, treated as modern.
pub fn chromium_alps_use_new_codepoint(major: u32) -> bool {
    major == 0 || major >= 134
}

fn build_chromium_connector_builder_for_major(
    extra_ca: Option<&X509>,
    #[cfg_attr(any(target_os = "macos", target_os = "linux"), allow(unused_variables))]
    chromium_major: u32,
) -> Result<SslConnectorBuilder, String> {
    let mut builder = SslConnector::builder(SslMethod::tls_client())
        .map_err(|e| format!("ssl connector builder: {e}"))?;
    builder.set_verify(SslVerifyMode::PEER);

    let mut store = X509StoreBuilder::new().map_err(|e| format!("x509 store: {e}"))?;
    if let Some(ca) = extra_ca {
        let _ = store.add_cert(ca.clone());
    } else {
        for der in webpki_root_certs::TLS_SERVER_ROOT_CERTS {
            if let Ok(cert) = X509::from_der(der) {
                let _ = store.add_cert(cert);
            }
        }
    }
    builder
        .set_verify_cert_store(store.build())
        .map_err(|e| format!("set_verify_cert_store: {e}"))?;

    builder.set_grease_enabled(true);
    builder.enable_ocsp_stapling();
    builder.enable_signed_cert_timestamps();
    let _ = builder.set_min_proto_version(Some(SslVersion::TLS1_2));
    let _ = builder.set_max_proto_version(Some(SslVersion::TLS1_3));

    #[cfg(any(target_os = "macos", target_os = "linux"))]
    {
        // WebKit (macOS WKWebView / Linux WebKit2GTK) TLS profile: fixed extension order (no permutation), P-521 included, 17+ Safari/WebKit ciphers.
        builder.set_permute_extensions(false);
        if builder
            .set_curves_list("X25519MLKEM768:X25519:P-256:P-384:P-521")
            .is_err()
        {
            let _ = builder.set_curves_list("X25519:P-256:P-384:P-521");
        }
        let _ = builder.set_cipher_list(
            "TLS_AES_128_GCM_SHA256:TLS_AES_256_GCM_SHA384:TLS_CHACHA20_POLY1305_SHA256:\
             ECDHE-ECDSA-AES256-GCM-SHA384:ECDHE-ECDSA-AES128-GCM-SHA256:ECDHE-ECDSA-CHACHA20-POLY1305:\
             ECDHE-RSA-AES256-GCM-SHA384:ECDHE-RSA-AES128-GCM-SHA256:ECDHE-RSA-CHACHA20-POLY1305:\
             ECDHE-ECDSA-AES256-SHA:ECDHE-ECDSA-AES128-SHA:ECDHE-RSA-AES256-SHA:ECDHE-RSA-AES128-SHA:\
             AES256-GCM-SHA384:AES128-GCM-SHA256:AES256-SHA:AES128-SHA",
        );
        let _ = builder.set_sigalgs_list(
            "ecdsa_secp256r1_sha256:rsa_pss_rsae_sha256:rsa_pkcs1_sha256:\
             ecdsa_secp384r1_sha384:ecdsa_secp521r1_sha512:\
             rsa_pss_rsae_sha384:rsa_pss_rsae_sha512:rsa_pkcs1_sha384:rsa_pkcs1_sha512",
        );
    }

    #[cfg(not(any(target_os = "macos", target_os = "linux")))]
    {
        // Chromium (Android System WebView / Windows WebView2) TLS profile:
        // adapt extension permutation & post-quantum curves to the reported Chromium major version.
        let (permute, curves) = chromium_tls_profile(chromium_major);
        builder.set_permute_extensions(permute);
        if builder.set_curves_list(curves).is_err() {
            let _ = builder.set_curves_list("X25519:P-256:P-384");
        }
        let _ = builder.set_cipher_list(
            "TLS_AES_128_GCM_SHA256:TLS_AES_256_GCM_SHA384:TLS_CHACHA20_POLY1305_SHA256:\
             ECDHE-ECDSA-AES128-GCM-SHA256:ECDHE-RSA-AES128-GCM-SHA256:\
             ECDHE-ECDSA-AES256-GCM-SHA384:ECDHE-RSA-AES256-GCM-SHA384:\
             ECDHE-ECDSA-CHACHA20-POLY1305:ECDHE-RSA-CHACHA20-POLY1305:\
             ECDHE-RSA-AES128-SHA:ECDHE-RSA-AES256-SHA:\
             AES128-GCM-SHA256:AES256-GCM-SHA384:AES128-SHA:AES256-SHA",
        );
        let _ = builder.set_sigalgs_list(
            "ecdsa_secp256r1_sha256:rsa_pss_rsae_sha256:rsa_pkcs1_sha256:\
             ecdsa_secp384r1_sha384:rsa_pss_rsae_sha384:rsa_pkcs1_sha384:\
             rsa_pss_rsae_sha512:rsa_pkcs1_sha512",
        );
        let _ = builder.add_certificate_compression_algorithm(BrotliCertDecompressor);
    }

    let _ = builder.set_alpn_protos(b"\x02h2\x08http/1.1");

    Ok(builder)
}

fn strip_default_https_port(host: &str) -> &str {
    host.strip_suffix(":443").unwrap_or(host)
}

fn strip_hop_by_hop_headers(headers: &mut http::HeaderMap, preserve_te_trailers: bool) {
    headers.remove("proxy-connection");
    headers.remove("proxy-authenticate");
    headers.remove("proxy-authorization");
    headers.remove(http::header::CONNECTION);
    headers.remove("keep-alive");
    headers.remove(http::header::UPGRADE);
    headers.remove(http::header::TRANSFER_ENCODING);
    if preserve_te_trailers {
        let keep_trailers = headers
            .get(http::header::TE)
            .and_then(|v| v.to_str().ok())
            .map(|v| {
                v.split(',')
                    .any(|token| token.trim().eq_ignore_ascii_case("trailers"))
            })
            .unwrap_or(false);
        headers.remove(http::header::TE);
        if keep_trailers {
            headers.insert(
                http::header::TE,
                http::HeaderValue::from_static("trailers"),
            );
        }
    } else {
        headers.remove(http::header::TE);
    }
}

fn normalize_for_h2(host: &str, req: &mut Request<BoxReqBody>) {
    let pq = req
        .uri()
        .path_and_query()
        .map(|v| v.as_str().to_string())
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| "/".to_string());
    let pq = if pq.starts_with('/') { pq } else { format!("/{pq}") };
    let authority = strip_default_https_port(host);
    let full = format!("https://{authority}{pq}");
    if let Ok(full_uri) = full.parse::<hyper::Uri>() {
        *req.uri_mut() = full_uri;
    }
    *req.version_mut() = http::Version::HTTP_2;
    let headers = req.headers_mut();
    strip_hop_by_hop_headers(headers, true);
    // HTTP/2 carries authority in :authority; keeping Host with differing or duplicate authority triggers PROTOCOL_ERROR.
    headers.remove(http::header::HOST);
}

fn normalize_for_h1(host: &str, req: &mut Request<BoxReqBody>) {
    let pq = req
        .uri()
        .path_and_query()
        .map(|v| v.as_str().to_string())
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| "/".to_string());
    if let Ok(origin_uri) = pq.parse::<hyper::Uri>() {
        *req.uri_mut() = origin_uri;
    }
    *req.version_mut() = http::Version::HTTP_11;
    let headers = req.headers_mut();
    strip_hop_by_hop_headers(headers, false);
    if let Ok(host_val) = http::HeaderValue::from_str(strip_default_https_port(host)) {
        headers.insert(http::header::HOST, host_val);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn chromium_tls_profile_adapts_legacy_webview_versions() {
        assert_eq!(chromium_tls_profile(0), (true, "X25519MLKEM768:X25519:P-256:P-384"));
        assert_eq!(chromium_tls_profile(159), (true, "X25519MLKEM768:X25519:P-256:P-384"));
        assert_eq!(chromium_tls_profile(131), (true, "X25519MLKEM768:X25519:P-256:P-384"));
        assert_eq!(chromium_tls_profile(124), (true, "X25519:P-256:P-384"));
        assert_eq!(chromium_tls_profile(116), (true, "X25519:P-256:P-384"));
        assert_eq!(chromium_tls_profile(103), (false, "X25519:P-256:P-384"));

        assert!(chromium_alps_use_new_codepoint(0));
        assert!(chromium_alps_use_new_codepoint(134));
        assert!(chromium_alps_use_new_codepoint(159));
        assert!(!chromium_alps_use_new_codepoint(133));
        assert!(!chromium_alps_use_new_codepoint(124));
        assert!(!chromium_alps_use_new_codepoint(110));

        for major in [0u32, 159, 131, 124, 116, 103] {
            let builder = build_chromium_connector_builder_for_major(None, major);
            assert!(builder.is_ok(), "connector builder failed for major={major}");
        }
    }
}
