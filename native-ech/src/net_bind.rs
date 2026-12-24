use std::io;
use std::net::SocketAddr;
use std::sync::atomic::{AtomicBool, AtomicI32, AtomicU64, Ordering};
use std::time::Duration;

use tokio::net::{TcpSocket, TcpStream};
use tokio::time::timeout;

#[cfg(target_os = "android")]
use std::os::unix::io::AsRawFd;
#[cfg(target_os = "macos")]
use std::os::unix::io::AsRawFd;
#[cfg(target_os = "windows")]
use std::os::windows::io::AsRawSocket;

#[cfg(target_os = "android")]
#[link(name = "android")]
extern "C" {
    fn android_setsocknetwork(
        network: u64,
        fd: std::os::raw::c_int,
    ) -> std::os::raw::c_int;
}

#[cfg(target_os = "macos")]
extern "C" {
    fn setsockopt(
        socket: std::os::raw::c_int,
        level: std::os::raw::c_int,
        option_name: std::os::raw::c_int,
        option_value: *const std::ffi::c_void,
        option_len: u32,
    ) -> std::os::raw::c_int;
}

#[cfg(target_os = "macos")]
const MACOS_IPPROTO_IP: std::os::raw::c_int = 0;
#[cfg(target_os = "macos")]
const MACOS_IP_BOUND_IF: std::os::raw::c_int = 25;
#[cfg(target_os = "macos")]
const MACOS_IPPROTO_IPV6: std::os::raw::c_int = 41;
#[cfg(target_os = "macos")]
const MACOS_IPV6_BOUND_IF: std::os::raw::c_int = 125;

#[cfg(target_os = "windows")]
#[link(name = "ws2_32")]
extern "system" {
    fn setsockopt(
        s: usize,
        level: i32,
        optname: i32,
        optval: *const u8,
        optlen: i32,
    ) -> i32;
    fn WSAGetLastError() -> i32;
}

#[cfg(target_os = "windows")]
const WIN_IPPROTO_IP: i32 = 0;
#[cfg(target_os = "windows")]
const WIN_IP_UNICAST_IF: i32 = 31;
#[cfg(target_os = "windows")]
const WIN_IPPROTO_IPV6: i32 = 41;
#[cfg(target_os = "windows")]
const WIN_IPV6_UNICAST_IF: i32 = 31;

static PHYSICAL_NET_HANDLE: AtomicU64 = AtomicU64::new(0);
static BYPASS_VPN: AtomicBool = AtomicBool::new(false);
static NETWORK_GEN: AtomicU64 = AtomicU64::new(1);
static LAST_BOUND_PHYSICAL: AtomicBool = AtomicBool::new(false);
static LAST_BIND_ERRNO: AtomicI32 = AtomicI32::new(0);

#[cfg(test)]
static TEST_FORCE_BIND_ERRNO: AtomicI32 = AtomicI32::new(0);
#[cfg(test)]
static TEST_UNBOUND_CONNECT_COUNT: AtomicU64 = AtomicU64::new(0);

#[cfg(test)]
pub fn set_test_force_bind_errno(errno: i32) {
    TEST_FORCE_BIND_ERRNO.store(errno, Ordering::SeqCst);
}

#[cfg(test)]
pub fn reset_test_unbound_connect_count() {
    TEST_UNBOUND_CONNECT_COUNT.store(0, Ordering::SeqCst);
}

#[cfg(test)]
pub fn test_unbound_connect_count() -> u64 {
    TEST_UNBOUND_CONNECT_COUNT.load(Ordering::SeqCst)
}

pub fn physical_handle() -> u64 {
    PHYSICAL_NET_HANDLE.load(Ordering::Acquire)
}

pub fn bypass_vpn() -> bool {
    BYPASS_VPN.load(Ordering::Acquire)
}

pub fn network_gen() -> u64 {
    NETWORK_GEN.load(Ordering::Acquire)
}

pub fn last_bound_physical() -> bool {
    LAST_BOUND_PHYSICAL.load(Ordering::Relaxed)
}

