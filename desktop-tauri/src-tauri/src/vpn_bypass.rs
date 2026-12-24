use serde::{Deserialize, Serialize};
use std::fs;
use std::path::{Path, PathBuf};
use std::process::Command;

#[cfg(target_os = "windows")]
use std::os::windows::process::CommandExt;

#[cfg(target_os = "windows")]
const CREATE_NO_WINDOW: u32 = 0x0800_0000;

const MANAGED_YAML_TAG: &str = "# [Lindo-Bypass-Managed]";
const MANAGED_CONF_TAG: &str = "// [Lindo-Bypass-Managed]";

const GENERIC_CLASH_SNIPPET: &str = "\
prepend-rules:
  - PROCESS-NAME,lindo-desktop.exe,DIRECT
  - PROCESS-NAME,lindo-desktop,DIRECT
  - PROCESS-NAME,do.linux.lindo,DIRECT";

const GENERIC_SINGBOX_SNIPPET: &str = "\
{
  \"process_name\": [\"lindo-desktop.exe\", \"lindo-desktop\"],
  \"outbound\": \"direct\"
}";

const GENERIC_V2RAYN_SNIPPET: &str = "\
[
  {
    \"port\": \"\",
    \"outboundTag\": \"direct\",
    \"process\": [\"lindo-desktop.exe\", \"lindo-desktop\"],
    \"enabled\": true,
    \"remarks\": \"Lindo-Direct-Bypass\"
  }
]";

const MIHOMO_PARTY_SNIPPET: &str = "\
+rules:
  - PROCESS-NAME,lindo-desktop.exe,DIRECT
  - PROCESS-NAME,lindo-desktop,DIRECT
  - PROCESS-NAME,do.linux.lindo,DIRECT";

const SURGE_SNIPPET: &str = "\
PROCESS-NAME,lindo-desktop,DIRECT
PROCESS-NAME,do.linux.lindo,DIRECT";

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct VpnClientEntry {
    pub id: String,
    pub name: String,
    pub detected: bool,
    pub running: bool,
    pub support_mode: String, // Always "clipboard_guide" (strictly read-only; never mutates user profiles)
    pub bypass_applied: bool,
    pub has_backup: bool,
    pub config_path: String,
    pub restart_required: bool,
    pub rule_format: String,
    pub rule_snippet: String,
    pub guide_steps: Vec<String>,
    pub status_note: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct VpnBypassScanReport {
    pub platform: String,
    pub process_name: String,
    pub bundle_id: String,
    pub tun_active: bool,
    pub sys_proxy_active: bool,
    pub clients: Vec<VpnClientEntry>,
    pub generic_clash_snippet: String,
    pub generic_singbox_snippet: String,
    pub generic_v2rayn_snippet: String,
}

#[derive(Debug, Clone)]
struct RunningProc {
    comm: String,
    args: String,
}

fn new_cmd(program: &str) -> Command {
    #[cfg_attr(not(target_os = "windows"), allow(unused_mut))]
    let mut cmd = Command::new(program);
    #[cfg(target_os = "windows")]
    {
        cmd.creation_flags(CREATE_NO_WINDOW);
    }
    cmd
}

fn platform_name() -> &'static str {
    if cfg!(target_os = "macos") {
        "macos"
    } else if cfg!(target_os = "windows") {
        "windows"
    } else {
        "linux"
    }
}

fn lindo_process_name() -> &'static str {
    if cfg!(target_os = "windows") {
        "lindo-desktop.exe"
    } else {
        "lindo-desktop"
    }
}

fn tilde_path(path: &Path) -> String {
    let raw = path.to_string_lossy().to_string();
    if let Some(home) = dirs::home_dir() {
        let h = home.to_string_lossy().to_string();
        if !h.is_empty() && raw.starts_with(&h) {
            return format!("~{}", &raw[h.len()..]);
        }
    }
    raw
}

