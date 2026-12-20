#!/usr/bin/env bash
# Lindo local pre-release acceptance gate (~60-90 s default; CI runs full 4-OS parallel regression before publish).
# Usage:
#   scripts/pre-release-check.sh                            # Default smart gate: fail-fast, compile+bytecode first, diff-scoped, core+changed tests
#   scripts/pre-release-check.sh --quick                    # Explicit alias for the default smart gate
#   scripts/pre-release-check.sh --all-stacks               # Run smart gate across all stacks without diff-skipping
#   scripts/pre-release-check.sh --full                     # Exhaustive local run across all stacks (deduplicates commonTest out of desktopTest)
#   scripts/pre-release-check.sh --base <git-ref>           # Override base ref used for diff-scoping (default: previous v* tag)
#   scripts/pre-release-check.sh --no-fail-fast             # Continue remaining gates after a failure instead of aborting immediately
#   scripts/pre-release-check.sh --with-desktop-screenshots # Also capture Retina desktop UI screenshots via Chrome
#   scripts/pre-release-check.sh --with-linux-webkit        # Also run Ubuntu 26.04 WebKitGTK Docker tests
#   scripts/pre-release-check.sh --with-android-smoke       # Also run adb UIAutomator smoke on connected device
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
FULL_MODE=false
ALL_STACKS=false
FAIL_FAST=true
BASE_REF=""
WITH_DESKTOP_SCREENSHOTS=false
WITH_LINUX_WEBKIT=false
WITH_ANDROID_SMOKE=false
ANDROID_DEVICE=""

while [[ $# -gt 0 ]]; do
  case "$1" in
    --quick)
      FULL_MODE=false
      shift
      ;;
    --full)
      FULL_MODE=true
      ALL_STACKS=true
      shift
      ;;
    --all-stacks)
      ALL_STACKS=true
      shift
      ;;
    --base)
      if [[ $# -lt 2 || "$2" == --* ]]; then
        echo "--base requires a git ref" >&2
        exit 2
      fi
      BASE_REF="$2"
      shift 2
      ;;
    --no-fail-fast)
      FAIL_FAST=false
      shift
      ;;
    --with-desktop-screenshots)
      WITH_DESKTOP_SCREENSHOTS=true
      shift
      ;;
    --with-linux-webkit)
      WITH_LINUX_WEBKIT=true
      shift
      ;;
    --with-android-smoke)
      WITH_ANDROID_SMOKE=true
      if [[ $# -ge 2 && "$2" != --* ]]; then
        ANDROID_DEVICE="$2"
        shift
      fi
      shift
      ;;
    -h|--help)
      sed -n '2,12p' "$0"
      exit 0
      ;;
    *)
      echo "Unknown option: $1 (see --help)" >&2
      exit 1
      ;;
  esac
done

# Auto-discover common macOS / Linux toolchains without requiring interactive shell rc.
if [[ -d "$HOME/.cargo/bin" ]]; then
  export PATH="$HOME/.cargo/bin:$PATH"
fi
if ! command -v node >/dev/null 2>&1 && [[ -d "$HOME/.nvm/versions/node" ]]; then
  LATEST_NODE_BIN="$(ls -1d "$HOME/.nvm/versions/node"/*/bin 2>/dev/null | sort -V | tail -n1 || true)"
  if [[ -n "$LATEST_NODE_BIN" ]]; then
    export PATH="$LATEST_NODE_BIN:$PATH"
  fi
fi
if ! command -v cmake >/dev/null 2>&1; then
  for sdk_dir in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}" "$HOME/Library/Android/sdk" "$HOME/Android/Sdk"; do
    if [[ -n "$sdk_dir" && -d "$sdk_dir/cmake" ]]; then
      LATEST_CMAKE_BIN="$(ls -1d "$sdk_dir/cmake"/*/bin 2>/dev/null | sort -V | tail -n1 || true)"
      if [[ -n "$LATEST_CMAKE_BIN" ]]; then
        export PATH="$LATEST_CMAKE_BIN:$PATH"
        break
      fi
    fi
  done
fi
if [[ -z "${JAVA_HOME:-}" && -d "/Applications/Android Studio.app/Contents/jbr/Contents/Home" ]]; then
  export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
fi
GRADLE_JVM_ARGS=()
if [[ -n "${JAVA_HOME:-}" ]]; then
  GRADLE_JVM_ARGS=(-Porg.gradle.java.installations.fromEnv=JAVA_HOME)
