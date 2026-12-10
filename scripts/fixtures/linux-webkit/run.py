"""Drive the shipped frontend and Connect UserStyleSheet fix in Ubuntu's real WebKitGTK."""
import functools
import json
import os
import re
import sys
import threading
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

import gi
gi.require_version("Gtk", "3.0")
gi.require_version("WebKit2", "4.1")
from gi.repository import GLib, Gtk, Pango, WebKit2

try:
    import cairo  # noqa: F401
    HAS_CAIRO = True
except ImportError:
    HAS_CAIRO = False


CONNECT_FIXTURE_HTML = """<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<title>connect.linux.do compliance flip card regression fixture</title>
<style>
  body { margin: 24px; background: #18181b; font-family: "Noto Sans CJK SC", sans-serif; }
  .tl3-veto-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; width: 920px; }
  .tl3-veto-item { perspective: 900px; min-height: 76px; position: relative; }
  .tl3-veto-inner {
    position: relative; width: 100%; min-height: 76px;
    transform-style: preserve-3d; transition: transform 0.6s ease;
  }
  .tl3-veto-item.unmet .tl3-veto-inner { transform: rotateX(180deg); }
  .tl3-veto-front, .tl3-veto-back {
    box-sizing: border-box; width: 100%; min-height: 76px; padding: 16px 20px;
    border-radius: 12px; display: flex; align-items: center; justify-content: space-between;
    backface-visibility: hidden; -webkit-backface-visibility: hidden;
  }
  .tl3-veto-front {
    position: relative; background: rgb(220, 252, 231); color: rgb(22, 163, 74);
  }
  .tl3-veto-back {
    position: absolute; inset: 0; background: rgb(127, 29, 29); color: rgb(248, 113, 113);
    transform: rotateX(180deg);
  }
</style>
</head>
<body>
  <div class="tl3-veto-grid">
    <div id="pass-card" class="tl3-veto-item">
      <div class="tl3-veto-inner">
        <div class="tl3-veto-front">
          <div><div class="tl3-veto-label">被禁言</div><div class="tl3-veto-desc">过去 6 个月</div></div>
          <div class="tl3-veto-value">0</div>
        </div>
        <div class="tl3-veto-back">
          <div><div class="tl3-veto-label">被禁言</div><div class="tl3-veto-desc">过去 6 个月</div></div>
          <div class="tl3-veto-value">0</div>
        </div>
      </div>
    </div>
    <div id="fail-card" class="tl3-veto-item unmet">
      <div class="tl3-veto-inner">
        <div class="tl3-veto-front">
          <div><div class="tl3-veto-label">被封禁</div><div class="tl3-veto-desc">过去 6 个月</div></div>
          <div class="tl3-veto-value">0</div>
        </div>
        <div class="tl3-veto-back">
          <div><div class="tl3-veto-label">被封禁</div><div class="tl3-veto-desc">过去 6 个月</div></div>
          <div class="tl3-veto-value">1</div>
        </div>
      </div>
    </div>
  </div>
</body>
</html>
"""