fn list_running_processes() -> Vec<RunningProc> {
    #[cfg(any(target_os = "macos", target_os = "linux"))]
    {
        let out = match new_cmd("ps").args(["-axo", "pid=,comm=,args="]).output() {
            Ok(o) if o.status.success() => o,
            _ => return Vec::new(),
        };
        let text = String::from_utf8_lossy(&out.stdout);
        text.lines()
            .filter_map(|line| {
                let trimmed = line.trim();
                let mut parts = trimmed.split_whitespace();
                let _pid = parts.next()?.parse::<u32>().ok()?;
                let comm = parts.next()?.to_string();
                let args = parts.collect::<Vec<_>>().join(" ");
                Some(RunningProc { comm, args })
            })
            .collect()
    }
    #[cfg(target_os = "windows")]
    {
        let out = match new_cmd("tasklist").args(["/FO", "CSV", "/NH"]).output() {
            Ok(o) if o.status.success() => o,
            _ => return Vec::new(),
        };
        let text = String::from_utf8_lossy(&out.stdout);
        text.lines()
            .filter_map(|line| {
                let cols = parse_csv_row(line.trim());
                let name = cols.first()?.trim().to_string();
                let _pid = cols.get(1)?.trim().parse::<u32>().ok()?;
                Some(RunningProc {
                    comm: name.clone(),
                    args: name,
                })
            })
            .collect()
    }
    #[cfg(not(any(target_os = "macos", target_os = "linux", target_os = "windows")))]
    {
        Vec::new()
    }
}

#[cfg(target_os = "windows")]
fn parse_csv_row(line: &str) -> Vec<String> {
    let mut out = Vec::new();
    let mut cur = String::new();
    let mut in_quotes = false;
    let mut chars = line.chars().peekable();
    while let Some(c) = chars.next() {
        match c {
            '"' => {
                if in_quotes && chars.peek() == Some(&'"') {
                    cur.push('"');
                    let _ = chars.next();
                } else {
                    in_quotes = !in_quotes;
                }
            }
            ',' if !in_quotes => {
                out.push(cur.clone());
                cur.clear();
            }
            _ => cur.push(c),
        }
    }
    out.push(cur);
    out
}

fn find_matching_procs(procs: &[RunningProc], patterns: &[&str]) -> Vec<RunningProc> {
    procs
        .iter()
        .filter(|p| {
            let comm_low = p.comm.to_ascii_lowercase();
            let args_low = p.args.to_ascii_lowercase();
            let base = Path::new(&p.comm)
                .file_name()
                .and_then(|s| s.to_str())
                .unwrap_or(&p.comm)
                .to_ascii_lowercase();
            patterns.iter().any(|pat| {
                let pl = pat.to_ascii_lowercase();
                base == pl
                    || comm_low == pl
                    || args_low.contains(&format!("/{pl}.app/"))
                    || args_low.contains(&format!("\\{pl}"))
            })
        })
        .cloned()
        .collect()
}

/// Read-only lookup for the global Merge profile filename in Clash Verge Rev / Nyanpasu `profiles.yaml`.
fn parse_clash_verge_merge_entry(profiles_yaml: &str) -> (String, String) {
    let mut in_items = false;
    let mut cur_uid: Option<String> = None;
    let mut cur_type: Option<String> = None;
    let mut cur_file: Option<String> = None;

    let flush = |uid: &mut Option<String>,
                 typ: &mut Option<String>,
                 file: &mut Option<String>|
     -> Option<(String, String)> {
        let out = if typ.as_deref() == Some("merge") {
            let u = uid.clone().unwrap_or_else(|| "Merge".to_string());
            let f = file.clone().unwrap_or_else(|| format!("{u}.yaml"));
            Some((u, f))
        } else {
            None
        };
        *uid = None;
        *typ = None;
        *file = None;
        out
    };

    for raw_line in profiles_yaml.lines() {
        let line = raw_line.trim_end_matches('\r');
        let trimmed = line.trim();
        if trimmed == "items:" {
            in_items = true;
            continue;
        }
        if !in_items {
            continue;
        }
        if !line.starts_with(' ')
            && !line.starts_with('\t')
            && !trimmed.is_empty()
            && !trimmed.starts_with('#')
        {
            if let Some(hit) = flush(&mut cur_uid, &mut cur_type, &mut cur_file) {
                return hit;
            }
            break;
        }
        if trimmed.starts_with("- ") {
            if let Some(hit) = flush(&mut cur_uid, &mut cur_type, &mut cur_file) {
                return hit;
            }
            if let Some(rest) = trimmed.strip_prefix("- uid:") {
                cur_uid = Some(unquote_yaml(rest.trim()));
            } else if let Some(rest) = trimmed.strip_prefix("- type:") {
                cur_type = Some(unquote_yaml(rest.trim()).to_ascii_lowercase());
            } else if let Some(rest) = trimmed.strip_prefix("- file:") {
                cur_file = Some(unquote_yaml(rest.trim()));
            }
            continue;
        }
        if let Some(rest) = trimmed.strip_prefix("uid:") {
            cur_uid = Some(unquote_yaml(rest.trim()));
        } else if let Some(rest) = trimmed.strip_prefix("type:") {
            cur_type = Some(unquote_yaml(rest.trim()).to_ascii_lowercase());
        } else if let Some(rest) = trimmed.strip_prefix("file:") {
            cur_file = Some(unquote_yaml(rest.trim()));
        }
    }
    if let Some(hit) = flush(&mut cur_uid, &mut cur_type, &mut cur_file) {
        return hit;
    }
    ("Merge".to_string(), "Merge.yaml".to_string())
}