fi

# Share the same Gradle lock as scripts/fast-verify.sh so two Gradle builds never overlap.
GRADLE_LOCK_DIR="${TMPDIR:-/tmp}/lindo-gradle.lock"
acquire_gradle_lock() {
  local waited=0
  while ! mkdir "$GRADLE_LOCK_DIR" 2>/dev/null; do
    local holder
    holder="$(cat "$GRADLE_LOCK_DIR/pid" 2>/dev/null || true)"
    if [[ -n "$holder" ]] && ! kill -0 "$holder" 2>/dev/null; then
      rm -rf "$GRADLE_LOCK_DIR"
      continue
    fi
    if (( waited == 0 )); then
      echo "Another Lindo Gradle run (pid ${holder:-?}) is active; waiting for lock..."
    fi
    sleep 3
    waited=$(( waited + 3 ))
    if (( waited >= 900 )); then
      echo "ERROR: timed out waiting for Gradle lock at $GRADLE_LOCK_DIR" >&2
      return 1
    fi
  done
  echo $$ > "$GRADLE_LOCK_DIR/pid"
}
release_gradle_lock() {
  if [[ -f "$GRADLE_LOCK_DIR/pid" && "$(cat "$GRADLE_LOCK_DIR/pid" 2>/dev/null)" == "$$" ]]; then
    rm -rf "$GRADLE_LOCK_DIR"
  fi
}
trap release_gradle_lock EXIT

RESULTS=()
FAILED=0
TOTAL_START=$(date +%s)

print_summary() {
  local total_elapsed=$(( $(date +%s) - TOTAL_START ))
  echo ""
  echo "================================================================"
  echo "Lindo Pre-Release Acceptance Summary (${total_elapsed}s total)"
  echo "================================================================"
  for row in "${RESULTS[@]}"; do
    echo "  $row"
  done
  echo "================================================================"
}

run_gate() {
  local label="$1"
  shift
  local start_ts elapsed
  start_ts=$(date +%s)
  echo ""
  echo "================================================================"
  echo "[GATE] $label"
  echo "================================================================"
  if "$@"; then
    elapsed=$(( $(date +%s) - start_ts ))
    RESULTS+=("PASS  | ${elapsed}s | $label")
  else
    elapsed=$(( $(date +%s) - start_ts ))
    RESULTS+=("FAIL  | ${elapsed}s | $label")
    FAILED=1
    if [[ "$FAIL_FAST" == "true" ]]; then
      print_summary
      echo "RESULT: ABORTED FAST ON FIRST FAILURE — fix '$label' before tagging a release." >&2
      exit 1
    fi
  fi
}

skip_gate() {
  local label="$1"
  local reason="$2"
  RESULTS+=("SKIP  | 0s | $label ($reason)")
}

# ---- Resolve diff base ref & classify non-version-bump changes ---------------------------------
resolve_base_ref() {
  cd "$ROOT_DIR"
  if [[ -n "$BASE_REF" ]]; then
    echo "$BASE_REF"
    return 0
  fi
  local exact_tag prev_tag
  exact_tag="$(git describe --tags --exact-match --match 'v*' HEAD 2>/dev/null || true)"
  # Use `--merged HEAD` sorted by version so `--no-ff` merge commits on `main` still pick the
  # latest ancestor beta/release tag across ALL merge parents (e.g. v1.1.65-beta.4, not v1.1.64).
  prev_tag="$(git tag --merged HEAD --list 'v*' --sort=-version:refname | grep -Fxv "${exact_tag:-__none__}" | head -n1 || true)"
  if [[ -z "$prev_tag" ]]; then
    prev_tag="$(git tag --list 'v*' --sort=-version:refname | grep -Fxv "${exact_tag:-__none__}" | head -n1 || true)"
  fi
  echo "${prev_tag:-HEAD~1}"
}

DETECTED_BASE_REF="$(resolve_base_ref)"

# Outputs shell assignments:
#   DESKTOP_TS_CHANGED, DESKTOP_RUST_CHANGED, NATIVE_ECH_CHANGED, COMPOSE_CHANGED,
#   CHANGED_UNIT_TESTS (space-separated FQNs), CHANGED_DESKTOP_UI_TESTS (space-separated FQNs)
eval "$(python3 - "$ROOT_DIR" "$DETECTED_BASE_REF" "$ALL_STACKS" <<'PYDIFF'
import os, pathlib, re, shlex, subprocess, sys

