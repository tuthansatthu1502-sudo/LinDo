<p align="center">
  <img src="website/public/icon-192.png" width="88" height="88" alt="LinDo Icon" />
</p>
<h1 align="center">LinDo</h1>
<p align="center">Third-party client for LINUX DO across Android, macOS, Windows, and Linux — with native HarmonyOS NEXT currently rolling out via Huawei AppTest invitations.</p>
<p align="center">
  <a href="README.md">简体中文</a> · <strong>English</strong>
</p>
<p align="center">
  <a href="https://lucaslus.github.io/LinDo/">Website</a> ·
  <a href="#downloads">Downloads</a> ·
  <a href="https://lucaslus.github.io/LinDo/docs/features/">Features</a> ·
  <a href="https://lucaslus.github.io/LinDo/docs/verification/">Verification Guide</a> ·
  <a href="https://linux.do/t/topic/3374964">HarmonyOS AppTest</a> ·
  <a href="https://linux.do/">LINUX DO Community</a>
</p>
<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="website/public/shots/v1.1.62/desktop-dark.webp">
    <source media="(prefers-color-scheme: light)" srcset="website/public/shots/v1.1.62/desktop-light.webp">
    <img src="website/public/shots/v1.1.62/desktop-light.webp" width="31.4%" alt="macOS split view showing topic list and main post">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="website/public/shots/v1.1.62/phone-dark.webp">
    <source media="(prefers-color-scheme: light)" srcset="website/public/shots/v1.1.62/phone-light.webp">
    <img src="website/public/shots/v1.1.62/phone-light.webp" width="9.59%" alt="Android phone portrait reader">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="website/public/shots/v1.1.62/fold-dark.webp">
    <source media="(prefers-color-scheme: light)" srcset="website/public/shots/v1.1.62/fold-light.webp">
    <img src="website/public/shots/v1.1.62/fold-light.webp" width="20%" alt="Foldable inner display split-pane view">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="website/public/shots/v1.1.62/tablet-dark.webp">
    <source media="(prefers-color-scheme: light)" srcset="website/public/shots/v1.1.62/tablet-light.webp">
    <img src="website/public/shots/v1.1.62/tablet-light.webp" width="33.25%" alt="Android tablet landscape split view">
  </picture>
</p>

## Downloads

[![Latest Release](https://img.shields.io/github/v/release/lucaslus/LinDo?label=Latest&color=2ea043)](https://github.com/lucaslus/LinDo/releases/latest)　[![License](https://img.shields.io/badge/License-GPL--3.0-blue.svg)](LICENSE)　[Website Download Hub](https://lucaslus.github.io/LinDo/#download)　·　[GitHub Releases](https://github.com/lucaslus/LinDo/releases/latest)　·　[SHA256SUMS.txt](https://github.com/lucaslus/LinDo/releases/latest/download/SHA256SUMS.txt)

| Platform | Formats & Architectures | Status |
| :--- | :--- | :--- |
| **Android** | APK · arm64 (Android 7.0+) | Stable · [Latest Release](https://github.com/lucaslus/LinDo/releases/latest) |
| **Windows** | Installer `-setup.exe` · MSI (x64 / arm64, Win 10/11) | Stable · [Latest Release](https://github.com/lucaslus/LinDo/releases/latest) |
| **macOS** | Apple Silicon DMG · Intel DMG (macOS 11+) | Stable · [Latest Release](https://github.com/lucaslus/LinDo/releases/latest) |
| **Linux** | AppImage · DEB · RPM (x86_64 / arm64) | Stable · [Latest Release](https://github.com/lucaslus/LinDo/releases/latest) |
| **HarmonyOS NEXT** | Native client (Phone / Foldable / Tablet / PC) | **AppTest invites rolling out** · [Sign-up Thread](https://linux.do/t/topic/3374964) |

> [!IMPORTANT]
> **macOS first-launch warning ("Apple could not verify Lindo")**: GitHub Actions builds are not notarized with a paid Apple Developer account yet. Click **Done** (do not move to Trash), then go to **System Settings → Privacy & Security → Open Anyway**, or run:
> ```sh
> xattr -cr /Applications/Lindo.app
> ```
> Only needed on the first install; in-app updates will not prompt again.

Arch Linux / Omarchy users can build locally via [`packaging/arch/PKGBUILD`](packaging/arch/PKGBUILD).

## Highlights

- **Direct Connection & Force-Direct Mode**: Built-in encrypted DNS (DoH) and ECH work directly on many networks. If a shared proxy/TUN IP triggers repeated Cloudflare loops, switch to **Force Direct** in Network Settings to bypass the proxy.
- **Cross-Platform App Icons & 4 Office Disguises**: Switch between mascot expressions and **4 discreet office-style disguise icons** across Android and desktop.
- **Seamless Reading & Pinned Topics**: Resume threads where you left off, jump to quoted posts and back, pin long threads to a local-only drawer, and paste topic links straight into search.
- **Foldables, Tablets & Desktop Split-Pane**: Single column when folded, adjustable side-by-side layout when unfolded or on landscape tablets, plus collapsible panes on desktop.
- **Chat & Attachments**: Drag-and-drop or paste images and files, recover pending uploads after verification interruptions, and archive direct messages.
- **Cross-Device Login**: Generate one-time QR codes or passphrases from a signed-in device — scan on mobile, import screenshots or paste on desktop.
- **Privacy & Zero Telemetry**: Credentials and reading progress stay local on your device. No relay backend and no analytics SDKs. Every release ships with `SHA256SUMS.txt`.

## HarmonyOS NEXT Progress

The native HarmonyOS NEXT client (branch `feat/harmony-app`) supports phones, foldables, tablets, and PC/2-in-1 devices. Builds are distributed in batches through **Huawei AppTest** rather than direct GitHub Release packages:

- **New testers**: Reply in the [AppTest sign-up thread](https://linux.do/t/topic/3374964) to request an invite link, open it in a HarmonyOS browser, and install via the official **AppTest** app.
- **Existing testers**: Open **AppTest** and update **Lindo** in place.

## Repository Layout

| Directory | Responsibility |
| --- | --- |
| [`composeApp/`](composeApp) | Android client, shared Kotlin Multiplatform code & tests |
| [`desktop-tauri/`](desktop-tauri) | macOS, Windows, and Linux desktop client (Tauri 2 + Rust + React) |
| [`website/`](website) | Official website & docs (Next.js + Nextra) |

## Building Locally

### Desktop (Tauri 2)

Requires Node.js 22+, pnpm 10+, and Rust stable.

```sh
cd desktop-tauri
pnpm install
pnpm tauri dev
pnpm tauri build
```

### Android

Requires JDK 21 and Android SDK.

```sh
./gradlew :composeApp:assembleDebug
./gradlew :composeApp:testDebugUnitTest :composeApp:desktopTest
```

## Contributing

Bug reports, feature ideas, and pull requests are welcome! Export sanitized logs from **Profile → Diagnostics** (cookies and tokens are stripped automatically) when filing a [bug report](https://github.com/lucaslus/LinDo/issues/new?template=bug_report.yml).

## License

Licensed under [GNU General Public License v3.0 (GPL-3.0)](LICENSE). Community trademarks and screenshot content belong to their respective owners.
