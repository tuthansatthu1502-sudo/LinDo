//! Android diagnostics for responses already handled by the local TLS gateway.
//! No interception on additional routes, no header mutation or exposure to page JS.
use http::{header, HeaderMap, Request};
use parking_lot::Mutex;
use std::{
    collections::VecDeque,
    time::{SystemTime, UNIX_EPOCH},
};

struct Evidence {
    ray: String,
    changed: bool,
    line: String,
}
static RECENT: Mutex<VecDeque<Evidence>> = Mutex::new(VecDeque::new());

pub(crate) struct Sent {
    path: &'static str,
    t_count: usize,
    has_rt: bool,
    logged_in: bool,
}

pub(crate) fn sent<B>(host: &str, req: &Request<B>) -> Option<Sent> {
    if !host.eq_ignore_ascii_case("linux.do") {
        return None;
    }
    let path = match req.uri().path() {
        "/" => "home",
        "/session/current.json" => "session",
        "/session/csrf.json" => "csrf",
        "/site.json" => "site",
        "/latest.json" => "latest",
        "/notifications.json" => "notifications",
        "/topics/timings" => "timings",
        s if s.starts_with("/t/") => "topic",
        s if s.starts_with("/chat/") => "chat",
        s if s.starts_with("/session/") || s.starts_with("/login") => "login",
        _ => "other",
    };
    let mut sent = Sent {
        path,
        t_count: 0,
        has_rt: false,
        logged_in: req.headers().contains_key("discourse-logged-in"),
    };
    for field in req.headers().get_all(header::COOKIE) {
        for part in field.as_bytes().split(|c| *c == b';') {
            let Some((name, value)) = std::str::from_utf8(part)
                .ok()
                .and_then(|p| p.trim().split_once('='))
            else {
                continue;
            };
            if value.is_empty() {
                continue;
            }
            match name {
                "_t" => sent.t_count += 1,
                "_rt" => sent.has_rt = true,
                _ => {}
            }
        }
    }
    Some(sent)
}

// Max-Age takes precedence over Expires. A blank value alone is not proof of expiry.
fn action(raw: &str, now: SystemTime) -> Option<(&str, &'static str)> {
    let mut parts = raw.split(';');
    let (name, value) = parts.next()?.trim().split_once('=')?;
    let name = name.trim();
    if !matches!(name, "_t" | "_rt" | "_forum_session" | "cf_clearance") {
        return None;
    }
    let (mut age, mut expiry) = (None, None);
    for part in parts {
        let Some((field, v)) = part.trim().split_once('=') else {
            continue;
        };
        if field.eq_ignore_ascii_case("max-age") {
            age = v.trim().parse::<i64>().ok();
        } else if field.eq_ignore_ascii_case("expires") {
            expiry = httpdate::parse_http_date(v.trim()).ok();
        }
    }
    let expired = age.map_or_else(
        || expiry.is_some_and(|at| at <= now),
        |seconds| seconds <= 0,
    );
    Some((
        name,
        if expired {
            "expire"
        } else if value.trim().is_empty() {
            "empty"
        } else {
            "set"
        },
    ))
}

fn valid_ray(ray: &str) -> bool {
    let (id, pop) = ray.split_once('-').unwrap_or((ray, ""));
    (12..=32).contains(&id.len())
        && id.bytes().all(|c| c.is_ascii_hexdigit())
        && (pop.is_empty() || (pop.len() == 3 && pop.bytes().all(|c| c.is_ascii_uppercase())))
}

