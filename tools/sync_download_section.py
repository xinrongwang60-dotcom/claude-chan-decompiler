# -*- coding: utf-8 -*-
# wxr 2026-12-04：发版同步 README「下载安装」段到当前版本（版本号 + 说明文字）
# 每次发版跑一次：python tools/sync_download_section.py
# 版本号唯一来源是 src/cn/wxr/decompiler/core/Config.java 的 VERSION，避免各处不一致
import io, os, re

BASE = r'D:\wxr-tools\decompiler-cn'
CFG = os.path.join(BASE, 'src', 'cn', 'wxr', 'decompiler', 'core', 'Config.java')
README = os.path.join(BASE, 'README.md')

cfg = io.open(CFG, encoding='utf-8').read()
m = re.search(r'VERSION\s*=\s*"([0-9.]+)"', cfg)
assert m, 'Config.VERSION not found'
ver = m.group(1)

s = io.open(README, encoding='utf-8').read()

# 1) 徽章版本
s = re.sub(r'version-[0-9.]+-blue', 'version-%s-blue' % ver, s)

# 2) 下载段的版本标注（v3.6.0 起）：用标记包裹，脚本可重复更新
start = s.find('## 下载安装')
assert start >= 0, 'download section not found'
end = s.find('\n## ', start + 5)
assert end > start, 'download section end not found'
sec = s[start:end]

# 移除旧的自动标注行（若存在），重建
sec = re.sub(r'^> 📌 当前最新版本：.*\n', '', sec, flags=re.M)
banner = ('> 📌 **当前最新版本：v%s**（2026-12-04）— 固定直链永远指向这一版，无需翻 Release 页（每次发版自动更新）\n' % ver)
sec = sec.replace('> 固定直链永远指向最新版本，无需翻 Release 页（每次发版自动更新）\n', banner, 1)

# 说明文字同步到最新版特性（仅替换一次，用固定锚点）
sec = sec.replace(
    'Windows 安装程序，**内置精简 JRE + javac**，无需自装 Java、零依赖、功能完整（含热修补），开始菜单/桌面快捷方式，免管理员权限',
    'Windows 安装程序，**内置精简 JRE + javac**，无需自装 Java、零依赖、功能完整（含热修补 / 十六进制协议转换 / 全局字号缩放），开始菜单/桌面快捷方式，免管理员权限')
sec = sec.replace(
    '解压即用，Windows（需 Java 8+）/ Linux / macOS',
    '解压即用，Windows（需 Java 8+）/ Linux / macOS；含 12 项编码切换、HTML/XML 全 token 高亮')

s = s[:start] + sec + s[end:]

# 3)「使用」段链接名统一为 latest 直链实际文件名
s = s.replace('下载 `ClaudeChan.msi`', '下载 `ClaudeChan-latest.msi`')

io.open(README, 'w', encoding='utf-8', newline='\n').write(s)
print('README 下载段已同步到 v%s（徽章 + 版本标注 + 说明文字 + 使用段链接名）' % ver)