pub fn last_bind_errno() -> i32 {
    LAST_BIND_ERRNO.load(Ordering::Relaxed)
}

/// Probes whether the OS permits this process to bind outbound sockets directly
/// to `net_handle` (Android `net_handle_t` via `android_setsocknetwork`, macOS
/// `if_index` via `IP_BOUND_IF`, Windows `if_index` via `IP_UNICAST_IF`).
/// Fails closed without network I/O when binding is denied (e.g. Android VPN
/// lockdown `EPERM` or unprivileged Linux without `CAP_NET_RAW`).
pub fn can_bind_network(net_handle: u64) -> bool {
    if net_handle == 0 {
        LAST_BIND_ERRNO.store(0, Ordering::Relaxed);
        return false;
    }
    #[cfg(target_os = "android")]
    {
        let Ok(sock) = socket2::Socket::new(
            socket2::Domain::IPV4,
            socket2::Type::STREAM,
            Some(socket2::Protocol::TCP),
        ) else {
            return false;
        };
        let rc = unsafe { android_setsocknetwork(net_handle, sock.as_raw_fd()) };
        if rc == 0 {
            LAST_BIND_ERRNO.store(0, Ordering::Relaxed);
            true
        } else {
            let err = io::Error::last_os_error().raw_os_error().unwrap_or(-1);
            LAST_BIND_ERRNO.store(err, Ordering::Relaxed);
            false
        }
    }
    #[cfg(target_os = "macos")]
    {
        let Ok(if_idx) = u32::try_from(net_handle) else {
            LAST_BIND_ERRNO.store(22, Ordering::Relaxed);
            return false;
        };
        let Ok(sock) = socket2::Socket::new(
            socket2::Domain::IPV4,
            socket2::Type::STREAM,
            Some(socket2::Protocol::TCP),
        ) else {
            return false;
        };
        let rc = unsafe {
            setsockopt(
                sock.as_raw_fd(),
                MACOS_IPPROTO_IP,
                MACOS_IP_BOUND_IF,
                (&if_idx as *const u32).cast::<std::ffi::c_void>(),
                std::mem::size_of::<u32>() as u32,
            )
        };
        if rc == 0 {
            LAST_BIND_ERRNO.store(0, Ordering::Relaxed);
            true
        } else {
            let err = io::Error::last_os_error().raw_os_error().unwrap_or(-1);
            LAST_BIND_ERRNO.store(err, Ordering::Relaxed);
            false
        }
    }
    #[cfg(target_os = "windows")]
    {
        let Ok(if_idx) = u32::try_from(net_handle) else {
            LAST_BIND_ERRNO.store(10022, Ordering::Relaxed);
            return false;
        };
        let Ok(sock) = socket2::Socket::new(
            socket2::Domain::IPV4,
            socket2::Type::STREAM,
            Some(socket2::Protocol::TCP),
        ) else {
            return false;
        };
        // WinSock IP_UNICAST_IF (IPv4) requires network byte order (`to_be()`).
        let idx_be = if_idx.to_be();
        let rc = unsafe {
            setsockopt(
                sock.as_raw_socket() as usize,
                WIN_IPPROTO_IP,
                WIN_IP_UNICAST_IF,
                (&idx_be as *const u32).cast::<u8>(),
                std::mem::size_of::<u32>() as i32,
            )
        };
        if rc == 0 {
            LAST_BIND_ERRNO.store(0, Ordering::Relaxed);
            true
        } else {
            let err = unsafe { WSAGetLastError() };
            LAST_BIND_ERRNO.store(if err != 0 { err } else { -1 }, Ordering::Relaxed);
            false
        }
    }
    #[cfg(target_os = "linux")]
    {
        let _ = net_handle;
        // Unprivileged desktop Linux lacks CAP_NET_RAW for SO_BINDTODEVICE; fail closed
        // so ForceDirect yields cleanly rather than leaking unbound sockets into TUN.
        LAST_BIND_ERRNO.store(1, Ordering::Relaxed);
        false
    }
    #[cfg(not(any(
        target_os = "android",
        target_os = "macos",
        target_os = "windows",
        target_os = "linux"
    )))]
    {
        let _ = net_handle;
        LAST_BIND_ERRNO.store(0, Ordering::Relaxed);
        false
    }
}

