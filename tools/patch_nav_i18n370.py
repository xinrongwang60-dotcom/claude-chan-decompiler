# -*- coding: utf-8 -*-
"""v3.7.0 wxr：为 12 语言补代码导航 key（中文基准中文，其他语言英文兜底）。"""
import io, os, sys

D = r"D:\wxr-tools\decompiler-cn\res\i18n"

# key -> (中文基准, 英文)
KEYS = {
    "MainFrame.s680": ("跳转到定义 (F12)", "Go to definition (F12)"),
    "MainFrame.s681": ("查找调用者 (Ctrl+Alt+H)", "Find callers (Ctrl+Alt+H)"),
    "MainFrame.s682": ("查看继承层级 (Ctrl+Alt+U)", "View hierarchy (Ctrl+Alt+U)"),
    "MainFrame.s683": ("请先把光标放在方法或类名上", "Place the caret on a method or class name"),
    "MainFrame.s684": ("导航索引构建失败：", "Navigation index failed: "),
    "MainFrame.s685": ("跳转到类", "Go to class"),
    "MainFrame.s686": ("「{0}」的定义", "Definitions of \"{0}\""),
    "MainFrame.s687": ("调用「{0}」的位置", "Callers of \"{0}\""),
    "MainFrame.s688": ("「{0}」的继承层级", "Hierarchy of \"{0}\""),
    "MainFrame.s689": ("没有找到导航结果", "No navigation results found"),
    "CodeView.s391": ("跳转到定义", "Go to definition"),
    "CodeView.s392": ("查找调用者", "Find callers"),
    "CodeView.s393": ("查看继承层级", "View hierarchy"),
    "NavDialog.s1": ("输入过滤结果，双击或回车跳转", "Filter results, double-click or Enter to jump"),
    "NavDialog.s3": ("按显示文本过滤", "Filter by display text"),
    "NavDialog.s4": ("跳转到选中项", "Jump to selected"),
    "NavDialog.s5": ("关闭", "Close"),
    "NavDialog.s6": ("{0} 项结果", "{0} result(s)"),
}

files = sorted(f for f in os.listdir(D) if f.startswith("messages") and f.endswith(".properties"))
base = "messages.properties"
for fn in files:
    p = os.path.join(D, fn)
    s = io.open(p, encoding="utf-8").read()
    lines = s.split("\n")
    existing = set()
    for ln in lines:
        if "=" in ln:
            existing.add(ln.split("=", 1)[0].strip())
    is_zh = fn == base
    add = []
    for k, (zh, en) in KEYS.items():
        if k in existing:
            continue
        val = zh if is_zh else en
        # 值首尾空格转 \u0020（项目惯例）
        if val.startswith(" "): val = "\\u0020" + val[1:]
        if val.endswith(" "): val = val[:-1] + "\\u0020"
        add.append(k + "=" + val)
    if add:
        if s and not s.endswith("\n"):
            s += "\n"
        s += "\n# v3.7.0 wxr 代码导航\n" + "\n".join(add) + "\n"
        io.open(p, "w", encoding="utf-8").write(s)
        print(fn, "+" + str(len(add)))
    else:
        print(fn, "no change")