fn unquote_yaml(s: &str) -> String {
    let t = s.trim();
    if t.len() >= 2
        && ((t.starts_with('"') && t.ends_with('"')) || (t.starts_with('\'') && t.ends_with('\'')))
    {
        t[1..t.len() - 1].to_string()
    } else {
        t.to_string()
    }
}

fn file_contains_tag(path: &Path, tag: &str) -> bool {
    fs::read_to_string(path)
        .map(|s| s.contains(tag))
        .unwrap_or(false)
}

fn existing_dir(candidates: Vec<PathBuf>) -> Option<PathBuf> {
    candidates.into_iter().find(|p| p.is_dir())
}

fn existing_file(candidates: Vec<PathBuf>) -> Option<PathBuf> {
    candidates.into_iter().find(|p| p.is_file())
}

fn guide_entry(
    id: &str,
    name: &str,
    running: bool,
    bypass_applied: bool,
    config_path: String,
    rule_format: &str,
    rule_snippet: &str,
    guide_steps: Vec<String>,
    status_note: &str,
) -> VpnClientEntry {
    VpnClientEntry {
        id: id.to_string(),
        name: name.to_string(),
        detected: true,
        running,
        support_mode: "clipboard_guide".to_string(),
        bypass_applied,
        has_backup: false,
        config_path,
        restart_required: false,
        rule_format: rule_format.to_string(),
        rule_snippet: rule_snippet.to_string(),
        guide_steps,
        status_note: status_note.to_string(),
    }
}

