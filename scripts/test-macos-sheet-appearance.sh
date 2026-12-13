#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
xcrun clang -fobjc-arc -Wno-deprecated-declarations \
  desktop-tauri/src-tauri/native/macos_webkit_bridge.m scripts/fixtures/macos/sheet-appearance.m \
  -framework Cocoa -framework WebKit -framework Security -framework Network -framework CFNetwork \
  -framework SystemConfiguration \
  -o "$scratch/sheet-appearance"
"$scratch/sheet-appearance"
