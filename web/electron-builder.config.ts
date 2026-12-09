/**
 * electron-builder.config.ts —— Claude 大小姐反编译工坊 · 桌面打包配置
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * v3.8.0 重写：Vue 前端 + 内嵌 JRE + 后端 jar 打成 Windows 安装包。
 * 目标与 Swing 版一致：MSI 安装、免装 JDK、桌面图标、功能不阉割。
 */
import type { Configuration } from 'electron-builder'

const config: Configuration = {
  appId: 'cn.wxr.decompiler',
  productName: 'ClaudeChan',
  copyright: 'Copyright © 2026 wxr (2807660832@qq.com)',

  directories: {
    output: 'release',
    buildResources: 'build-resources',
  },

  files: [
    'dist/**/*',
    'electron/**/*',
    'package.json',
    // v3.10.8 wxr：前端依赖仍在 vite build 阶段静态编译进 dist/；
    // 但 electron-updater 是主进程运行时依赖，必须随 asar 一起打进去。
    // electron-builder 默认只收 dependencies 里的生产依赖，不会把 devDependencies
    // 那 150MB 前端工具链带进来，所以这里不再一刀切排除 node_modules。
  ],

  // v3.10.8 wxr：electron-updater 从 GitHub Releases latest 读取 latest.yml。
  // 没有 publish 配置，electron-builder 不会生成更新元数据，安装包就永远发现不了新版。
  publish: [
    {
      provider: 'github',
      owner: 'xinrongwang60-dotcom',
      repo: 'claude-chan-decompiler',
      releaseType: 'release',
    },
  ],

  // v3.8.0 wxr：直接用本地已下载的 Electron 运行时，跳过 app-builder 的在线下载。
  // 本机代理不通时这一步会失败，指定 electronDist 后打包不再依赖外网。
  electronDist: process.env.CC_ELECTRON_DIST || undefined,

  // v3.8.0 wxr：后端 jar 与内置 JRE 一起打进去，用户不需要装 JDK
  extraResources: [
    { from: '../dist/ClaudeChan.jar', to: 'app/ClaudeChan.jar' },
    { from: '../dist/lib', to: 'app/lib' },
    { from: '../dist/themes', to: 'app/themes' },
    { from: './runtime_jre', to: 'runtime' },
    // v3.16.0：内置示例工程，首次打开可一键加载跑通反编译
    { from: '../demo/demo.jar', to: 'demo/demo.jar' },
  ],
  win: {
    target: [
      { target: 'nsis', arch: ['x64'] },
      { target: 'msi', arch: ['x64'] },
    ],
    icon: '../icons/claude_chan_256.png',
    // v3.8.0 wxr：安装到用户目录，后续可做增量更新（用户目录可写）
    // artifactName 固定名，配合 GitHub Releases 的 latest 直链
    artifactName: 'ClaudeChan-latest.${ext}',
  },

  nsis: {
    oneClick: false,
    perMachine: false,
    allowToChangeInstallationDirectory: true,
    createDesktopShortcut: true,
    createStartMenuShortcut: true,
    shortcutName: 'Claude 大小姐反编译工坊',
  },

  msi: {
    perMachine: false,
    // v3.8.0 wxr：不要在这里单独写 artifactName。
    // 写死会让 nsis 目标也被命名成 .msi，两个产物互相覆盖。
    // 统一交给 win.artifactName 的 ${ext} 决定：nsis→.exe，msi→.msi。
  },

  // v3.16.0 wxr：体积优化。
  // 之前用 'store'（完全不压缩）本地打包秒级，但发出去的 MSI 高达 357MB、EXE 132MB，
  // 是同类工具（jadx ~45MB / Recaf ~50MB）的 7 倍以上，直接影响用户下载意愿。
  // 现在：本地默认 'normal'（几分钟、体积砍半），CI 发版设 CC_COMPRESSION=maximum（体积最小）。
  // 需要本地快速迭代时可用 CC_COMPRESSION=store 临时回退。
  compression: (process.env.CC_COMPRESSION as Configuration['compression']) || 'normal',

  // v3.16.0 wxr：裁剪 Electron 自带的 Chromium 语言包（默认 40+ 种、约 41MB）。
  // 这些只影响 Chromium 自身的界面文案（右键菜单等），与本应用 12 语言 UI（走 app 内 i18n）无关。
  // 只保留中英文，其余语言由 Chromium 自动回落 en-US，可省约 30MB+。
  electronLanguages: ['zh-CN', 'en-US'],

  asar: true,
}

export default config
