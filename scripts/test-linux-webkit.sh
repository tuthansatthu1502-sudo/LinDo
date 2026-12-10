#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
dist="$root/desktop-tauri/dist"
fixtures="$root/scripts/fixtures/linux-webkit"
artifacts="${LINDO_UI_SCREENSHOT_DIR:-$root/build/ui-verify/linux-webkit}"
if [[ ! -f "$dist/index.html" ]]; then
  echo 'Build the desktop frontend with pnpm --dir desktop-tauri build first.' >&2
  exit 1
fi
mkdir -p "$artifacts"
chmod 0777 "$artifacts"
image=lindo-local-gtk-regression:26.04
docker build -t "$image" "$fixtures"
# WebKit's nested sandbox needs user namespaces that Docker restricts. Run only
# the local fixture, as a non-root user without network, capabilities or writable source mounts.
docker run --rm --network none --cap-drop ALL --security-opt no-new-privileges \
  --user 1000:1000 --shm-size=512m --env HOME=/tmp \
  --env UI_SCREENSHOT_DIR=/artifacts \
  --env WEBKIT_DISABLE_SANDBOX_THIS_IS_DANGEROUS=1 \
  --env WEBKIT_DISABLE_DMABUF_RENDERER=1 --env LIBGL_ALWAYS_SOFTWARE=1 \
  --volume "$dist:/site:ro" --volume "$fixtures:/fixtures:ro" \
  --volume "$artifacts:/artifacts:rw" \
  --volume "$root/desktop-tauri/src-tauri/src/platform_bridge.rs:/src/platform_bridge.rs:ro" \
  "$image" dbus-run-session -- xvfb-run -a -s '-screen 0 1440x1000x24' \
  /usr/bin/python3 /fixtures/run.py
echo "Linux WebKitGTK verification screenshots written to: $artifacts"
ls -la "$artifacts"/*.png 2>/dev/null || true
