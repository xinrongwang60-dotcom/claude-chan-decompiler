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
import { execFileSync } from 'node:child_process'
import { copyFileSync, existsSync, readdirSync, renameSync, unlinkSync } from 'node:fs'
import { join } from 'node:path'

/**
 * v3.17.0 wxr：定位 electron-builder 自带的 rcedit。
 * 不用写死路径——winCodeSign 缓存目录带版本号，升级后会变。
 */
function findRcedit(): string | null {
  const local = process.env.LOCALAPPDATA || ''
  if (!local) return null
  const cache = join(local, 'electron-builder', 'Cache', 'winCodeSign')
  if (!existsSync(cache)) return null
  for (const dir of readdirSync(cache)) {
    const p = join(cache, dir, 'rcedit-x64.exe')
    if (existsSync(p)) return p
  }
  return null
}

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
    // v3.17.0 wxr：改用多尺寸 ICO（16/32/48/64/128/256，BMP 条目）。
    // 此前指向单张 256 PNG，electron-builder 会生成只含一个 256×256 PNG 条目的 ICO，
    // rcedit 写图标资源时报 "Unable to commit changes" 导致打包直接失败。
    icon: '../icons/claude.ico',
    // v3.8.0 wxr：安装到用户目录，后续可做增量更新（用户目录可写）
    // artifactName 固定名，配合 GitHub Releases 的 latest 直链
    artifactName: 'ClaudeChan-latest.${ext}',
    // v3.17.0 wxr：关掉 electron-builder 内置的 rcedit。
    // 它在打包刚写完 exe 时直接改这个文件，本机会稳定报
    // "Fatal error: Unable to commit changes"（同一个文件复制成副本再改就正常，
    // 说明是句柄/映射状态问题，不是 ICO 格式或权限问题）。
    // 改为在 afterPack 里「复制 → 改写副本 → 替换回去」，结果等价且可靠。
    signAndEditExecutable: false,
  },

  /**
   * v3.17.0 wxr：打包完成后自己写版本信息与图标。
   * 必须先复制成副本再改——直接改刚打包出来的 exe 会失败。
   */
  afterPack: async (context) => {
    if (context.electronPlatformName !== 'win32') return
    const exe = join(context.appOutDir, 'ClaudeChan.exe')
    if (!existsSync(exe)) return
    const rcedit = findRcedit()
    if (!rcedit) {
      console.warn('[cc] 未找到 rcedit，跳过版本信息写入（不影响功能）')
      return
    }
    const tmp = exe + '.rcedit'
    // 用 packager 的 projectDir 定位图标，避免依赖 __dirname 在 ESM/CJS 下的差异
    const icon = join(context.packager.projectDir, '..', 'icons', 'claude.ico')
    copyFileSync(exe, tmp)
    const args = [
      tmp,
      '--set-version-string', 'FileDescription', 'Claude 大小姐反编译工坊',
      '--set-version-string', 'ProductName', 'ClaudeChan',
      '--set-version-string', 'LegalCopyright', 'Copyright © 2026 wxr (2807660832@qq.com)',
      '--set-version-string', 'CompanyName', 'wxr',
      '--set-version-string', 'InternalName', 'ClaudeChan',
      '--set-file-version', context.packager.appInfo.version,
      '--set-product-version', context.packager.appInfo.version,
    ]
    if (existsSync(icon)) args.push('--set-icon', icon)
    execFileSync(rcedit, args, { stdio: 'inherit' })
    // Windows 上不能直接 rename 覆盖，先删旧文件
    unlinkSync(exe)
    renameSync(tmp, exe)
    console.log('[cc] 已写入版本信息与图标：' + exe)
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

    // v3.17.2 wxr：跳过 WiX 的 ICE 校验（-sval）。
    // electron-builder 26 把 WiX 从 3.x 升到 4.x，light.exe 的 ICE 自定义动作
    // 会去连 Windows Installer 服务；在受限令牌/非交互构建环境里必然报
    // "Error 1719: The Windows Installer Service could not be accessed"，
    // 导致 msi 目标直接失败（exe 目标不受影响）。
    // 我们的安装包结构极简（固定目录 + 开始菜单/桌面快捷方式），
    // ICE 能查出的问题类型这里不存在，因此关掉校验换取可复现的构建。
    additionalLightArgs: ['-sval'],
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
