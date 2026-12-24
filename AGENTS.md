# AGENTS.md — Lindo repository rules for AI agents and swarm workers

These rules are loaded automatically in every new chat, subagent and `/swarm` worker. Follow them without being reminded.

## 1. Mandatory two-tier verification

| Tier | When | Command | Time |
| --- | --- | --- | --- |
| **Fast** | every routine edit and every `dl` preview build | `scripts/fast-verify.sh …` | ~20 s – 2 min |
| **Pre-release** | right before cutting a formal Beta / Release tag (`v*`) | `scripts/pre-release-check.sh` | ~60 – 90 s |

Pre-release gate design (`scripts/pre-release-check.sh`):

- **Compile & bytecode first + fail-fast:** runs 7-manifest + `Cargo.lock` version check → `tsc --noEmit` → Kotlin Release/Test compile + `verify_android_bytecode.py --skip-dex` → JS WebView probe tests first (~20–30 s) and aborts immediately on the first failing gate.
- **Diff-scoped & deduplicated:** ignores pure version-bump lines when detecting changed stacks (skipping `vite build + vitest` or `cargo test` when untouched since the previous `v*` tag), runs core smoke + changed/affected test suites by default, and **never** re-runs `commonTest` inside `:composeApp:desktopTest`. GitHub Actions `.github/workflows/release.yml` enforces the full 4-OS parallel regression matrix before `publish-release` (pass `--full` only when you explicitly need an exhaustive local run).

Fast tier cheat sheet (pick the narrowest scope that covers your change):

- Desktop frontend only: `scripts/fast-verify.sh --desktop-ts-only` (`tsc --noEmit` + `vitest`, ~20 s; add `--with-vite-build` if you touched build config).
- Desktop UI / CSS / layout changes: `scripts/fast-verify.sh --desktop-ts-only --with-ui-layout` (builds `dist/` and audits multi-viewport real-browser DOM geometry via Chrome CDP; Vitest/jsdom has no layout engine).
- Desktop frontend + Rust: `scripts/fast-verify.sh --desktop-only`.
- Compose / Android: `scripts/fast-verify.sh --compose-only --ui-tests <ChangedUiTestClass>[,<Another>]`.
- Packaging an APK: add `--apk <path-to.apk>` so the D8 register-truncation scan runs on the exact artifact you will ship.
- Everything at once (default, no flags): Desktop TS → Desktop Rust → `testDebugUnitTest` → bytecode gate (~2 min when the Android unit tests really execute; ~30 s when Gradle restores them from cache).
- Gradle caching is on: each `[junit]` line states whether the tests were `executed` or restored `FROM-CACHE`/`UP-TO-DATE`; pass `--fresh` to force a real run when you need to prove it.

**Forbidden during routine iteration** (only if the user explicitly asks): running the unfiltered `:composeApp:desktopTest` or `scripts/pre-release-check.sh --full`, or cold-booting an Android emulator. The static gate `scripts/verify_android_bytecode.py` already catches the D8/ART `VerifyError` class of bugs without a device.

Always report exact fresh counts (JUnit XML / vitest / cargo) from the commands you actually ran; never quote old numbers.

## 2. Toolchain and concurrency

- **NEVER run two `./gradlew` commands at the same time** — not in parallel tool calls and not across sibling agents. `fast-verify.sh` and `pre-release-check.sh` serialise themselves with a shared lock; raw Gradle calls do not.
- macOS paths (the scripts auto-discover these, set them yourself for raw commands):
  - `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"`
  - Node: latest `~/.nvm/versions/node/*/bin`; Rust: `~/.cargo/bin`.
- Version manifests move in lockstep and are checked by `pre-release-check.sh`: `desktop-tauri/package.json`, `desktop-tauri/src-tauri/tauri.conf.json`, `desktop-tauri/src-tauri/Cargo.toml` (plus `Cargo.lock`), `DESKTOP_APP_VERSION` in `desktop-tauri/src/lib/diagnostics.ts` (keep that exact literal line), `composeApp/build.gradle.kts` (`versionName` / `versionCode`) and `DEFAULT_APP_VERSION_NAME` / `DEFAULT_APP_BUILD` in `LinDoDiagnosticLogger.kt`.
- **Preview builds must not touch those manifests.** Override at build time instead:
  - Android: `./gradlew :composeApp:assembleRelease -PlindoAppIdSuffix=.preview -PlindoAppLabel="Lindo 内测" -PlindoVersionCode=<N> -PlindoVersionName=<x.y.z-preview.YYYYMMDD.HHMM>`
  - macOS: `tauri build --target <aarch64|x86_64>-apple-darwin --bundles app --config '{"version":"<x.y.z>","build":{"beforeBuildCommand":"npm run build"},"bundle":{"macOS":{"bundleVersion":"<digits.YYYYMMDD.HHMM>"}}}' -- --locked`, then ad-hoc `codesign --force --deep --sign -` and package with `scripts/build_macos_dmg.py`.
