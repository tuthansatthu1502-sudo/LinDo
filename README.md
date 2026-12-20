<p align="center">
  <img src="website/public/icon-192.png" width="88" height="88" alt="LinDo 图标" />
</p>
<h1 align="center">LinDo</h1>
<p align="center">LINUX DO 第三方客户端，支持 Android、macOS、Windows、Linux；鸿蒙 NEXT 原生版已在华为 AppTest 陆续邀请内测。</p>
<p align="center">
  <strong>简体中文</strong> · <a href="README.en.md">English</a>
</p>
<p align="center">
  <a href="https://lucaslus.github.io/LinDo/">官网</a> ·
  <a href="#下载安装">下载安装</a> ·
  <a href="https://lucaslus.github.io/LinDo/docs/features/">功能介绍</a> ·
  <a href="https://lucaslus.github.io/LinDo/docs/verification/">站点验证</a> ·
  <a href="https://linux.do/t/topic/3374964">鸿蒙 AppTest 预约</a> ·
  <a href="https://linux.do/">LINUX DO 社区</a>
</p>
<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="website/public/shots/v1.1.62/desktop-dark.webp">
    <source media="(prefers-color-scheme: light)" srcset="website/public/shots/v1.1.62/desktop-light.webp">
    <img src="website/public/shots/v1.1.62/desktop-light.webp" width="31.4%" alt="macOS 窗口并排显示开源推广列表和 LinDo 开源主帖">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="website/public/shots/v1.1.62/phone-dark.webp">
    <source media="(prefers-color-scheme: light)" srcset="website/public/shots/v1.1.62/phone-light.webp">
    <img src="website/public/shots/v1.1.62/phone-light.webp" width="9.59%" alt="Android 手机竖屏阅读 LinDo 开源主帖">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="website/public/shots/v1.1.62/fold-dark.webp">
    <source media="(prefers-color-scheme: light)" srcset="website/public/shots/v1.1.62/fold-light.webp">
    <img src="website/public/shots/v1.1.62/fold-light.webp" width="20%" alt="折叠屏展开内屏，左侧是话题列表，右侧是 LinDo 开源主帖">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="website/public/shots/v1.1.62/tablet-dark.webp">
    <source media="(prefers-color-scheme: light)" srcset="website/public/shots/v1.1.62/tablet-light.webp">
    <img src="website/public/shots/v1.1.62/tablet-light.webp" width="33.25%" alt="Android 平板横屏分栏阅读 LinDo 开源主帖">
  </picture>
</p>

<p align="center"><a href="https://linux.do/t/topic/3328943">截图中的话题 · Jedilus 的 LinDo 开源主帖</a></p>

## 下载安装

