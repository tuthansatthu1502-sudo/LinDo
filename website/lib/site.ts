export const SITE = {
  url: "https://lucaslus.github.io/LinDo",
  name: "LinDo",
  description: "LINUX DO 第三方客户端，支持 Android、macOS、Windows 和 Linux，鸿蒙 NEXT 原生版已在华为 AppTest 陆续邀请内测。直连顺畅，全端顺手。",
  repo: "https://github.com/lucaslus/LinDo",
  releases: "https://github.com/lucaslus/LinDo/releases/latest",
  releasesPage: "https://github.com/lucaslus/LinDo/releases",
  issues: "https://github.com/lucaslus/LinDo/issues",
  forum: "https://linux.do/",
} as const;

export function assetPath(path: string) {
  return (process.env.NEXT_PUBLIC_BASE_PATH ?? "") + path;
}