- Only one agent edits a given file at a time; split work by directory (`composeApp/`, `desktop-tauri/src/`, `desktop-tauri/src-tauri/`).

## 3. Git branching, PR integration & release workflow

- **`main` is the single source of truth for formal releases:** `main` must always track the latest published formal release (plus merged `website/` or documentation updates). Never leave a published formal release stranded on a side branch.
- **Use one branch per Beta version.** After a formal release, start the next development cycle directly on `release/vX.Y.Z-beta.1` from up-to-date `main`. Default to the next patch version unless the user specifies another target. For example, after `v1.1.67` use `release/v1.1.68-beta.1`.
- **Keep all features, fixes and optimizations for that Beta together.** Reuse the active unpublished Beta branch. After Beta N is tagged, branch directly from that tag for Beta N+1. Check local and remote branches and tags first. Preserve uncommitted work when renaming an existing branch. Do not create per-feature branches or use AI tool names.
- **Pre-release / Beta flow (`vX.Y.Z-beta.N`, `vX.Y.Z-rc.N`).** Branch creation alone does not change version manifests or authorize a release. Keep Beta snapshots off `main` until stabilized. When asked to publish, align the manifests and pass `scripts/pre-release-check.sh` before tagging the release branch.
- **Formal release flow (`vX.Y.Z`, no `-beta` / `-rc` suffix) — merge to `main` FIRST, then tag on `main`:**
  1. Align all lockstep version manifests to `X.Y.Z` (and Android `versionCode`) and pass `scripts/pre-release-check.sh`.
  2. **Merge into `main` first** (`git checkout main && git pull --ff-only && git merge --no-ff <release-branch>`) and push `main` (`git push origin main`).
  3. **Cut the formal `vX.Y.Z` tag directly on `main`'s `HEAD`** (`git tag -a vX.Y.Z -m "..."`) and push the tag (`git push origin vX.Y.Z`). **Never** cut a formal `vX.Y.Z` tag on a side branch.
- **External GitHub Pull Requests:** never copy-paste contributor diffs and manually close a PR. Preserve contributor authorship and immediate GitHub `MERGED` status — when integrating a PR into an active `release/...` branch, push the pre-merge `release/...` base to `origin` first, retarget the PR base via `gh api -X PATCH repos/lucaslus/LinDo/pulls/<N> -f base="release/..."`, resolve conflicts via `git merge --no-ff <pr-head-sha>`, and push `release/...` so GitHub immediately marks the PR `MERGED`.

## 4. DL preview portal (SSH host `dmit:/var/www/dl/`, alias `dmit` / `dmit-lucaslus`)

- **Homepage & asset permissions (`index.html`, `categories.json`):**
  - When *only* uploading preview packages (`Lindo-*`) or updating `assets/lindo-feedback/` / `assets/lindo-skill/`, leave `/var/www/dl/index.html`, `sw.js`, and `manifest.webmanifest` untouched and verify their SHA-256 stays unchanged.
  - Editing `/var/www/dl/index.html` and `/var/www/dl/categories.json` **is explicitly authorized** whenever updating the DL homepage layout, announcements, invite cards, or featured entries: back up the existing file to `/tmp/` first, keep existing tabs (`#feedback`, `#skill`), `catalog.json` loading, and PWA setup intact, upload via temp file + `chmod 644` + atomic replace (`mv -f` / `os.replace`), then verify SHA-256 and HTTP 200. (Keep `sw.js` and `manifest.webmanifest` untouched unless PWA caching/manifest changes are specifically needed.)
