import Link from "next/link";
import { ChatsCircle } from "@phosphor-icons/react/ssr";
import { LingduHead, Wordmark } from "@/components/brand";
import { HeroBackdropWall } from "@/components/home/hero-wall";
import {
  IconArrowRight,
  IconDownload,
  IconLock,
  IconQrCode,
  IconShieldCheck,
  IconSplitColumns,
} from "@/components/icons";
import { BookOpenText, DeviceMobile, Palette, Sparkle } from "@phosphor-icons/react/ssr";
import { DeviceShowcase } from "@/components/showcase";
import { formatMiB, type ReleaseDownloads } from "@/lib/release";
import { SITE } from "@/lib/site";

export function Hero() {
  return (
    <section className="home-hero" aria-labelledby="home-title">
      <HeroBackdropWall />
      <div className="hero-inner">
        <div className="hero-header">
          <h1 id="home-title">
            <LingduHead size={88} expression="wink" className="hero-avatar" />
            <span>Lin<span className="brand-do">Do</span></span>
          </h1>

          <p className="hero-subtitle">LINUX DO 第三方客户端 · 直连顺畅，全端顺手</p>

          <div className="hero-actions">
            <a href="#download" className="btn-primary">
              <IconDownload size={17} />
              下载 LinDo
            </a>
            <Link href="/docs/install" className="btn-secondary">
              安装指南
              <IconArrowRight size={15} />
            </Link>
          </div>
        </div>

        <DeviceShowcase />
      </div>
    </section>
  );
}

export function Highlights({ release }: { release: ReleaseDownloads }) {
  const { android, macArm64 } = release.assets;
  return (
    <section id="highlights" className="home-wrap home-section" aria-labelledby="highlights-title">
      <div className="section-intro">
        <h2 id="highlights-title">功能</h2>
        <Link href="/docs/features" className="home-text-link">
          功能与设置
          <IconArrowRight size={15} />
        </Link>
      </div>

      <div className="home-features">
        <article className="feature-card matte-card">
          <span className="feature-icon-raw" aria-hidden="true">
            <IconShieldCheck size={34} strokeWidth={1.6} />
          </span>
          <h3>直连与验证救援</h3>
          <p>内置加密 DNS 与 ECH。遇到代理共用 IP 反复弹验证时，切到「强制直连」绕过 TUN，往往直接进站。</p>
          <Link href="/docs/verification" className="home-text-link mt-2">查看验证指南 <IconArrowRight size={15} /></Link>
        </article>
        <article className="feature-card matte-card">
          <span className="feature-icon-raw" aria-hidden="true">
            <Palette size={34} weight="regular" />
          </span>
          <h3>全端换图标与伪装</h3>
          <p>Android 与桌面端都能切换零度娘表情，还内置 4 款低调办公伪装图标，日常使用更随心。</p>
        </article>
        <article className="feature-card matte-card">
          <span className="feature-icon-raw" aria-hidden="true">
            <IconSplitColumns size={34} strokeWidth={1.6} />
          </span>
          <h3>折叠屏与宽屏分栏</h3>
          <p>外屏单栏，展开或平板横屏并排浏览，拖动分隔线调宽度；桌面端也能一键收起侧栏沉浸读帖。</p>
        </article>
        <article className="feature-card matte-card">
          <span className="feature-icon-raw" aria-hidden="true">
            <BookOpenText size={34} weight="regular" />
          </span>
          <h3>续读与固定帖子</h3>
          <p>回到帖子接着上次读，追更长帖随手钉进抽屉；搜索框直接贴帖子链接就能直达对应楼层。</p>
        </article>
        <article className="feature-card matte-card">
          <span className="feature-icon-raw" aria-hidden="true">
            <IconQrCode size={34} strokeWidth={1.6} />
          </span>
          <h3>跨设备登录</h3>
          <p>在已登录设备生成一次性登录码。手机扫码、电脑导入截图或粘贴口令，省去反复输密码。</p>
        </article>
        <article className="feature-card matte-card">
          <span className="feature-icon-raw" aria-hidden="true">
            <ChatsCircle size={34} weight="regular" />
          </span>
          <h3>聊天与附件</h3>
          <p>支持拖放、粘贴发图和文件，断线或过盾中断后会保留上传状态供重试；私信支持归档整理。</p>
        </article>
        <article className="feature-card matte-card">
          <span className="feature-icon-raw" aria-hidden="true">
            <Sparkle size={34} weight="regular" />
          </span>
          <h3>轻量好看好上手</h3>
          <p>提供浅深色、配色预设、轻量模式和五档字号。无多余广告和弹窗，低配设备滑起来也轻快。</p>
        </article>
        <article className="feature-card matte-card">
          <span className="feature-icon-raw" aria-hidden="true">
            <DeviceMobile size={34} weight="regular" />
          </span>
          <h3>鸿蒙原生内测中</h3>
          <p>纯血 HarmonyOS NEXT 适配手机、折叠屏、平板和 PC，正在华为 AppTest 陆续邀请体验。</p>
          <a href="https://linux.do/t/topic/3374964" target="_blank" rel="noreferrer" className="home-text-link mt-2">
            预约名额 <IconArrowRight size={15} />
          </a>
        </article>
      </div>

      <div className="home-footprint matte-card">
        <div className="home-footprint-copy">
          <h3>全端原生体验</h3>
          <p>Android 使用 Kotlin + Compose，桌面端（macOS / Windows / Linux）使用 Tauri 2 + Rust + React，鸿蒙 NEXT 原生版已进入 AppTest 邀请测试。</p>
        </div>
        {(android || macArm64) && (
          <div className="footprint-stats">
            {android && (
              <div className="package-stat">
                <strong className="num">{formatMiB(android.bytes)}</strong>
                <span>Android arm64 APK</span>
              </div>
            )}
            {macArm64 && (
              <div className="package-stat">
                <strong className="num">{formatMiB(macArm64.bytes)}</strong>
                <span>macOS Apple Silicon DMG</span>
              </div>
            )}
          </div>
        )}
      </div>
    </section>
  );
}