/// Updates the physical Android network handle and VPN bypass flag, unconditionally bumping
/// `NETWORK_GEN` so topology switches (including VPN on/off) flush pooled H2 connections and DNS caches.
pub fn update_network(net_handle: u64, bypass: bool) -> bool {
    let prev_handle = PHYSICAL_NET_HANDLE.swap(net_handle, Ordering::AcqRel);
    let prev_bypass = BYPASS_VPN.swap(bypass, Ordering::AcqRel);
    NETWORK_GEN.fetch_add(1, Ordering::AcqRel);
    if !bypass || net_handle == 0 {
        LAST_BOUND_PHYSICAL.store(false, Ordering::Relaxed);
    }
    let _ = (prev_handle, prev_bypass);
    true
}

/// Opens a TCP connection to `addr`. When Android VPN bypass is enabled,
/// non-loopback sockets MUST bind to the physical non-VPN `net_handle_t` via
/// `android_setsocknetwork` and NEVER silently fall back to the default `tun0` VPN
/// route on failure (preventing cross-NIC exit IP split between `linux.do` and Turnstile).
pub async fn connect_tcp(addr: SocketAddr, timeout_dur: Duration) -> io::Result<(TcpStream, bool)> {
    if !addr.ip().is_loopback() && bypass_vpn() {
        let handle = physical_handle();
        if handle == 0 {
            LAST_BOUND_PHYSICAL.store(false, Ordering::Relaxed);
            return Err(io::Error::new(
                io::ErrorKind::AddrNotAvailable,
                "physical network handle unavailable while bypass_vpn is enabled",
            ));
        }
        return match connect_with_handle(addr, timeout_dur, Some(handle)).await {
            Ok((stream, bound)) => {
                LAST_BOUND_PHYSICAL.store(bound, Ordering::Relaxed);
                Ok((stream, bound))
            }
            Err(bound_err) => {
                LAST_BOUND_PHYSICAL.store(false, Ordering::Relaxed);
                Err(bound_err)
            }
        };
    }

    let (stream, _) = connect_with_handle(addr, timeout_dur, None).await?;
    if !addr.ip().is_loopback() {
        LAST_BOUND_PHYSICAL.store(false, Ordering::Relaxed);
    }
    Ok((stream, false))
}