- Upload `Lindo-*` packages with `chmod 644`; verify size and SHA-256 locally before and remotely after upload.
- Back up `/var/www/dl/categories.json` to `/tmp/` first, update `categories[id="lindo"].featured` / `invites` / `stable_link` as needed atomically (write a temp file, then `os.replace`). Keep `\n` in card `meta` as real newlines.
- Run `/usr/local/sbin/dmit-dl-scan`, then verify with `curl`: portal HTTP 200 (with `index.html` hash unchanged if untouched, or matching the uploaded file when intentionally updated), `catalog.json` lists the new entries/files with exact sizes and digests, and `curl -sSI` on every new download URL returns 200 with the exact `content-length`.
- Remove a broken package from the portal as soon as it is known bad.

## 5. Hard-won architecture and UI guardrails

- **Desktop (React/Tauri):** never leave a permanent `transform` or `contain: layout|paint` on idle split-pane wrappers (`.lindo-split-pane-inner`, `ComposerModal` roots). They become the containing block for `position: fixed` descendants and squash or clip modals, popovers and the selection-quote pill. Portal fixed overlays to `document.body`.
- Never put `.lindo-reader-glass` (a 38 px pill-button utility) on multi-row popovers or containers; give them their own card surface with `height: auto`.
- Floating pills that must stay on one line need `whitespace-nowrap w-max`.
- Multi-column CSS grids & compact pill rows: never append a full-width bar into a multi-column grid (e.g. `@xl:grid-cols-[minmax(0,1fr)_auto]`) without explicit `col-span-full` or placing it outside the grid; every fixed-row pill/grid button must carry `min-w-0 overflow-hidden` with `shrink-0` icons and `truncate` labels so content can never bleed outside button borders. Run `node scripts/verify-desktop-ui-layout.mjs --self-test` if modifying the layout gate.
- **Android / Compose:** keep each `@Composable` under ~60 KB of JVM bytecode and well below 200 DEX registers. AGP's D8 corrupts methods with ≥ 256 registers, which compiles and passes every JVM test but throws `VerifyError` on real devices (this crashed every topic open on Android 16 in build 163). `scripts/verify_android_bytecode.py` fails the build at JVM `code_length >= 62,500` and on any D8 register corruption in the APK; extract sub-composables instead of ignoring it. If it ever needs proving, `scripts/verify_android_bytecode.py --self-test`.
- Search, tag-search and other background reads must use `Discourse-Background: true`, stay 429-safe, cache, and fail silently — never trigger a foreground Cloudflare verification.
- **Never commit, push, tag, publish a GitHub Release, or upload to any server (other than the DL portal flow above) unless the user explicitly asks for it.**

## 6. Domain modeling & test design (Light DDD + BDD + targeted TDD)

- **Architecture — Light DDD (pure domain state machines over WebView monoliths):** Model core cross-platform domains (Challenge/Clearance & Routing, Session/Auth & `_t` rotation, ScreenTrack reading sync) as pure, I/O-free state machines with explicit input events and output actions/commands. Keep platform WebViews (`WKWebView`, `WebView2`, `WebKitGTK`, Android `WebView`) and UI layers as thin adapters rather than growing monolithic glue (`bridge.rs`, `MainActivity.kt`, `LinDoNetworkStack.kt`) with duplicated per-platform policies.
- **Testing — BDD behavioral contracts + targeted TDD:**
  - **BDD for product & workflow behavior:** test end-to-end state-machine scenarios and core business invariants (*Given* context/history → *When* user/network/WebView event sequence arrives → *Then* observable actions/state transitions occur) through public boundaries or fake adapter ports so internal refactoring never requires rewriting tests.
  - **Targeted TDD only for deterministic algorithms & wire protocols:** reserve TDD for pure parsers, cryptography, DNS/DoH wire codecs, ECH config validation, static bytecode/layout analyzers, and data migrations — not exploratory UI or policy tuning.
- **Hard anti-bloat guardrails:**
  - **No change-detector helper tests or source-string assertions:** do not extract trivial one-off `if/else` boolean helpers solely to mirror their truth tables in unit tests, and **never** assert on raw source or injected script substrings (e.g. `assert!(script.contains(...))`). Every new test must protect a real user-visible scenario or invariant that would silently regress without it.
  - **Never blindly rewrite a failing test to turn CI green:** when an existing test fails, determine first whether a real behavioral contract regressed (fix the code) or whether the old test was coupled to obsolete internal implementation details (delete the brittle assertion and replace it with a higher-level BDD scenario test if needed).
  - **Organize tests by domain capability, never by version buckets:** maintain clean domain suites (`auth`, `verify`, `routing`, `screentrack`, etc.); never create new `V11xx...RegressionTest` or `WaveN...Test` version-dump test files.
