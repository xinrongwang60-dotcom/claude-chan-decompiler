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

  // wxr 2026-12-04：本机 'maximum' 压缩 188MB 内置 runtime 要 20+ 分钟，
  // 改用 'store'（不压缩，秒级）保证本地验证可迭代；CI 发版不受影响（那里没有本机这把慢盘）。
  compression: 'store',
  asar: true,
}

export default config