CONNECT_CHECK_JS = r"""
window.addEventListener("load", () => {
  requestAnimationFrame(() => requestAnimationFrame(() => {
    const report = r => window.webkit.messageHandlers.connectResult.postMessage(JSON.stringify(r));
    try {
      const check = (cond, msg) => { if (!cond) throw new Error(msg); };
      const passCard = document.getElementById("pass-card");
      const passInner = passCard.querySelector(".tl3-veto-inner");
      const passFront = passCard.querySelector(".tl3-veto-front");
      const passBack = passCard.querySelector(".tl3-veto-back");

      const failCard = document.getElementById("fail-card");
      const failInner = failCard.querySelector(".tl3-veto-inner");
      const failFront = failCard.querySelector(".tl3-veto-front");
      const failBack = failCard.querySelector(".tl3-veto-back");

      const pfStyle = getComputedStyle(passFront);
      const pbStyle = getComputedStyle(passBack);
      const piStyle = getComputedStyle(passInner);
      check(pbStyle.display === "none", "passing .tl3-veto-back must be display:none, got " + pbStyle.display);
      check(pfStyle.visibility === "visible", "passing .tl3-veto-front must be visible");
      check(pfStyle.transform === "none", "passing .tl3-veto-front transform must be none, got " + pfStyle.transform);
      check(piStyle.transform === "none", "passing .tl3-veto-inner transform must be none, got " + piStyle.transform);
      check(piStyle.transformStyle === "flat", "passing .tl3-veto-inner transform-style must be flat");

      const ffStyle = getComputedStyle(failFront);
      const fbStyle = getComputedStyle(failBack);
      const fiStyle = getComputedStyle(failInner);
      check(ffStyle.visibility === "hidden", "unmet .tl3-veto-front must be hidden");
      check(fbStyle.visibility === "visible", "unmet .tl3-veto-back must be visible");
      check(fbStyle.transform === "none", "unmet .tl3-veto-back transform must be upright (none), got " + fbStyle.transform);
      check(fiStyle.transform === "none", "unmet .tl3-veto-inner transform must be none, got " + fiStyle.transform);

      const pfRect = passFront.getBoundingClientRect();
      const pbRect = passBack.getBoundingClientRect();
      const fbRect = failBack.getBoundingClientRect();
      check(pfRect.width >= 300 && pfRect.height >= 60, "passing card collapsed: " + JSON.stringify(pfRect));
      check(pbRect.width === 0 && pbRect.height === 0, "passing back face still occupies geometry");
      check(fbRect.width >= 300 && fbRect.height >= 60, "unmet card collapsed: " + JSON.stringify(fbRect));

      const hitPass = document.elementFromPoint(pfRect.left + pfRect.width / 2, pfRect.top + pfRect.height / 2);
      check(hitPass && passFront.contains(hitPass), "passing card center hit wrong element: " + (hitPass && hitPass.className));
      const hitFail = document.elementFromPoint(fbRect.left + fbRect.width / 2, fbRect.top + fbRect.height / 2);
      check(hitFail && failBack.contains(hitFail), "unmet card center hit wrong element: " + (hitFail && hitFail.className));

      report({
        ok: true,
        passCenter: [Math.round(pfRect.left + pfRect.width / 2), Math.round(pfRect.top + pfRect.height / 2)],
        failCenter: [Math.round(fbRect.left + fbRect.width / 2), Math.round(fbRect.top + fbRect.height / 2)],
      });
    } catch (err) {
      report({ ok: false, error: String(err) });
    }
  }));
});
"""


def load_connect_fix_from_rust():
    src = Path("/src/platform_bridge.rs").read_text(encoding="utf-8")
    allow_match = re.search(
        r'LINUX_CONNECT_STYLE_ALLOW_LIST:\s*&\[&str\]\s*=\s*&\[(.*?)\];',
        src,
        re.S,
    )
    if not allow_match:
        raise AssertionError("Could not parse LINUX_CONNECT_STYLE_ALLOW_LIST from platform_bridge.rs")
    allow_entries = re.findall(r'"([^"]+)"', allow_match.group(1))
    if allow_entries != ["https://connect.linux.do/*"]:
        raise AssertionError(f"Unexpected Connect UserStyleSheet allow list: {allow_entries}")

    css_match = re.search(
        r'LINUX_CONNECT_WEBKIT_FIX_CSS:\s*&str\s*=\s*r#"([\s\S]*?)"#;',
        src,
    )
    if not css_match:
        raise AssertionError("Could not parse LINUX_CONNECT_WEBKIT_FIX_CSS from platform_bridge.rs")
    return css_match.group(1)


class FixtureHandler(SimpleHTTPRequestHandler):
    def do_GET(self):
        if self.path == "/__connect_veto_fixture__.html":
            payload = CONNECT_FIXTURE_HTML.encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(payload)))
            self.end_headers()
            self.wfile.write(payload)
            return
        super().do_GET()


def get_screenshot_dir():
    raw = os.environ.get("UI_SCREENSHOT_DIR", "").strip()
    if not raw:
        return None
    out_dir = Path(raw)
    try:
        out_dir.mkdir(parents=True, exist_ok=True)
        probe = out_dir / ".write-probe"
        probe.write_text("ok", encoding="utf-8")
        probe.unlink(missing_ok=True)
        return out_dir
    except OSError as exc:
        print(f"screenshot dir not writable ({out_dir}): {exc}", file=sys.stderr, flush=True)
        return None


def save_surface_png(surface, filename):
    out_dir = get_screenshot_dir()
    if out_dir is None or not HAS_CAIRO:
        return None
    out_path = out_dir / filename
    surface.flush()
    surface.write_to_png(str(out_path))
    print(f"screenshot saved: {out_path}", flush=True)
    return out_path