fn detect_clients() -> Vec<VpnClientEntry> {
    let procs = list_running_processes();
    let home = dirs::home_dir();
    let app_data = dirs::data_dir(); // macOS: ~/Library/Application Support, Win: %APPDATA%, Linux: ~/.local/share
    let cfg_dir = dirs::config_dir(); // macOS: ~/Library/Application Support, Win: %APPDATA%, Linux: ~/.config

    let mut clients = Vec::new();

    // 1. FlClash
    {
        let mut db_candidates = Vec::new();
        if let Some(d) = &app_data {
            db_candidates.push(d.join("com.follow.clash").join("database.sqlite"));
            db_candidates.push(d.join("com.follow").join("clash").join("database.sqlite"));
            db_candidates.push(d.join("FlClash").join("database.sqlite"));
        }
        let db = existing_file(db_candidates);
        let mac_app = if cfg!(target_os = "macos") && Path::new("/Applications/FlClash.app").is_dir() {
            Some(PathBuf::from("/Applications/FlClash.app"))
        } else {
            None
        };
        let running = !find_matching_procs(&procs, &["FlClash", "FlClash.exe", "flclash"]).is_empty();
        if db.is_some() || mac_app.is_some() || running {
            clients.push(guide_entry(
                "flclash",
                "FlClash",
                running,
                false,
                db.as_ref().map(|p| tilde_path(p)).unwrap_or_default(),
                "clash_yaml",
                GENERIC_CLASH_SNIPPET,
                vec![
                    "工具 → 覆写 / 全局规则，置顶添加下方 DIRECT 规则".to_string(),
                    "重连 TUN / 代理后，回此页点「重新检测」".to_string(),
                ],
                "复制规则粘贴至全局规则顶部",
            ));
        }
    }

    // 2. Clash Verge Rev
    {
        let mut dirs_cand = Vec::new();
        if let Some(d) = &app_data {
            dirs_cand.push(d.join("io.github.clash-verge-rev.clash-verge-rev"));
            dirs_cand.push(d.join("io.github.clashverge.clash-verge"));
        }
        let dir = existing_dir(dirs_cand);
        let mac_app =
            if cfg!(target_os = "macos") && Path::new("/Applications/Clash Verge.app").is_dir() {
                Some(PathBuf::from("/Applications/Clash Verge.app"))
            } else {
                None
            };
        let running =
            !find_matching_procs(&procs, &["clash-verge", "clash-verge.exe", "Clash Verge"])
                .is_empty();
        if dir.is_some() || mac_app.is_some() || running {
            let profiles_yaml = dir
                .as_ref()
                .map(|d| d.join("profiles.yaml"))
                .filter(|p| p.is_file());
            let merge_file = profiles_yaml.as_ref().map(|py| {
                let raw = fs::read_to_string(py).unwrap_or_default();
                let (_, fname) = parse_clash_verge_merge_entry(&raw);
                py.parent().unwrap_or(Path::new(".")).join("profiles").join(fname)
            });
            let applied = merge_file
                .as_ref()
                .map(|m| file_contains_tag(m, MANAGED_YAML_TAG))
                .unwrap_or(false)
                && profiles_yaml
                    .as_ref()
                    .map(|p| file_contains_tag(p, MANAGED_YAML_TAG))
                    .unwrap_or(false);
            clients.push(guide_entry(
                "clash_verge_rev",
                "Clash Verge Rev",
                running,
                applied,
                merge_file.as_ref().map(|p| tilde_path(p)).unwrap_or_default(),
                "clash_yaml",
                GENERIC_CLASH_SNIPPET,
                vec![
                    "订阅 → 全局扩展覆写（Merge），置顶粘贴下方规则并保存".to_string(),
                    "重载配置后，回此页点「重新检测」".to_string(),
                ],
                "复制规则粘贴至全局 Merge 顶部",
            ));
        }
    }

    // 3. Clash Party / Mihomo Party
    {
        let mut dirs_cand = Vec::new();
        if let Some(d) = &cfg_dir {
            dirs_cand.push(d.join("clash-party"));
            dirs_cand.push(d.join("mihomo-party"));
        }
        if let Some(d) = &app_data {
            dirs_cand.push(d.join("clash-party"));
            dirs_cand.push(d.join("mihomo-party"));
        }
        let dir = existing_dir(dirs_cand);
        let mac_app = if cfg!(target_os = "macos") {
            ["/Applications/Clash Party.app", "/Applications/Mihomo Party.app"]
                .into_iter()
                .map(PathBuf::from)
                .find(|p| p.is_dir())
        } else {
            None
        };
        let running = !find_matching_procs(
            &procs,
            &["Clash Party", "Clash Party.exe", "Mihomo Party", "Mihomo Party.exe"],
        )
        .is_empty();
        if dir.is_some() || mac_app.is_some() || running {
            let override_yaml = dir.as_ref().map(|d| d.join("override.yaml"));
            let bypass_yaml = dir
                .as_ref()
                .map(|d| d.join("override").join("lindo-bypass.yaml"));
            let applied = bypass_yaml
                .as_ref()
                .map(|p| file_contains_tag(p, MANAGED_YAML_TAG))
                .unwrap_or(false)
                && override_yaml
                    .as_ref()
                    .map(|p| file_contains_tag(p, MANAGED_YAML_TAG))
                    .unwrap_or(false);
            clients.push(guide_entry(
                "clash_party",
                "Clash Party / Mihomo Party",
                running,
                applied,
                bypass_yaml.as_ref().map(|p| tilde_path(p)).unwrap_or_default(),
                "mihomo_party_yaml",
                MIHOMO_PARTY_SNIPPET,
                vec![
                    "覆写 → 新建全局 YAML 覆写，粘贴下方 +rules 并启用".to_string(),
                    "重载核心后，回此页点「重新检测」".to_string(),
                ],
                "复制 +rules 规则并设为全局覆写",
            ));
        }
    }

    // 4. Clash Nyanpasu
    {
        let mut dirs_cand = Vec::new();
        if let Some(d) = &app_data {
            dirs_cand.push(d.join("clash-nyanpasu"));
        }
        if let Some(d) = &cfg_dir {
            dirs_cand.push(d.join("clash-nyanpasu"));
        }
        let dir = existing_dir(dirs_cand);
        let mac_app =
            if cfg!(target_os = "macos") && Path::new("/Applications/Clash Nyanpasu.app").is_dir() {
                Some(PathBuf::from("/Applications/Clash Nyanpasu.app"))
            } else {
                None
            };
        let running =
            !find_matching_procs(&procs, &["clash-nyanpasu", "clash-nyanpasu.exe", "Clash Nyanpasu"])
                .is_empty();
        if dir.is_some() || mac_app.is_some() || running {
            let profiles_yaml = dir
                .as_ref()
                .map(|d| d.join("profiles.yaml"))
                .filter(|p| p.is_file());
            let merge_file = profiles_yaml.as_ref().map(|py| {
                let raw = fs::read_to_string(py).unwrap_or_default();
                let (_, fname) = parse_clash_verge_merge_entry(&raw);
                py.parent().unwrap_or(Path::new(".")).join("profiles").join(fname)
            });
            let applied = merge_file
                .as_ref()
                .map(|m| file_contains_tag(m, MANAGED_YAML_TAG))
                .unwrap_or(false)
                && profiles_yaml
                    .as_ref()
                    .map(|p| file_contains_tag(p, MANAGED_YAML_TAG))
                    .unwrap_or(false);
            clients.push(guide_entry(
                "clash_nyanpasu",
                "Clash Nyanpasu",
                running,
                applied,
                merge_file.as_ref().map(|p| tilde_path(p)).unwrap_or_default(),
                "clash_yaml",
                GENERIC_CLASH_SNIPPET,
                vec![
                    "Profiles → 编辑全局 Merge，粘贴下方 prepend-rules 并启用".to_string(),
                    "重载配置后，回此页点「重新检测」".to_string(),
                ],
                "复制规则粘贴至全局 Merge 顶部",
            ));
        }
    }

    // 5. Clash for Windows (legacy CFW)
    if let Some(h) = &home {
        let cfg = h.join(".config").join("clash").join("config.yaml");
        let is_cfw = cfg.is_file()
            && fs::read_to_string(&cfg)
                .map(|s| s.contains("cfw-"))
                .unwrap_or(false);
        let running =
            !find_matching_procs(&procs, &["Clash for Windows.exe", "Clash for Windows"]).is_empty();
        if is_cfw || running {
            let applied = is_cfw && file_contains_tag(&cfg, MANAGED_YAML_TAG);
            clients.push(guide_entry(
                "cfw",
                "Clash for Windows",
                running,
                applied,
                if is_cfw { tilde_path(&cfg) } else { String::new() },
                "clash_yaml",
                GENERIC_CLASH_SNIPPET,
                vec![
                    "Settings → Profiles → Parsers，添加全局 prepend-rules".to_string(),
                    "更新订阅后，回此页点「重新检测」".to_string(),
                ],
                "复制规则添加到全局 Parsers",
            ));
        }
    }

    // 6. Surge for Mac
    #[cfg(target_os = "macos")]
    {
        let profiles_dir = home
            .as_ref()
            .map(|h| h.join("Library").join("Application Support").join("Surge").join("Profiles"));
        let conf_files: Vec<PathBuf> = profiles_dir
            .as_ref()
            .filter(|d| d.is_dir())
            .and_then(|d| fs::read_dir(d).ok())
            .map(|rd| {
                rd.flatten()
                    .map(|e| e.path())
                    .filter(|p| {
                        p.extension().and_then(|s| s.to_str()) == Some("conf")
                            && fs::read_to_string(p).map(|s| s.contains("[Rule]")).unwrap_or(false)
                    })
                    .collect()
            })
            .unwrap_or_default();
        let mac_app = if Path::new("/Applications/Surge.app").is_dir() {
            Some(PathBuf::from("/Applications/Surge.app"))
        } else {
            None
        };
        let running = !find_matching_procs(&procs, &["Surge"]).is_empty();
        if !conf_files.is_empty() || mac_app.is_some() || running {
            let applied = !conf_files.is_empty()
                && conf_files.iter().all(|p| file_contains_tag(p, MANAGED_CONF_TAG));
            clients.push(guide_entry(
                "surge_mac",
                "Surge for Mac",
                running,
                applied,
                profiles_dir.as_ref().map(|p| tilde_path(p)).unwrap_or_default(),
                "surge_conf",
                SURGE_SNIPPET,
                vec![
                    "编辑当前配置 [Rule] 段顶部，粘贴下方规则并保存".to_string(),
                    "生效后，回此页点「重新检测」".to_string(),
                ],
                "复制规则粘贴至 [Rule] 顶部",
            ));
        }
    }

    // 7. v2rayN
    {
        let running = !find_matching_procs(&procs, &["v2rayN.exe", "v2rayN"]).is_empty();
        let mac_app = if cfg!(target_os = "macos") && Path::new("/Applications/v2rayN.app").is_dir() {
            Some(PathBuf::from("/Applications/v2rayN.app"))
        } else {
            None
        };
        let cfg_hit = app_data
            .as_ref()
            .map(|d| d.join("v2rayN"))
            .filter(|p| p.is_dir());
        if running || mac_app.is_some() || cfg_hit.is_some() {
            clients.push(guide_entry(
                "v2rayn",
                "v2rayN",
                running,
                false,
                cfg_hit.as_ref().map(|p| tilde_path(p)).unwrap_or_default(),
                "v2rayn_json",
                GENERIC_V2RAYN_SNIPPET,
                vec![
                    "设置 → 路由设置 → 添加 direct 规则并上移置顶".to_string(),
                    "重启核心后，回此页点「重新检测」".to_string(),
                ],
                "复制规则粘贴至路由设置并置顶",
            ));
        }
    }

    // 8. GUI.for.SingBox / sing-box
    {
        let running = !find_matching_procs(
            &procs,
            &["GUI.for.SingBox.exe", "GUI.for.SingBox", "sing-box.exe", "sing-box"],
        )
        .is_empty();
        let cfg_hit = app_data
            .as_ref()
            .map(|d| d.join("GUI.for.SingBox"))
            .filter(|p| p.is_dir());
        if running || cfg_hit.is_some() {
            clients.push(guide_entry(
                "singbox_gui",
                "sing-box / GUI.for.SingBox",
                running,
                false,
                cfg_hit.as_ref().map(|p| tilde_path(p)).unwrap_or_default(),
                "singbox_json",
                GENERIC_SINGBOX_SNIPPET,
                vec![
                    "在配置 route.rules 顶部插入下方 direct JSON 规则".to_string(),
                    "重载核心后，回此页点「重新检测」".to_string(),
                ],
                "复制 JSON 规则放到 route.rules 顶部",
            ));
        }
    }

    // 9. ClashX / ClashX Meta (macOS)
    #[cfg(target_os = "macos")]
    {
        let mac_app = ["/Applications/ClashX Meta.app", "/Applications/ClashX.app"]
            .into_iter()
            .map(PathBuf::from)
            .find(|p| p.is_dir());
        let running = !find_matching_procs(&procs, &["ClashX Meta", "ClashX"]).is_empty();
        if mac_app.is_some() || running {
            clients.push(guide_entry(
                "clashx",
                "ClashX / ClashX Meta",
                running,
                false,
                "~/.config/clash".to_string(),
                "clash_yaml",
                GENERIC_CLASH_SNIPPET,
                vec![
                    "在当前配置 rules 段顶部添加 PROCESS-NAME,lindo-desktop,DIRECT".to_string(),
                    "重载配置后，回此页点「重新检测」".to_string(),
                ],
                "复制规则粘贴至 rules 顶部",
            ));
        }
    }

    // 10. Mullvad VPN
    {
        let running = !find_matching_procs(&procs, &["Mullvad VPN.exe", "Mullvad VPN"]).is_empty();
        let mac_app =
            if cfg!(target_os = "macos") && Path::new("/Applications/Mullvad VPN.app").is_dir() {
                Some(PathBuf::from("/Applications/Mullvad VPN.app"))
            } else {
                None
            };
        if running || mac_app.is_some() {
            clients.push(guide_entry(
                "mullvad",
                "Mullvad VPN",
                running,
                false,
                String::new(),
                "split_tunnel_ui",
                lindo_process_name(),
                vec![
                    format!("设置 → Split tunneling → 排除 {}", lindo_process_name()),
                    "生效后，回此页点「重新检测」".to_string(),
                ],
                "在 Split tunneling 中排除 Lindo",
            ));
        }
    }

    // Sort: running first, then name.
    clients.sort_by(|a, b| b.running.cmp(&a.running).then_with(|| a.name.cmp(&b.name)));
    clients
}