root = pathlib.Path(sys.argv[1])
base_ref = sys.argv[2]
all_stacks = sys.argv[3] == "true"

def git_lines(*args):
    p = subprocess.run(["git", "-C", str(root), *args], capture_output=True, text=True)
    return [line.strip() for line in p.stdout.splitlines() if line.strip()] if p.returncode == 0 else []

changed = set()
if base_ref:
    changed.update(git_lines("diff", "--name-only", f"{base_ref}...HEAD"))
    changed.update(git_lines("diff", "--name-only", base_ref))
changed.update(git_lines("diff", "--name-only"))
changed.update(git_lines("diff", "--cached", "--name-only"))

# Ignore pure lockstep version-bump lines so a manifest bump alone does not force unrelated stacks.
VERSION_LINE_PATTERNS = {
    "desktop-tauri/package.json": re.compile(r'^\s*"version"\s*:\s*"[^"]+",?\s*$'),
    "desktop-tauri/src-tauri/tauri.conf.json": re.compile(r'^\s*"(version|bundleVersion)"\s*:\s*"[^"]+",?\s*$'),
    "desktop-tauri/src-tauri/Cargo.toml": re.compile(r'^\s*version\s*=\s*"[^"]+"\s*$'),
    "desktop-tauri/src-tauri/Cargo.lock": re.compile(r'^\s*version\s*=\s*"[^"]+"\s*$'),
    "desktop-tauri/src/lib/diagnostics.ts": re.compile(r'^\s*export const DESKTOP_APP_VERSION\s*=\s*"[^"]+";\s*$'),
    "composeApp/build.gradle.kts": re.compile(r'^\s*(versionCode\s*=\s*\d+|versionName\s*=\s*"[^"]+"|package(Build)?Version\s*=\s*"[^"]+")\s*$'),
    "composeApp/src/commonMain/kotlin/do_/linux/lindo/core/diagnostics/LinDoDiagnosticLogger.kt":
        re.compile(r'^\s*const val DEFAULT_APP_(VERSION_NAME:\s*String\s*=\s*"[^"]+"|BUILD:\s*Int\s*=\s*\d+)\s*$'),
}

def has_substantive_change(rel_path: str) -> bool:
    pat = VERSION_LINE_PATTERNS.get(rel_path)
    if pat is None:
        return True
    diffs = []
    for args in (["diff", "-U0", base_ref, "--", rel_path] if base_ref else [], ["diff", "-U0", "--", rel_path], ["diff", "--cached", "-U0", "--", rel_path]):
        if not args:
            continue
        p = subprocess.run(["git", "-C", str(root), *args], capture_output=True, text=True)
        if p.returncode == 0 and p.stdout:
            diffs.append(p.stdout)
    if not diffs:
        return False
    for text in diffs:
        for line in text.splitlines():
            if line.startswith(("+++", "---", "@@", "diff ", "index ")):
                continue
            if line.startswith(("+", "-")):
                body = line[1:]
                if not body.strip():
                    continue
                if not pat.match(body):
                    return True
    return False

substantive = {f for f in changed if has_substantive_change(f)}

desktop_ts = all_stacks or any(
    f.startswith("desktop-tauri/") and not f.startswith("desktop-tauri/src-tauri/")
    for f in substantive
)
desktop_rust = all_stacks or any(f.startswith("desktop-tauri/src-tauri/") for f in substantive)
native_ech = all_stacks or any(f.startswith("native-ech/") for f in substantive)
compose = all_stacks or any(
    f.startswith(("composeApp/", "buildSrc/", "gradle/")) or f in ("build.gradle.kts", "settings.gradle.kts", "gradle.properties")
    for f in substantive
)

def kt_path_to_fqn(prefix: str, rel: str) -> str:
    sub = rel[len(prefix):]
    if sub.endswith(".kt"):
        sub = sub[:-3]
    return sub.replace("/", ".")

unit_prefixes = (
    "composeApp/src/commonTest/kotlin/",
    "composeApp/src/androidUnitTest/kotlin/",
)
desktop_ui_prefix = "composeApp/src/desktopTest/kotlin/"

changed_unit = set()
changed_ui = set()

for f in substantive:
    for up in unit_prefixes:
        if f.startswith(up) and f.endswith("Test.kt") and (root / f).is_file():
            changed_unit.add(kt_path_to_fqn(up, f))
    if f.startswith(desktop_ui_prefix) and f.endswith("Test.kt") and (root / f).is_file():
        changed_ui.add(kt_path_to_fqn(desktop_ui_prefix, f))