async fn connect_with_handle(
    addr: SocketAddr,
    timeout_dur: Duration,
    #[allow(unused_variables)] net_handle: Option<u64>,
) -> io::Result<(TcpStream, bool)> {
    #[cfg(test)]
    if !addr.ip().is_loopback() {
        if net_handle.is_some() {
            let forced_errno = TEST_FORCE_BIND_ERRNO.load(Ordering::SeqCst);
            if forced_errno != 0 {
                LAST_BIND_ERRNO.store(forced_errno, Ordering::Relaxed);
                return Err(io::Error::from_raw_os_error(forced_errno));
            }
        } else {
            TEST_UNBOUND_CONNECT_COUNT.fetch_add(1, Ordering::SeqCst);
        }
    }

    let sock = if addr.is_ipv4() {
        TcpSocket::new_v4()?
    } else {
        TcpSocket::new_v6()?
    };
    let _ = sock.set_nodelay(true);

    #[cfg_attr(
        not(any(target_os = "android", target_os = "macos", target_os = "windows")),
        allow(unused_mut)
    )]
    let mut bound = false;
    #[cfg(target_os = "android")]
    if let Some(handle) = net_handle {
        let rc = unsafe { android_setsocknetwork(handle, sock.as_raw_fd()) };
        if rc == 0 {
            LAST_BIND_ERRNO.store(0, Ordering::Relaxed);
            bound = true;
        } else {
            let os_err = io::Error::last_os_error();
            LAST_BIND_ERRNO.store(os_err.raw_os_error().unwrap_or(-1), Ordering::Relaxed);
            return Err(os_err);
        }
    }
    #[cfg(target_os = "macos")]
    if let Some(handle) = net_handle {
        let if_idx = u32::try_from(handle).map_err(|_| {
            LAST_BIND_ERRNO.store(22, Ordering::Relaxed);
            io::Error::new(io::ErrorKind::InvalidInput, "invalid macOS interface index")
        })?;
        let (level, opt) = if addr.is_ipv4() {
            (MACOS_IPPROTO_IP, MACOS_IP_BOUND_IF)
        } else {
            (MACOS_IPPROTO_IPV6, MACOS_IPV6_BOUND_IF)
        };
        let rc = unsafe {
            setsockopt(
                sock.as_raw_fd(),
                level,
                opt,
                (&if_idx as *const u32).cast::<std::ffi::c_void>(),
                std::mem::size_of::<u32>() as u32,
            )
        };
        if rc == 0 {
            LAST_BIND_ERRNO.store(0, Ordering::Relaxed);
            bound = true;
        } else {
            let os_err = io::Error::last_os_error();
            LAST_BIND_ERRNO.store(os_err.raw_os_error().unwrap_or(-1), Ordering::Relaxed);
            return Err(os_err);
        }
    }
    #[cfg(target_os = "windows")]
    if let Some(handle) = net_handle {
        let if_idx = u32::try_from(handle).map_err(|_| {
            LAST_BIND_ERRNO.store(10022, Ordering::Relaxed);
            io::Error::new(io::ErrorKind::InvalidInput, "invalid Windows interface index")
        })?;
        // IP_UNICAST_IF (IPv4) takes network byte order; IPV6_UNICAST_IF takes host byte order.
        let (level, opt, val) = if addr.is_ipv4() {
            (WIN_IPPROTO_IP, WIN_IP_UNICAST_IF, if_idx.to_be())
        } else {
            (WIN_IPPROTO_IPV6, WIN_IPV6_UNICAST_IF, if_idx)
        };
        let rc = unsafe {
            setsockopt(
                sock.as_raw_socket() as usize,
                level,
                opt,
                (&val as *const u32).cast::<u8>(),
                std::mem::size_of::<u32>() as i32,
            )
        };
        if rc == 0 {
            LAST_BIND_ERRNO.store(0, Ordering::Relaxed);
            bound = true;
        } else {
            let err = unsafe { WSAGetLastError() };
            let code = if err != 0 { err } else { -1 };
            LAST_BIND_ERRNO.store(code, Ordering::Relaxed);
            return Err(io::Error::from_raw_os_error(code));
        }
    }
    #[cfg(target_os = "linux")]
    if net_handle.is_some() {
        LAST_BIND_ERRNO.store(1, Ordering::Relaxed);
        return Err(io::Error::from_raw_os_error(1));
    }

    let stream = timeout(timeout_dur, sock.connect(addr))
        .await
        .map_err(|_| io::Error::new(io::ErrorKind::TimedOut, "tcp connect timeout"))??;
    let _ = stream.set_nodelay(true);
    let keepalive = socket2::TcpKeepalive::new()
        .with_time(Duration::from_secs(30))
        .with_interval(Duration::from_secs(10));
    let _ = socket2::SockRef::from(&stream).set_tcp_keepalive(&keepalive);
    Ok((stream, bound))
}

#[cfg(test)]
mod tests {
    use super::*;
    use tokio::net::TcpListener;

    #[tokio::test]
    async fn loopback_connect_does_not_clobber_last_bound_physical() {
        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr = listener.local_addr().unwrap();
        let _accept = tokio::spawn(async move {
            let _ = listener.accept().await;
        });

        let prev_bypass = BYPASS_VPN.swap(false, Ordering::SeqCst);
        LAST_BOUND_PHYSICAL.store(true, Ordering::Relaxed);
        let res = connect_tcp(addr, Duration::from_secs(1)).await;
        let after = last_bound_physical();
        BYPASS_VPN.store(prev_bypass, Ordering::SeqCst);

        assert!(res.is_ok());
        assert!(after, "loopback connect must not clear LAST_BOUND_PHYSICAL");
    }
}