def run_main_frontend_journey(port):
    manager = WebKit2.UserContentManager()
    manager.add_script(WebKit2.UserScript.new(
        Path(__file__).with_name("journey.js").read_text(),
        WebKit2.UserContentInjectedFrames.TOP_FRAME,
        WebKit2.UserScriptInjectionTime.START, None, None))
    manager.register_script_message_handler("testResult")
    manager.register_script_message_handler("captureShot")
    view = WebKit2.WebView.new_with_user_content_manager(manager)
    window = Gtk.Window()
    window.set_default_size(1240, 820)
    window.add(view)
    window.show_all()

    layout = view.create_pango_layout("是0元的，还是29u的那个吗？115 没有 vip 能干啥")
    layout.set_font_description(Pango.FontDescription.from_string("Noto Sans CJK SC 14"))
    if layout.get_unknown_glyphs_count():
        raise AssertionError("Pango could not render the Chinese reply sample")

    passed = False
    timed_out = False

    def resolve_capture_in_js():
        script = "window.__lindoResolveCapture && window.__lindoResolveCapture()"
        try:
            if hasattr(view, "evaluate_javascript"):
                view.evaluate_javascript(script, -1, None, None, None, None, None)
            else:
                view.run_javascript(script, None, None, None)
        except Exception:
            pass

    def on_shot_snapshot(web_view, async_result, shot_name):
        try:
            surface = web_view.get_snapshot_finish(async_result)
            save_surface_png(surface, f"{shot_name}.png")
        except Exception as exc:
            print(f"WebKitGTK screenshot '{shot_name}' skipped: {exc}", file=sys.stderr, flush=True)
        finally:
            resolve_capture_in_js()

    def handle_capture(_manager, message):
        shot_name = re.sub(r"[^a-zA-Z0-9._-]", "_", message.get_js_value().to_string())
        if HAS_CAIRO and get_screenshot_dir() is not None:
            view.get_snapshot(
                WebKit2.SnapshotRegion.VISIBLE,
                WebKit2.SnapshotOptions.NONE,
                None,
                on_shot_snapshot,
                shot_name,
            )
        else:
            resolve_capture_in_js()

    def finish(_manager, message):
        nonlocal passed
        result = json.loads(message.get_js_value().to_string())
        passed = result.get("ok") is True
        print("frontend:", result, flush=True)
        window.destroy()
        Gtk.main_quit()

    def fail(reason, from_timeout=False):
        nonlocal timed_out
        if from_timeout:
            timed_out = True
        print(f"WebKitGTK frontend test failed: {reason}", file=sys.stderr, flush=True)
        window.destroy()
        Gtk.main_quit()
        return False

    manager.connect("script-message-received::captureShot", handle_capture)
    manager.connect("script-message-received::testResult", finish)
    view.connect("web-process-terminated", lambda _, reason: fail(reason.value_nick))
    timeout_id = GLib.timeout_add_seconds(75, lambda: fail("no completion signal within 75 seconds", True))
    view.load_uri(f"http://127.0.0.1:{port}/index.html")
    Gtk.main()
    if not timed_out:
        GLib.source_remove(timeout_id)
    return passed


def sample_rgb(surface, x, y):
    surface.flush()
    stride = surface.get_stride()
    data = surface.get_data()
    idx = y * stride + x * 4
    # Cairo FORMAT_ARGB32 / RGB24 on little-endian stores bytes as B, G, R, A.
    b, g, r = data[idx], data[idx + 1], data[idx + 2]
    return int(r), int(g), int(b)


def capture_connect_before_screenshot(port):
    """Capture the unfixed Connect 3D flip-card fixture in real WebKitGTK for visual Before/After diff."""
    if not HAS_CAIRO or get_screenshot_dir() is None:
        return
    view = WebKit2.WebView()
    window = Gtk.Window()
    window.set_default_size(1000, 320)
    window.add(view)
    window.show_all()
    timed_out = False
    closed = False

    def close_window(from_timeout=False):
        nonlocal timed_out, closed
        if closed:
            return False
        closed = True
        if from_timeout:
            timed_out = True
        window.destroy()
        Gtk.main_quit()
        return False

    def on_snapshot(web_view, async_result, _user_data=None):
        try:
            surface = web_view.get_snapshot_finish(async_result)
            save_surface_png(surface, "connect-before-no-fix.png")
        except Exception as exc:
            print(f"WebKitGTK Connect before-screenshot skipped: {exc}", file=sys.stderr, flush=True)
        finally:
            close_window()

    def trigger_snapshot():
        if closed:
            return False
        view.get_snapshot(
            WebKit2.SnapshotRegion.VISIBLE,
            WebKit2.SnapshotOptions.NONE,
            None,
            on_snapshot,
            None,
        )
        return False

    def on_load_changed(_web_view, load_event):
        if load_event == WebKit2.LoadEvent.FINISHED:
            GLib.timeout_add(750, trigger_snapshot)

    view.connect("load-changed", on_load_changed)
    view.connect("web-process-terminated", lambda _, _reason: close_window())
    timeout_id = GLib.timeout_add_seconds(20, lambda: close_window(True))
    view.load_uri(f"http://127.0.0.1:{port}/__connect_veto_fixture__.html")
    Gtk.main()
    if not timed_out:
        GLib.source_remove(timeout_id)


