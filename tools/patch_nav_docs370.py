# -*- coding: utf-8 -*-
"""v3.7.0 wxr：更新 CHANGELOG / README / 使用说明文档（代码导航功能）。"""
import io, os, sys

BASE = r"D:\wxr-tools\decompiler-cn"

CHANGE = u"""## 3.7.0（2026-12-04）「看懂速度：代码导航」

### 新增

- **方法调用跳转**：光标停在方法名上，Ctrl+点击或 F12 打开「定义」列表，跳转到该方法的声明行；右键「查找调用者」(Ctrl+Alt+H) 列出所有调用该方法的位置，点击即达。基于 class 字节码的 invoke 指令解析，无需反编译即可给出调用关系。
- **类继承导航**：右键「查看继承层级」(Ctrl+Alt+U) 展示当前类的父类链、实现的接口、子类与实现类，点击跳到对应源码。同包/同类候选优先排序。
- **导航结果对话框**：候选按类型用箭头/符号标注（← 调用者 / → 被调用 / ↑ 父类 / ◇ 接口 / ↓ 子类实现），支持输入过滤、双击或回车跳转、批量定位方法声明行。
- **常驻导航索引**：复用现有自研字节码解析器（BytecodeRefs / DependencyAnalyzer），按工程惰性构建一次，避免每次跳转重扫 class；切换工程自动重建。

### 修复 / 变更

- 方法声明行定位修正：单行方法体 `bar() { ... }` 以 `}` 结尾时不再漏判，正确区分声明行与调用行。
- 12 语言补齐代码导航 18 个文案 key（中文基准 + 其余语言英文兜底）。

### 验证

- NavIndex370Test 16/16、Gui370SmokeTest 14/14、真实 gson.jar E2E 8/8；i18n/格式/sniff/engine 回归全绿；全量编译 0 错误。

"""

def prepend_change():
    p = os.path.join(BASE, "CHANGELOG.md")
    s = io.open(p, encoding="utf-8").read()
    if "## 3.7.0" in s:
        print("CHANGELOG already has 3.7.0"); return
    marker = "## 3.6.0"
    i = s.find(marker)
    if i < 0:
        print("CHANGELOG anchor BAD"); sys.exit(2)
    s = s[:i] + CHANGE + s[i:]
    io.open(p, "w", encoding="utf-8").write(s)
    print("CHANGELOG updated")

def patch_readme():
    p = os.path.join(BASE, "README.md")
    s = io.open(p, encoding="utf-8").read()
    # 徽章版本
    s2 = s.replace("version-3.6.0-blue", "version-3.7.0-blue")
    # 下载段版本标注（若历史同步脚本生成过）
    s2 = s2.replace("当前最新版本：v3.6.0", "当前最新版本：v3.7.0")
    # 功能条：在合适位置加导航卖点（找含 hex/协议 功能行后在同行补）
    if "代码导航" not in s2:
        # 找 "- **" 列表里最后一条功能，追加
        lines = s2.split("\n")
        out = []
        inserted = False
        for ln in lines:
            out.append(ln)
            if (not inserted and ln.startswith("- ")
                    and ("编码" in ln or "高亮" in ln or "协议" in ln)
                    and "**" in ln and len(ln) < 300):
                out.append(u"- **代码导航（看懂速度）**：Ctrl+点击/F12 跳方法定义，Ctrl+Alt+H 查调用者，Ctrl+Alt+U 看继承层级；基于字节码解析，无需反编译即可给出调用与继承关系。")
                inserted = True
        s2 = "\n".join(out)
    if s2 != s:
        io.open(p, "w", encoding="utf-8").write(s2)
        print("README updated", "nav added" if inserted else "nav already present")
    else:
        print("README no change")

def patch_guide():
    p = os.path.join(BASE, "dist", "使用说明.md")
    s = io.open(p, encoding="utf-8").read()
    s2 = s.replace(u"版本 3.6.0", u"版本 3.7.0")
    if "代码导航" not in s2:
        add = u"""

## 代码导航（v3.7.0 新增）

- **跳转定义**：光标放在方法名/类名上，按 F12 或 Ctrl+点击，弹出定义列表，选择后跳到声明行。
- **查找调用者**：光标放在方法名上按 Ctrl+Alt+H（或右键菜单），列出所有调用该方法的位置。
- **查看继承层级**：光标放在类名上按 Ctrl+Alt+U（或右键菜单），展示父类链、接口、子类与实现类。
- 导航结果窗口支持输入过滤、双击/回车跳转；箭头标注关系类型（← 调用者、→ 被调用、↑ 父类、◇ 接口、↓ 子类实现）。
- 说明：导航基于 class 字节码解析，打开 jar 后首次使用会建一次索引，切换文件自动重建。
"""
        s2 = s2.rstrip() + "\n" + add
    if s2 != s:
        io.open(p, "w", encoding="utf-8").write(s2)
        print("使用说明.md updated")
    else:
        print("使用说明.md no change")

prepend_change()
patch_readme()
patch_guide()
