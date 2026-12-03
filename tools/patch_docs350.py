# -*- coding: utf-8 -*-
"""wxr 2026-12-04 v3.5.0：更新 CHANGELOG/README/使用说明"""
import io

BASE = r"D:\wxr-tools\decompiler-cn"


def patch(path, old, new):
    p = BASE + "\\" + path
    s = io.open(p, encoding="utf-8").read()
    if old not in s:
        raise SystemExit("NOT FOUND in " + path + ": " + old[:60])
    s = s.replace(old, new, 1)
    io.open(p, "w", encoding="utf-8", newline="\n").write(s)
    print("patched", path)


# ---------- CHANGELOG ----------
changelog = '''# 更新日志

## 3.5.0（2026-12-04）「引擎参数与批量反编译」

### 新增

- **引擎参数面板**：【引擎设置】改为双页签——路径页 + 参数页。参数名从 Fernflower 内核（java-decompiler.jar）常量池实测提取（`dgs/rbr/rsy/din/das/den/hdc/lit/bto/asc/udv/ump/fdi/iib/vac/ren/nns` 等 17 项），不是猜测；面板可选 5 套预设：
  - **默认**（与旧版逐字节一致，仅 `-dgs=1`，老用户零感知）
  - **极速**（关泛型签名/变量名恢复、开桥方法移除，追求大包出码最快）
  - **保真**（开断言/匿名类验证/finally 反内联，出码更像原始源码）
  - **混淆友好**（开容错/重命名/字面量原样，适合加固混淆包）
  - **自定义**（高级用户手写 `-dgs=1 -rbr=0` 参数串，完全接管）
- **并行进程数可调**：1~16 档或自动（CPU 核数-1，上限 8），Fernflower/CFR 批量反编译与 jadx `--threads-count` 统一遵守该设置。
- **CFR 参数串**：可填 `--comments false` 等附加参数。
- **单类批量预取**：点一个类时把同包的一批 class（默认 40 个，可调/可关）一起反编译——**JVM 冷启动 1~3 秒是"点开慢"的根源**，一次起 JVM 反编译一批，后续点同包类直接读缓存秒开。

### 修复 / 变更

- **改参数不生效的问题**：反编译缓存标签纳入引擎参数指纹（`EngineOptions.fingerprint`），保存新参数后旧产物自动失效重新反编译，不再"拉了参数没反应"。升级到 3.5.0 首次打开会重编一次（一次性）。
- 引擎设置对话框加参数预览（测试按钮显示当前 Fernflower 命令行参数），参数可见可查。
- 新增引擎参数单测 17 断言（预设/参数解析/指纹/线程边界/幂等）+ GUI 冒烟 6 断言；全套回归绿（核心 24 / GUI343 18 / GUI342 12 / 语法识别 18 / 参数 17 / GUI350 6），真实 Fernflower 反编译验证 default 与 fast 参数均能正常产出源码。

### 说明

- 未改 Fernflower 算法源码：源码需 JDK21 编译环境且兼容性风险高，本版采用"基于源码真实参数的调用层改造"（零兼容风险）。

## 3.4.3（2026-12-04）「优化AI助手」
'''
patch("CHANGELOG.md", "# 更新日志\n\n## 3.4.3（2026-12-04）「优化AI助手」", changelog)

# ---------- README ----------
patch("README.md", "version-3.4.3-blue", "version-3.5.0-blue")
old = "- 🤖 **内嵌 AI 助手对话框**"
new = '''- ⚙️ **引擎参数面板**（v3.5.0，引擎设置双页签：预设（默认/极速/保真/混淆友好/自定义）+ 并行进程数 1~16 可调 + Fernflower/CFR 高级参数串；参数名从内核源码实测提取，改参数自动失效缓存重编）
- 🚀 **单类批量反编译**（v3.5.0，点一个类时同包一批一起反编译，一次 JVM 起、多类产出，后续点同包类秒开；批量大小可调/可关，直击"点开慢"的 JVM 冷启动根源）
- 🤖 **内嵌 AI 助手对话框**'''
patch("README.md", old, new)

# ---------- dist/使用说明 ----------
guide = '''版本 3.5.0 ｜ 2026-12-04 ｜ Java Swing ｜ 免安装 / MSI 安装包

## v3.5.0 引擎参数与批量反编译

- **引擎参数面板**：菜单【引擎 → 引擎设置】新增「引擎参数」页签，可选预设：默认（与旧版一致）/ 极速（大包出码最快）/ 保真（更像原始源码）/ 混淆友好（加固混淆包）/ 自定义（手写参数串）。
- **并行进程数**：1~16 档或自动，Fernflower/CFR/jadx 统一生效。
- **单类批量反编译**：点一个类时同包一批一起反编译（默认 40 个，可调/可关）。首次点击多花一点时间，之后点同包类直接读缓存秒开。
- **改参数自动重编**：保存参数后旧缓存自动失效。首次升级会重编一次，之后正常。
- 高级用户可在「高级参数串」手填 `-dgs=1 -rbr=0` 等（Fernflower 17 项开关均可用），CFR 参数串填 `--comments false` 等。

## v3.4.3「优化AI助手」'''
patch(r"dist\使用说明.md",
      "版本 3.4.3 ｜ 2026-12-04 ｜ Java Swing ｜ 免安装 / MSI 安装包\n\n## v3.4.3「优化AI助手」",
      guide)
print("docs done")