fn evidence(sent: Sent, status: u16, headers: &HeaderMap) -> Option<Evidence> {
    let now = SystemTime::now();
    let (mut t, mut rt, mut fs, mut cf) = ("none", "none", "none", "none");
    for header in headers.get_all(header::SET_COOKIE) {
        let Some((name, value)) = header.to_str().ok().and_then(|s| action(s, now)) else {
            continue;
        };
        let slot = match name {
            "_t" => &mut t,
            "_rt" => &mut rt,
            "_forum_session" => &mut fs,
            _ => &mut cf,
        };
        *slot = if *slot == "none" || *slot == value {
            value
        } else {
            "mixed"
        };
    }
    let logout = headers
        .get("discourse-logged-out")
        .is_some_and(|v| v.as_bytes().eq_ignore_ascii_case(b"true"));
    let changed = t != "none" || rt != "none" || logout;
    let ray = headers
        .get("cf-ray")
        .and_then(|v| v.to_str().ok())
        .filter(|r| valid_ray(r))
        .unwrap_or("");
    if !changed && ray.is_empty() {
        return None;
    }
    let ms = now
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
        .as_millis();
    let line = format!("atMs={ms} route={} status={status} cfRay={} sentTCount={} sentRt={} loggedInHeader={} loggedOutHeader={logout} setT={t} setRt={rt} setFs={fs} setCf={cf}",
        sent.path, if ray.is_empty() { "unknown" } else { ray }, sent.t_count, sent.has_rt, sent.logged_in);
    Some(Evidence {
        ray: ray.to_owned(),
        changed,
        line,
    })
}

pub(crate) fn observe(sent: Sent, status: u16, headers: &HeaderMap) {
    if let Some(ev) = evidence(sent, status, headers) {
        let mut events = RECENT.lock();
        if events.len() >= 96 {
            events.pop_front();
        }
        events.push_back(ev);
    }
}

// Include navigation/login mutations even if they weren't issued by the API WebView.
// Only the matching Ray ID can attribute a particular response to a bridge call.
pub(crate) fn take(ray: &str) -> String {
    let mut lines = Vec::new();
    RECENT.lock().retain(|ev| {
        if ev.changed || (!ray.is_empty() && ray == ev.ray) {
            lines.push(ev.line.as_str().to_owned());
            false
        } else {
            true
        }
    });
    lines.join("\n")
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn delete_overwrite_and_empty_are_distinct() {
        let now = SystemTime::now();
        for (raw, expected) in [
            ("_t=; Max-Age=0", "expire"),
            ("_t=old; expires=Thu, 01 Jan 1970 00:00:00 GMT", "expire"),
            (
                "_t=new; expires=Thu, 01 Jan 1970 00:00:00 GMT; MAX-AGE=500",
                "set",
            ),
            ("_t=; Path=/", "empty"),
        ] {
            assert_eq!(action(raw, now), Some(("_t", expected)));
        }
        assert!(action("unrelated=other", now).is_none());
    }
    #[test]
    fn private_fields_never_leave_the_header_parser() {
        let req = Request::builder()
            .uri("/session/otp/private?secret=hidden")
            .header(header::COOKIE, "_t=first; _rt=runtime")
            .header(header::COOKIE, "_t=second")
            .body(())
            .unwrap();
        assert!(sent("cdn.linux.do", &req).is_none());
        let mut headers = HeaderMap::new();
        headers.append(header::SET_COOKIE, "_t=; Max-Age=0".parse().unwrap());
        headers.append(
            header::SET_COOKIE,
            "_t=replacement; Secure".parse().unwrap(),
        );
        headers.append(header::SET_COOKIE, "cf_clearance=ticket".parse().unwrap());
        headers.insert("cf-ray", "untrusted".parse().unwrap());
        let ev = evidence(sent("linux.do", &req).unwrap(), 200, &headers).unwrap();
        assert!(ev.line.contains("sentTCount=2 sentRt=true"));
        assert!(ev.line.contains("setT=mixed"));
        assert!(ev.line.contains("setCf=set"));
        for secret in [
            "first",
            "second",
            "runtime",
            "replacement",
            "ticket",
            "untrusted",
            "private",
            "hidden",
        ] {
            assert!(!ev.line.contains(secret));
        }
    }
    #[test]
    fn absent_cookie_directive_requires_an_exact_response_match() {
        let req = Request::new(());
        let mut headers = HeaderMap::new();
        headers.insert("cf-ray", "a6ba80198decde0b-LAX".parse().unwrap());
        observe(sent("linux.do", &req).unwrap(), 200, &headers);
        assert!(take("another").is_empty());
        assert!(take("a6ba80198decde0b-LAX").contains("setT=none"));
        assert!(take("a6ba80198decde0b-LAX").is_empty());
    }
}