fn build_report(clients: Vec<VpnClientEntry>) -> VpnBypassScanReport {
    let env = crate::ech_desktop::detect_net_env();
    VpnBypassScanReport {
        platform: platform_name().to_string(),
        process_name: lindo_process_name().to_string(),
        bundle_id: "do.linux.lindo".to_string(),
        tun_active: env.tun_active,
        sys_proxy_active: env.sys_proxy,
        clients,
        generic_clash_snippet: GENERIC_CLASH_SNIPPET.to_string(),
        generic_singbox_snippet: GENERIC_SINGBOX_SNIPPET.to_string(),
        generic_v2rayn_snippet: GENERIC_V2RAYN_SNIPPET.to_string(),
    }
}

pub fn scan_clients() -> VpnBypassScanReport {
    build_report(detect_clients())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn scan_clients_is_strictly_read_only_guide() {
        let report = scan_clients();
        assert_eq!(report.bundle_id, "do.linux.lindo");
        assert!(!report.generic_clash_snippet.is_empty());
        assert!(!report.generic_singbox_snippet.is_empty());
        assert!(!report.generic_v2rayn_snippet.is_empty());
        for client in &report.clients {
            assert_eq!(client.support_mode, "clipboard_guide");
            assert!(!client.has_backup);
            assert!(!client.restart_required);
            assert!(!client.rule_snippet.is_empty());
            assert!(!client.guide_steps.is_empty());
            assert!(
                client.guide_steps.last().unwrap().contains("重新检测"),
                "expected last guide step for {} to mention 重新检测",
                client.id
            );
        }
    }

    #[test]
    fn guide_entry_never_exposes_auto_patch_mode() {
        let entry = guide_entry(
            "flclash",
            "FlClash",
            true,
            false,
            "~/.config/flclash".to_string(),
            "clash_yaml",
            GENERIC_CLASH_SNIPPET,
            vec![
                "工具 → 覆写，置顶添加规则".to_string(),
                "回此页点「重新检测」".to_string(),
            ],
            "复制规则粘贴至全局规则顶部",
        );
        let report = build_report(vec![entry]);
        assert_eq!(report.clients.len(), 1);
        assert_eq!(report.clients[0].support_mode, "clipboard_guide");
        assert!(!report.clients[0].has_backup);
        assert!(!report.clients[0].restart_required);
    }

    #[test]
    fn parse_clash_verge_merge_entry_finds_merge_file() {
        let yaml = "\
current: sub1
items:
  - uid: sub1
    type: remote
    file: sub1.yaml
  - uid: m123
    type: merge
    file: m123.yaml
";
        assert_eq!(
            parse_clash_verge_merge_entry(yaml),
            ("m123".to_string(), "m123.yaml".to_string())
        );
    }
}