[![最新正式版](https://img.shields.io/github/v/release/lucaslus/LinDo?label=最新正式版&color=2ea043)](https://github.com/lucaslus/LinDo/releases/latest)　[![开源协议](https://img.shields.io/badge/License-GPL--3.0-blue.svg)](LICENSE)　[官网按系统一键下载](https://lucaslus.github.io/LinDo/#download)　·　[GitHub Releases 最新版](https://github.com/lucaslus/LinDo/releases/latest)　·　[SHA256SUMS.txt](https://github.com/lucaslus/LinDo/releases/latest/download/SHA256SUMS.txt)

| 平台 | 支持格式与架构 | 状态与获取方式 |
| :--- | :--- | :--- |
| **Android** | APK · arm64（Android 7.0+） | 正式发布 · [前往最新 Release 下载](https://github.com/lucaslus/LinDo/releases/latest) |
| **Windows** | 安装程序 `-setup.exe` · MSI（x64 / arm64，Win 10/11） | 正式发布 · [前往最新 Release 下载](https://github.com/lucaslus/LinDo/releases/latest) |
| **macOS** | Apple Silicon DMG · Intel DMG（macOS 11+） | 正式发布 · [前往最新 Release 下载](https://github.com/lucaslus/LinDo/releases/latest) |
| **Linux** | AppImage · DEB · RPM（x86_64 / arm64） | 正式发布 · [前往最新 Release 下载](https://github.com/lucaslus/LinDo/releases/latest) |
| **HarmonyOS NEXT** | 原生客户端（手机 / 折叠屏 / 平板 / PC） | **AppTest 陆续邀请内测中** · [前往预约帖举手](https://linux.do/t/topic/3374964) |

> [!IMPORTANT]
> **🍎 macOS 首次打开提示「Apple 无法验证“Lindo”是否包含可能危害 Mac 安全的恶意软件」怎么办？**
>
> 由于安装包由公开的 GitHub Actions 自动构建且暂未接入 Apple 付费开发者公证，macOS（尤其是 macOS 15 Sequoia 及以上）首次打开浏览器下载的应用时会弹出安全拦截。**请勿点击「移到废纸篓」**，任选以下一种方式即可正常打开（**仅首次安装需要，后续应用内自动更新不会再弹窗**）：
> 1. **系统设置放行（推荐）**：在弹窗中先点击 **「完成 (Done)」** → 打开 **「系统设置 → 隐私与安全性」** → 滑到底部找到有关 `"Lindo"` 的拦截提示，点击 **「仍要打开」** 即可。
> 2. **终端一行秒开**：将 `Lindo` 拖入「应用程序（Applications）」文件夹后，打开终端执行：
>    ```sh
>    xattr -cr /Applications/Lindo.app
>    ```

Arch Linux / Omarchy 可用仓库内的 [`PKGBUILD`](packaging/arch/PKGBUILD) 本地构建。[分平台安装说明](https://lucaslus.github.io/LinDo/docs/install/)

## 核心体验

| 功能 | 说明 |
| --- | --- |
| 直连与强制直连 | 内置加密 DNS 与 ECH，多数网络可以直接访问；遇到共享代理 IP 导致验证转圈时，可一键切到 **「强制直连」** 绕过 TUN。 |
| 全端换图标与伪装 | Android 和桌面端都能切换零度娘表情，还内置 **4 款办公伪装图标**，平时放在桌面或手机里更低调。 |
| 阅读与固定帖子 | 回到帖子接着上次读，点引用直跳原楼层；追更长帖点图钉收进纯本地「固定帖子」抽屉，搜索框贴帖子链接就能直接打开。 |
| 折叠屏与宽屏分栏 | 折叠屏合上单栏，展开后列表和正文并排，拖动分隔线可调宽度；桌面端也能一键收起侧栏沉浸阅读。 |
| 聊天与私信 | 支持拖放和粘贴图片、文件，验证中断后保留附件状态供重试；私信支持归档整理。 |
| 跨设备登录 | 在已登录设备生成一次性二维码或口令。手机扫码，电脑导入二维码截图或粘贴口令。 |
| 轻量与主题 | 提供浅深色、多套配色预设、轻量模式和五档字号；无广告、无遥测 SDK。 |
| Connect | 从「我的」或「发现」直接打开 Connect 官网，查看账号保级进度和社区权益。 |

> 想看更通俗完整的使用介绍，请前往 [官网 · 功能与设置](https://lucaslus.github.io/LinDo/docs/features/)。

## 鸿蒙 NEXT 原生版进展

纯血 HarmonyOS NEXT 客户端（`feat/harmony-app` 分支）已完成手机、折叠屏、平板与 PC/2in1 适配，目前已通过华为 **AppTest 外部邀请测试**分批向社区发放资格（不再直接在 Release 放安装包）：

- **新用户**：去 [鸿蒙 AppTest 预约帖](https://linux.do/t/topic/3374964) 留言举手，收到私信链接后用鸿蒙设备浏览器打开，按引导进入官方 **AppTest** 客户端安装。
- **已有测试资格**：直接打开 **AppTest** 找到 **Lindo** 覆盖更新即可。

## 切网与站点验证

从 Wi-Fi 切到移动网络后，LinDo 会自动尝试重连。遇到 Cloudflare 验证时点「去验证」，在应用内完成即可回到原帖。若验证反复转圈或一直空白，建议先在「网络设置」切到 **「强制直连」** 再重试。[站点验证指南](https://lucaslus.github.io/LinDo/docs/verification/)

## 隐私与安装包校验

登录凭证和阅读进度保存在设备上，没有自建中转后端，也没有接入遥测 SDK，社区请求直接发往 LINUX DO。GitHub Actions 构建的正式安装包附有 `SHA256SUMS.txt`。[网络与隐私](https://lucaslus.github.io/LinDo/docs/security/) · [发布工作流](.github/workflows/release.yml)

## 反馈与参与共创

遇到 Bug、有好点子，或者顺手想改点代码，都非常欢迎：

- **报 Bug**：提 [Bug 反馈](https://github.com/lucaslus/LinDo/issues/new?template=bug_report.yml)，写清端/系统/版本号与复现步骤。可在「我的 → 诊断与崩溃日志」导出脱敏日志（会自动去掉 Cookie 和 Token）。
- **提建议**：提 [功能建议](https://github.com/lucaslus/LinDo/issues/new?template=feature_request.yml)，聊聊平时觉得哪里不顺手。
- **提 PR 共创**：改小 Bug、修文案、调样式可以直接 fork 提 PR；大改动建议先开 Issue 确认方向。提交前跑对应端测试（桌面端 `pnpm test` / `cargo test`，Android `./gradlew :composeApp:testDebugUnitTest`）。
- **AI 辅助写的代码**：欢迎使用，只要你自己跑过、看过改动、确认没问题就能提。

| 目录 | 职责 |
| --- | --- |
| [`composeApp/`](composeApp) | Android 客户端、共享业务代码与测试 |
| [`desktop-tauri/`](desktop-tauri) | macOS、Windows、Linux 桌面客户端（Tauri 2 + Rust + React） |
| [`website/`](website) | 官网和使用文档（Next.js + Nextra） |

<details>
<summary>展开本地构建与调试说明</summary>

### 桌面端（Tauri 2）

使用 Node.js 22+、pnpm 10+ 和 Rust stable。

```sh
cd desktop-tauri
pnpm install
pnpm tauri dev      # 启动本地开发窗口
pnpm tauri build    # 构建对应平台的生产安装包
```

### 跨端回归测试

PR 和主分支推送会运行三套桌面系统的前端测试、Android 单元测试和完整的共享界面测试。macOS 还会验证登录和验证弹窗关闭后，主窗口能否继续跟随系统外观。发布流程也会等这些检查通过后再上传版本。

Ubuntu 26.04 另用系统 WebKitGTK 打开构建产物，检查楼中楼的中文与数字混排、连续切换深浅色，以及搜索后返回原位置。在装有 Docker 的机器上，从仓库根目录运行：

```sh
pnpm --dir desktop-tauri install --frozen-lockfile
pnpm --dir desktop-tauri build
scripts/test-linux-webkit.sh
```

### Android 本地构建

使用 JDK 21 和 Android SDK。下例是 macOS 上 Android Studio 自带的 JDK 路径。

```sh
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
export ANDROID_HOME="$HOME/Library/Android/sdk"
export PATH="$ANDROID_HOME/platform-tools:$PATH"
./gradlew :composeApp:assembleDebug
./gradlew :composeApp:testDebugUnitTest :composeApp:desktopTest
```

Debug 安装包位于 `composeApp/build/outputs/apk/debug/composeApp-debug.apk`。

### Android 自动预览

```sh
python3 scripts/android-dev.py --device emulator-5554
```

脚本监听共享代码、Android 代码、资源与 Gradle 配置，自动增量构建、`adb install -r` 覆盖安装并重启。保留登录数据，内存中的页面状态会重置。编译失败时保留已安装版本。`--once` 仅部署一次，`--skip-initial` 从监听开始；同一工作区只允许一个实例。macOS 优先使用 Android Studio JBR，其他环境使用 `JAVA_HOME`。

Android Studio 的 [Live Edit](https://developer.android.com/develop/ui/compose/tooling/iterative-development) 可用于支持范围内的 Compose 函数体即时预览；[Compose Hot Reload](https://kotlinlang.org/docs/multiplatform/compose-hot-reload.html) 面向桌面 JVM。

### 零度娘品牌与通用状态

桌面和 Android 在登录、选帖、等待、重试、列表结束及操作成功时显示对应的手绘零度娘。Android 启动图标使用矢量资源。见[品牌素材与导出说明](design/brand-v3/README.md)。

```sh
python3 scripts/generate-brand-vectors.py
```

WebView 使用全屏网页与系统返回键，网站自身的登录、验证及加载页面由网站呈现。

### 自动化 UI 回归

已安装 Debug APK 后运行，无额外 Python 依赖：

```sh
python3 scripts/android-ui-smoke.py --device emulator-5554
```

覆盖欢迎页明暗主题、1.3/1.6 大字体、六种状态、关闭动效、全屏 WebView 与返回、重复释放、断网恢复、列表滚动、网页渲染进程恢复、系统图标加载、富文本结构/链接及 8 个入口的网络失败展示，共 22 项。测试会短暂调整系统字体和网络并在结束时恢复，不清除登录数据，不发送帖子、点赞或私信。结果在 `build/ui-smoke/results.json`，同目录保存截图。

Debug 专属预览（不退出当前账号）：

```sh
adb shell am start -n do_.linux.lindo/.MainActivity --es lindo.preview welcome
adb shell am start -n do_.linux.lindo/.MainActivity --ez lindo.brand_preview true
```

返回正常 App：`adb shell am start -S -n do_.linux.lindo/.MainActivity`。预览 Intent 仅在 debuggable 应用生效。

</details>

## 友情链接

[LINUX DO 社区](https://linux.do/)

## 许可证

LinDo 的项目代码使用 [GNU General Public License v3.0 (GPL-3.0)](LICENSE) 开源协议。LINUX DO 的名称、标志和截图中的社区内容，其权利属于各自权利人。

徽章内置矢量由 LINUX DO 提供的 Font Awesome Free SVG 转换而来。图标 © Fonticons, Inc.，采用 [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) 许可。[Font Awesome Free 许可](https://fontawesome.com/license/free)