export function SecuritySection() {
  return (
    <section id="security" className="home-wrap home-section home-section-compact" aria-labelledby="security-title">
      <div className="home-security matte-card">
        <div className="security-head">
          <span className="security-icon-raw" aria-hidden="true">
            <IconLock size={32} strokeWidth={1.6} />
          </span>
          <div>
            <h2 id="security-title">隐私</h2>
            <p>登录凭证和阅读进度保存在设备上。社区请求直接发往 LINUX DO。</p>
          </div>
        </div>
        <div className="security-actions">
          <Link href="/docs/security" className="home-text-link">
            网络与隐私
            <IconArrowRight size={15} />
          </Link>
          <a href={`${SITE.repo}/blob/main/.github/workflows/release.yml`} className="home-text-link">
            构建流程
            <IconArrowRight size={15} />
          </a>
        </div>
      </div>
    </section>
  );
}

export function SiteFooter() {
  return (
    <footer className="hairline-t">
      <div className="mx-auto flex max-w-[1120px] flex-col gap-5 px-5 py-9 sm:flex-row sm:items-center">
        <div className="flex items-center gap-3">
          <Link href="/" className="flex items-center gap-2" aria-label="LinDo 首页">
            <LingduHead size={26} />
            <Wordmark size={16} />
          </Link>
          <span className="text-[12.5px]" style={{ color: "var(--ink-3)" }}>
            LINUX DO 第三方客户端
          </span>
        </div>
        <nav
          className="flex flex-wrap gap-x-5 gap-y-2 text-[13.5px] sm:ml-auto"
          style={{ color: "var(--ink-2)" }}
          aria-label="页脚链接"
        >
          <Link href="/docs" className="transition-colors hover:text-[var(--ink-1)]">文档</Link>
          <Link href="/changelog" className="transition-colors hover:text-[var(--ink-1)]">更新日志</Link>
          <a href={SITE.issues} className="transition-colors hover:text-[var(--ink-1)]">反馈</a>
          <a href={SITE.repo} className="transition-colors hover:text-[var(--ink-1)]">GitHub</a>
          <a href={SITE.forum} className="community-friend"><span>友情链接</span> LINUX DO 社区 <IconArrowRight size={14} /></a>
        </nav>
      </div>
    </footer>
  );
}