# Also map modified production Kotlin stems, touched testTags, and touched custom Composable symbols
prod_stems = set()
touched_tags = set()
touched_composables = set()
COMMON_COMPOSE_CALLS = {
    "AnimatedContent", "AnimatedVisibility", "BasicTextField", "Box", "BoxWithConstraints",
    "Button", "Card", "Checkbox", "CircularProgressIndicator", "Column", "CompositionLocalProvider",
    "Crossfade", "Dialog", "Divider", "DropdownMenu", "DropdownMenuItem", "FilterChip",
    "FlowRow", "HorizontalDivider", "Icon", "IconButton", "Image", "LaunchedEffect",
    "LazyColumn", "LazyRow", "LinearProgressIndicator", "MaterialTheme", "ModalBottomSheet",
    "OutlinedButton", "OutlinedTextField", "Popup", "RadioButton", "Row", "Scaffold",
    "SelectionContainer", "Slider", "Spacer", "Surface", "Switch", "Tab", "TabRow",
    "Text", "TextButton", "TextField", "TooltipBox", "VerticalDivider",
}

def collect_kt_diff_signals(rel_path: str):
    p = subprocess.run(
        ["git", "-C", str(root), "diff", "-U0", base_ref, "--", rel_path] if base_ref else ["git", "-C", str(root), "diff", "-U0", "--", rel_path],
        capture_output=True, text=True,
    )
    diff_txt = p.stdout if p.returncode == 0 else ""
    for extra_args in (["diff", "-U0", "--", rel_path], ["diff", "--cached", "-U0", "--", rel_path]):
        p2 = subprocess.run(["git", "-C", str(root), *extra_args], capture_output=True, text=True)
        if p2.returncode == 0 and p2.stdout:
            diff_txt += "\n" + p2.stdout
    for line in diff_txt.splitlines():
        if not line.startswith(("+", "-")) or line.startswith(("+++", "---")):
            continue
        for m in re.finditer(r'testTag\(\s*"([^"]+)"\s*\)', line):
            touched_tags.add(m.group(1))
        for m in re.finditer(r'\b([A-Z][A-Za-z0-9_]{5,})\s*\(', line):
            sym = m.group(1)
            if sym not in COMMON_COMPOSE_CALLS and not sym.endswith(("Exception", "Error")):
                touched_composables.add(sym)

for f in substantive:
    if f.startswith("composeApp/src/") and "/kotlin/" in f and f.endswith(".kt") and "Test.kt" not in f:
        stem = pathlib.Path(f).stem.split(".")[0]
        if len(stem) >= 4 and stem not in ("Main", "MainActivity", "LinDoApp", "LinDoNetworkStack", "LinDoDiagnosticLogger"):
            prod_stems.add(stem.lower())
            try:
                for tm in re.finditer(r'testTag\(\s*"([^"]+)"\s*\)', (root / f).read_text(errors="ignore")):
                    touched_tags.add(tm.group(1))
            except OSError:
                pass
        collect_kt_diff_signals(f)

# Resolve indirect testTags defined inside touched custom Composable functions (e.g. LindoReaderMiniTimelinePill -> reader_mini_timeline)
if touched_composables:
    common_ui_dir = root / "composeApp/src/commonMain/kotlin"
    if common_ui_dir.is_dir():
        sym_pat = re.compile(r'\bfun\s+(' + "|".join(re.escape(s) for s in sorted(touched_composables)) + r')\b')
        for kp in common_ui_dir.rglob("*.kt"):
            try:
                txt = kp.read_text(errors="ignore")
            except OSError:
                continue
            for m in sym_pat.finditer(txt):
                window = txt[m.start():m.start() + 2400]
                for tm in re.finditer(r'testTag\(\s*"([^"]+)"\s*\)', window):
                    touched_tags.add(tm.group(1))