def run_connect_veto_flip_test(port):
    capture_connect_before_screenshot(port)
    connect_css = load_connect_fix_from_rust()
    manager = WebKit2.UserContentManager()
    sheet = WebKit2.UserStyleSheet.new(
        connect_css,
        WebKit2.UserContentInjectedFrames.TOP_FRAME,
        WebKit2.UserStyleLevel.USER,
        ["http://127.0.0.1/*"],
        [],
    )
    manager.add_style_sheet(sheet)
    manager.add_script(WebKit2.UserScript.new(
        CONNECT_CHECK_JS,
        WebKit2.UserContentInjectedFrames.TOP_FRAME,
        WebKit2.UserScriptInjectionTime.START, None, None))
    manager.register_script_message_handler("connectResult")
    view = WebKit2.WebView.new_with_user_content_manager(manager)
    window = Gtk.Window()
    window.set_default_size(1000, 320)
    window.add(view)
    window.show_all()

    passed = False
    timed_out = False

    def fail(reason, from_timeout=False):
        nonlocal timed_out
        if from_timeout:
            timed_out = True
        print(f"WebKitGTK Connect flip-card test failed: {reason}", file=sys.stderr, flush=True)
        window.destroy()
        Gtk.main_quit()
        return False

    def on_snapshot(web_view, async_result, coords):
        nonlocal passed
        try:
            surface = web_view.get_snapshot_finish(async_result)
            save_surface_png(surface, "connect-after-fix.png")
            px, py = coords["passCenter"]
            fx, fy = coords["failCenter"]
            pass_samples = [sample_rgb(surface, px + dx, py) for dx in (-20, 0, 20)]
            fail_samples = [sample_rgb(surface, fx + dx, fy) for dx in (-20, 0, 20)]
            print(f"connect pixels: pass={pass_samples} fail={fail_samples}", flush=True)
            if not all(g > r + 15 for r, g, _ in pass_samples):
                raise AssertionError(f"Passing card rendered non-green pixels {pass_samples} — red back leaked!")
            if not all(r > g + 15 for r, g, _ in fail_samples):
                raise AssertionError(f"Unmet card rendered non-red pixels {fail_samples}!")
            passed = True
        except Exception as exc:
            print(f"WebKitGTK Connect snapshot check failed: {exc}", file=sys.stderr, flush=True)
        finally:
            window.destroy()
            Gtk.main_quit()

    def finish(_manager, message):
        nonlocal passed
        result = json.loads(message.get_js_value().to_string())
        print("connect dom:", result, flush=True)
        if result.get("ok") is not True:
            window.destroy()
            Gtk.main_quit()
            return
        if HAS_CAIRO:
            view.get_snapshot(
                WebKit2.SnapshotRegion.VISIBLE,
                WebKit2.SnapshotOptions.NONE,
                None,
                on_snapshot,
                result,
            )
        else:
            passed = True
            window.destroy()
            Gtk.main_quit()

    manager.connect("script-message-received::connectResult", finish)
    view.connect("web-process-terminated", lambda _, reason: fail(reason.value_nick))
    timeout_id = GLib.timeout_add_seconds(30, lambda: fail("connect fixture timed out", True))
    view.load_uri(f"http://127.0.0.1:{port}/__connect_veto_fixture__.html")
    Gtk.main()
    if not timed_out:
        GLib.source_remove(timeout_id)
    return passed


def main():
    print("WebKitGTK", WebKit2.get_major_version(), WebKit2.get_minor_version(), WebKit2.get_micro_version(), flush=True)
    handler = functools.partial(FixtureHandler, directory="/site")
    with ThreadingHTTPServer(("127.0.0.1", 0), handler) as server:
        threading.Thread(target=server.serve_forever, daemon=True).start()
        ok_frontend = run_main_frontend_journey(server.server_port)
        if not ok_frontend:
            return 1
        ok_connect = run_connect_veto_flip_test(server.server_port)
        return 0 if ok_connect else 1


if __name__ == "__main__":
    sys.exit(main())