if prod_stems or touched_tags or touched_composables:
    for up in unit_prefixes:
        base_dir = root / up
        if base_dir.is_dir():
            for p in base_dir.rglob("*Test.kt"):
                name_low = p.stem.lower()
                if any(s in name_low for s in prod_stems):
                    changed_unit.add(kt_path_to_fqn(up, str(p.relative_to(root)).replace(os.sep, "/")))
    ui_dir = root / desktop_ui_prefix
    if ui_dir.is_dir():
        tag_literals = [f'"{t}"' for t in sorted(touched_tags)]
        comp_tokens = sorted(touched_composables)
        for p in ui_dir.rglob("*Test.kt"):
            rel_fqn = kt_path_to_fqn(desktop_ui_prefix, str(p.relative_to(root)).replace(os.sep, "/"))
            name_low = p.stem.lower()
            if any(s in name_low for s in prod_stems):
                changed_ui.add(rel_fqn)
                continue
            if tag_literals or comp_tokens:
                try:
                    test_txt = p.read_text(errors="ignore")
                except OSError:
                    continue
                if any(lit in test_txt for lit in tag_literals) or any(sym in test_txt for sym in comp_tokens):
                    changed_ui.add(rel_fqn)

if any(f.startswith("composeApp/src/commonMain/kotlin/do_/linux/lindo/ui/") for f in substantive):
    ui_invariant_fqn = "do_.linux.lindo.ui.UiLayoutInvariantsRegressionTest"
    if (root / "composeApp/src/desktopTest/kotlin/do_/linux/lindo/ui/UiLayoutInvariantsRegressionTest.kt").is_file():
        changed_ui.add(ui_invariant_fqn)

print(f"DESKTOP_TS_CHANGED={'true' if desktop_ts else 'false'}")
print(f"DESKTOP_RUST_CHANGED={'true' if desktop_rust else 'false'}")
print(f"NATIVE_ECH_CHANGED={'true' if native_ech else 'false'}")
print(f"COMPOSE_CHANGED={'true' if compose else 'false'}")
print(f"CHANGED_UNIT_TESTS={shlex.quote(' '.join(sorted(changed_unit)))}")
print(f"CHANGED_DESKTOP_UI_TESTS={shlex.quote(' '.join(sorted(changed_ui)))}")
PYDIFF
)"

echo "Pre-release scope: mode=$([[ "$FULL_MODE" == "true" ]] && echo full || echo smart-quick) failFast=$FAIL_FAST base=${DETECTED_BASE_REF} [desktopTs=$DESKTOP_TS_CHANGED desktopRust=$DESKTOP_RUST_CHANGED nativeEch=$NATIVE_ECH_CHANGED compose=$COMPOSE_CHANGED]"

check_manifest_versions() {
  cd "$ROOT_DIR"
  local pkg_ver tauri_ver cargo_ver lock_ver diag_ver gradle_ver gradle_code kt_ver kt_code
  pkg_ver=$(python3 -c "import json; print(json.load(open('desktop-tauri/package.json'))['version'])")
  tauri_ver=$(python3 -c "import json; print(json.load(open('desktop-tauri/src-tauri/tauri.conf.json'))['version'])")
  cargo_ver=$(grep -E '^version = "' desktop-tauri/src-tauri/Cargo.toml | head -n1 | sed -E 's/.*"([^"]+)".*/\1/')
  lock_ver=$(python3 -c "
import pathlib, re
txt = pathlib.Path('desktop-tauri/src-tauri/Cargo.lock').read_text()
m = re.search(r'\[\[package\]\]\s+name\s*=\s*\"lindo-desktop\"\s+version\s*=\s*\"([^\"]+)\"', txt)
print(m.group(1) if m else '')
")
  diag_ver=$(grep -E 'DESKTOP_APP_VERSION = "' desktop-tauri/src/lib/diagnostics.ts | head -n1 | sed -E 's/.*"([^"]+)".*/\1/')
  gradle_ver=$(grep -E 'versionName = "' composeApp/build.gradle.kts | head -n1 | sed -E 's/.*"([^"]+)".*/\1/')
  gradle_code=$(grep -E 'versionCode = ' composeApp/build.gradle.kts | head -n1 | sed -E 's/.*= *([0-9]+).*/\1/')
  kt_ver=$(grep -E 'DEFAULT_APP_VERSION_NAME: String = "' composeApp/src/commonMain/kotlin/do_/linux/lindo/core/diagnostics/LinDoDiagnosticLogger.kt | head -n1 | sed -E 's/.*"([^"]+)".*/\1/')
  kt_code=$(grep -E 'DEFAULT_APP_BUILD: Int = ' composeApp/src/commonMain/kotlin/do_/linux/lindo/core/diagnostics/LinDoDiagnosticLogger.kt | head -n1 | sed -E 's/.*= *([0-9]+).*/\1/')
  echo "Manifest versions: pkg=$pkg_ver tauri=$tauri_ver cargo=$cargo_ver cargoLock=$lock_ver diag=$diag_ver gradle=$gradle_ver(code=$gradle_code) kt=$kt_ver(code=$kt_code)"
  for v in "$tauri_ver" "$cargo_ver" "$lock_ver" "$diag_ver" "$gradle_ver" "$kt_ver"; do
    if [[ "$v" != "$pkg_ver" ]]; then
      echo "ERROR: Version mismatch across manifests ($v != $pkg_ver)" >&2
      return 1
    fi
  done
  if [[ "$gradle_code" != "$kt_code" ]]; then
    echo "ERROR: Android versionCode ($gradle_code) != DEFAULT_APP_BUILD ($kt_code)" >&2
    return 1
  fi
}

check_desktop_ts_typecheck() {
  cd "$ROOT_DIR/desktop-tauri" || return 1
  ./node_modules/.bin/tsc --noEmit || return 1
}

check_compose_compile_and_bytecode() {
  cd "$ROOT_DIR" || return 1
  acquire_gradle_lock || return 1
  local rc=0
  if [[ "$COMPOSE_CHANGED" == "true" ]]; then
    ./gradlew ${GRADLE_JVM_ARGS[@]+"${GRADLE_JVM_ARGS[@]}"} \
      --max-workers=2 \
      :composeApp:compileReleaseKotlinAndroid \
      :composeApp:compileDebugUnitTestKotlinAndroid \
      :composeApp:compileTestKotlinDesktop \
      --console=plain || rc=$?
  else
    ./gradlew ${GRADLE_JVM_ARGS[@]+"${GRADLE_JVM_ARGS[@]}"} \
      :composeApp:compileReleaseKotlinAndroid \
      --console=plain || rc=$?
  fi
  release_gradle_lock
  [[ $rc -eq 0 ]] || return $rc
  python3 "$ROOT_DIR/scripts/verify_android_bytecode.py" --skip-dex || return 1
}

check_linux_webkit_scripts() {
  cd "$ROOT_DIR" || return 1
  node --test \
    scripts/test-android-webview-bridge.mjs \
    scripts/test-desktop-webview-bridge.mjs \
    scripts/test-passive-session-expiry.mjs \
    scripts/test-web-verification-probe.mjs \
    scripts/test-web-login-session-probe.mjs || return 1
  bash -n scripts/test-linux-webkit.sh || return 1
  python3 -m py_compile scripts/fixtures/linux-webkit/run.py || return 1
  node --check scripts/fixtures/linux-webkit/journey.js || return 1
  node --check scripts/capture-desktop-ui-screenshots.mjs || return 1
  node --check scripts/verify-desktop-ui-layout.mjs || return 1
}

check_desktop_frontend() {
  cd "$ROOT_DIR/desktop-tauri" || return 1
  ./node_modules/.bin/vite build || return 1
  if [[ "$FULL_MODE" == "true" || -z "${DETECTED_BASE_REF:-}" ]]; then
    ./node_modules/.bin/vitest run --maxWorkers 2 --testTimeout 15000 || return 1
  else
    ./node_modules/.bin/vitest run --changed "$DETECTED_BASE_REF" --passWithNoTests --maxWorkers 2 --testTimeout 15000 || return 1
  fi
}

check_desktop_rust() {
  cd "$ROOT_DIR/desktop-tauri/src-tauri" || return 1
  cargo test --locked --lib || return 1
}

check_native_ech_rust() {
  cd "$ROOT_DIR/native-ech" || return 1
  cargo test --locked || return 1
}

summarize_junit_files() {
  python3 - "$@" <<'PYJUNIT'
import glob, os, sys, xml.etree.ElementTree as ET
label, results_dir, classes = sys.argv[1], sys.argv[2], sys.argv[3:]
if classes:
    files = [os.path.join(results_dir, f"TEST-{c}.xml") for c in classes if os.path.isfile(os.path.join(results_dir, f"TEST-{c}.xml"))]
else:
    files = sorted(glob.glob(os.path.join(results_dir, "TEST-*.xml")))
t = f = e = k = 0
for path in files:
    root = ET.parse(path).getroot()
    t += int(root.get("tests", 0)); f += int(root.get("failures", 0))
    e += int(root.get("errors", 0)); k += int(root.get("skipped", 0))
print("[junit] %s: %d suites, %d tests, %d passed, %d failures, %d errors, %d skipped" % (
    label, len(files), t, t - f - e - k, f, e, k))
sys.exit(1 if (f or e or not files) else 0)
PYJUNIT
}

check_android_unit() {
  cd "$ROOT_DIR" || return 1
  acquire_gradle_lock || return 1
  local rc=0
  local unit_classes=()
  if [[ "$FULL_MODE" == "true" ]]; then
    ./gradlew ${GRADLE_JVM_ARGS[@]+"${GRADLE_JVM_ARGS[@]}"} :composeApp:testDebugUnitTest --console=plain || rc=$?
  else
    unit_classes=("do_.linux.lindo.core.update.AppUpdateManagerTest")
    local extra
    if [[ -n "${CHANGED_UNIT_TESTS:-}" ]]; then
      for extra in $CHANGED_UNIT_TESTS; do
        local seen=false existing
        for existing in "${unit_classes[@]}"; do
          if [[ "$existing" == "$extra" ]]; then seen=true; break; fi
        done
        if [[ "$seen" == "false" ]]; then unit_classes+=("$extra"); fi
      done
    else
      unit_classes+=(
        "do_.linux.lindo.TopicLastViewedFloorStoreTest"
        "do_.linux.lindo.EchRecoveryAndWebViewPolicyTest"
        "do_.linux.lindo.V1165FeaturesUnitTest"
      )
    fi
    local args=()
    for extra in "${unit_classes[@]}"; do
      args+=(--tests "$extra")
    done
    echo "Running targeted unit suites (${#unit_classes[@]}): ${unit_classes[*]}"
    ./gradlew ${GRADLE_JVM_ARGS[@]+"${GRADLE_JVM_ARGS[@]}"} :composeApp:testDebugUnitTest "${args[@]}" --console=plain || rc=$?
  fi
  release_gradle_lock
  [[ $rc -eq 0 ]] || return $rc
  summarize_junit_files "testDebugUnitTest" "$ROOT_DIR/composeApp/build/test-results/testDebugUnitTest" ${unit_classes[@]+"${unit_classes[@]}"} || return 1
}

check_compose_ui_e2e() {
  cd "$ROOT_DIR" || return 1
  acquire_gradle_lock || return 1
  local rc=0
  local ui_classes=()
  # Whenever Compose production code (`composeApp/src/commonMain/` or `desktopMain/`) changes before a release,
  # run ALL desktopTest-defined UI suites (still 100% deduplicating commonTest!) so zero cross-screen regressions
  # inside monolithic shared files (`LinDoApp.kt`, `LinDoNetworkStack.kt`) can ever slip past local pre-release into CI.
  local run_all_desktop_ui=false
  if [[ "$FULL_MODE" == "true" ]]; then
    run_all_desktop_ui=true
  fi
  if [[ "$run_all_desktop_ui" == "true" ]]; then
    # Run ONLY desktopTest-defined suites so commonTest is NEVER duplicated after testDebugUnitTest!
    while IFS= read -r cls; do
      [[ -n "$cls" ]] && ui_classes+=("$cls")
    done < <(
      python3 - "$ROOT_DIR/composeApp/src/desktopTest/kotlin" <<'PYUITESTS'
import pathlib, sys
base = pathlib.Path(sys.argv[1])
for p in sorted(base.rglob("*Test.kt")):
    rel = str(p.relative_to(base))[:-3].replace("/", ".")
    print(rel)
PYUITESTS
    )
    echo "Running all ${#ui_classes[@]} desktopTest-only UI suites (commonTest deduplicated; full mode)..."
  else
    if [[ -n "${CHANGED_DESKTOP_UI_TESTS:-}" ]]; then
      local extra
      for extra in $CHANGED_DESKTOP_UI_TESTS; do
        local seen=false existing
        for existing in "${ui_classes[@]+"${ui_classes[@]}"}"; do
          if [[ "$existing" == "$extra" ]]; then seen=true; break; fi
        done
        if [[ "$seen" == "false" ]]; then ui_classes+=("$extra"); fi
      done
    else
      ui_classes=(
        "do_.linux.lindo.ui.UiLayoutInvariantsRegressionTest"
        "do_.linux.lindo.ui.VerificationModalLoginLayoutTest"
        "do_.linux.lindo.ui.NotificationJumpAndSessionExpiryTest"
        "do_.linux.lindo.ui.AccountSettingsRegressionTest"
      )
    fi
    echo "Running targeted Compose UI suites (${#ui_classes[@]}): ${ui_classes[*]}"
  fi
  local args=()
  local cls
  for cls in "${ui_classes[@]}"; do
    args+=(--tests "$cls")
  done
  ./gradlew ${GRADLE_JVM_ARGS[@]+"${GRADLE_JVM_ARGS[@]}"} :composeApp:desktopTest "${args[@]}" --console=plain || rc=$?
  release_gradle_lock
  [[ $rc -eq 0 ]] || return $rc
  summarize_junit_files "desktopTest" "$ROOT_DIR/composeApp/build/test-results/desktopTest" "${ui_classes[@]}" || return 1
}

# ---- Phase 1: Fast Manifest + Compile + Static Bytecode Gates (~15-30s, fail-fast) -------------
run_gate "Cross-platform manifest version consistency (incl. Cargo.lock)" check_manifest_versions
run_gate "Desktop TypeScript typecheck (tsc --noEmit)" check_desktop_ts_typecheck
run_gate "Compose Kotlin compile + Android 64KB/DEX D8 bytecode check" check_compose_compile_and_bytecode
run_gate "WebView bridge & verification probe JS contract tests" check_linux_webkit_scripts

# ---- Phase 2: Diff-Scoped Test Suites (CI release.yml runs full 4-OS regression before publish) -
if [[ "$DESKTOP_TS_CHANGED" == "true" ]]; then
  run_gate "Desktop Vite production build + Vitest suite" check_desktop_frontend
  run_gate "Desktop UI real-browser layout & overflow invariants (Chrome CDP)" node "$ROOT_DIR/scripts/verify-desktop-ui-layout.mjs"
else
  skip_gate "Desktop Vite production build + Vitest suite" "no non-version changes since $DETECTED_BASE_REF"
fi

if [[ "$DESKTOP_RUST_CHANGED" == "true" ]]; then
  run_gate "Desktop Rust unit tests (cargo test --locked --lib)" check_desktop_rust
else
  skip_gate "Desktop Rust unit tests (cargo test --locked --lib)" "no non-version changes since $DETECTED_BASE_REF"
fi

if [[ "$NATIVE_ECH_CHANGED" == "true" ]]; then
  run_gate "native-ech Rust gateway tests (cargo test --locked)" check_native_ech_rust
else
  skip_gate "native-ech Rust gateway tests (cargo test --locked)" "no non-version changes since $DETECTED_BASE_REF"
fi

if [[ "$COMPOSE_CHANGED" == "true" ]]; then
  run_gate "Android JVM unit tests (:composeApp:testDebugUnitTest)" check_android_unit
  run_gate "Compose Desktop UI regressions (:composeApp:desktopTest, commonTest deduplicated)" check_compose_ui_e2e
else
  # Always run the 1-second AppUpdateManagerTest version-manifest contract when only version bumped
  CHANGED_UNIT_TESTS=""
  run_gate "Android JVM manifest smoke (:composeApp:testDebugUnitTest)" check_android_unit
  skip_gate "Compose Desktop UI regressions (:composeApp:desktopTest)" "no non-version Compose changes since $DETECTED_BASE_REF"
fi

if [[ "$WITH_DESKTOP_SCREENSHOTS" == "true" ]]; then
  run_gate "Desktop UI Retina screenshots (Chrome CDP)" node "$ROOT_DIR/scripts/capture-desktop-ui-screenshots.mjs"
fi

if [[ "$WITH_LINUX_WEBKIT" == "true" ]]; then
  run_gate "Real Ubuntu 26.04 WebKitGTK Docker regression" "$ROOT_DIR/scripts/test-linux-webkit.sh"
fi

if [[ "$WITH_ANDROID_SMOKE" == "true" ]]; then
  if [[ -n "$ANDROID_DEVICE" ]]; then
    run_gate "Android real-device UIAutomator smoke ($ANDROID_DEVICE)" python3 "$ROOT_DIR/scripts/android-ui-smoke.py" --device "$ANDROID_DEVICE"
  else
    run_gate "Android real-device UIAutomator smoke" python3 "$ROOT_DIR/scripts/android-ui-smoke.py"
  fi
fi

print_summary

if [[ "$FAILED" -ne 0 ]]; then
  echo "RESULT: FAILED — fix the failed gates before tagging a release." >&2
  exit 1
fi
echo "RESULT: ALL PRE-RELEASE GATES PASSED — safe to cut release (GitHub Actions release.yml enforces full 4-OS regression)."
