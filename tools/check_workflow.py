# -*- coding: utf-8 -*-
"""
tools/check_workflow.py —— v3.8.0 wxr：校验 .github/workflows/*.yml 的重复键

开发者：wxr
联系邮箱：2807660832@qq.com
更新时间：2026-12-04（v3.8.0）

背景：
    v3.8.0 之前 release.yml 出现过同一个 with: 块里写两个 path: 的情况。
    YAML 里重复键后者覆盖前者，GitHub 收到后直接 422，整个 workflow 起不来，
    而且本地肉眼看不出来（两个 path 长得都很正常）。

    这里自己写了一个 YAML 子集解析器（workflow 用到的语法就那么几种），
    目的只有一个：把「同一个映射块里的重复键」精确揪出来。
    刻意不依赖 PyYAML——PyYAML 默认允许重复键并静默覆盖，反而查不出这类问题；
    而且 CI 上不想为了一个检查器去 pip install。

用法：
    python tools/check_workflow.py
"""
import os
import re
import sys

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
WF_DIR = os.path.join(BASE, ".github", "workflows")
OUT = os.path.join(BASE, "_wf_check.txt")

lines = []


def log(s):
    lines.append(s)


class Line(object):
    __slots__ = ("no", "indent", "text", "raw")

    def __init__(self, no, raw):
        self.no = no
        self.raw = raw
        self.indent = len(raw) - len(raw.lstrip(" "))
        self.text = raw.strip()


def read_lines(path):
    out = []
    with open(path, "r", encoding="utf-8") as f:
        for i, raw in enumerate(f, 1):
            raw = raw.rstrip("\n").rstrip("\r")
            if not raw.strip():
                continue
            s = raw.strip()
            if s.startswith("#"):
                continue
            out.append(Line(i, raw))
    return out


def split_key(text):
    """'key: value' -> (key, value)；不是 key 形式返回 (None, text)。"""
    if ":" not in text:
        return None, text
    k, v = text.split(":", 1)
    k = k.strip()
    if not k:
        return None, text
    # key 里不能有空格（workflow 里合法 key 都不含空格）
    if " " in k:
        return None, text
    if k.startswith(("-", "?", "!")):
        return None, text
    return k, v.strip()


def parse(lines, i, indent):
    """解析 indent 层级的块，返回 (kind, value, next_i, dups)。

    kind: 'map' 或 'seq'
    value: dict / list
    dups: 该块及其所有嵌套层级里发现的重复键列表（统一冒泡到顶层）
    """
    if i >= len(lines):
        return None, None, i, []
    if lines[i].text.startswith("- "):
        return parse_seq(lines, i, lines[i].indent)
    return parse_map(lines, i, indent)


def parse_map(lines, i, indent):
    """解析缩进为 indent 的映射块。"""
    result = {}
    dups = []
    while i < len(lines):
        ln = lines[i]
        if ln.indent < indent:
            break
        if ln.indent > indent:
            # 跳过多余缩进（正常不会发生，容错）
            i += 1
            continue
        if ln.text.startswith("- "):
            break
        key, val = split_key(ln.text)
        if key is None:
            i += 1
            continue
        if key in result:
            dups.append((ln.no, key, result[key][0]))
        result[key] = (ln.no, val)
        i += 1
        # 块标量（| / >）或嵌套块
        if val in ("|", ">", "|-", ">-", "|+", ">+"):
            # 块标量内容缩进更深，全部跳过
            while i < len(lines) and lines[i].indent > indent:
                i += 1
            continue
        if val == "":
            # 可能是嵌套块，也可能是空值
            if i < len(lines) and lines[i].indent > indent:
                _, sub, i, sub_dups = parse(lines, i, lines[i].indent)
                result[key] = (ln.no, sub)
                dups.extend(sub_dups)
            elif (i < len(lines) and lines[i].indent == indent
                  and lines[i].text.startswith("- ")):
                # 序列与父键同缩进（YAML 允许）
                _, sub, i, sub_dups = parse(lines, i, indent)
                result[key] = (ln.no, sub)
                dups.extend(sub_dups)
            else:
                result[key] = (ln.no, "")
            continue
    return "map", (result, dups), i, dups


def parse_seq(lines, i, indent):
    """解析缩进为 indent 的序列块（每项以 '- ' 开头）。"""
    items = []
    dups = []
    while i < len(lines):
        ln = lines[i]
        if ln.indent < indent:
            break
        if ln.indent > indent:
            i += 1
            continue
        if not ln.text.startswith("- "):
            break
        body = ln.text[2:].strip()
        # 该项的映射内容起始缩进 = indent + 2（"- " 占 2 字符）
        item_indent = indent + 2
        key, val = split_key(body)
        if key is None:
            # 纯标量项
            items.append(body)
            i += 1
            continue
        # 项本身是一个映射：先看这一项的兄弟键（同为 item_indent 缩进）
        sub_result = {}
        item_no = ln.no
        if key in sub_result:
            pass
        sub_result[key] = (item_no, val)
        i += 1
        if val in ("|", ">", "|-", ">-", "|+", ">+"):
            while i < len(lines) and lines[i].indent > indent:
                i += 1
        elif val == "":
            if i < len(lines) and lines[i].indent > item_indent:
                _, sub, i, sub_dups = parse(lines, i, lines[i].indent)
                sub_result[key] = (item_no, sub)
                dups.extend(sub_dups)
            elif (i < len(lines) and lines[i].indent == item_indent
                  and lines[i].text.startswith("- ")):
                _, sub, i, sub_dups = parse(lines, i, item_indent)
                sub_result[key] = (item_no, sub)
                dups.extend(sub_dups)
        # 继续读同一条目的其它键
        while i < len(lines) and lines[i].indent == item_indent and not lines[i].text.startswith("- "):
            l2 = lines[i]
            k2, v2 = split_key(l2.text)
            if k2 is None:
                i += 1
                continue
            if k2 in sub_result:
                dups.append((l2.no, k2, sub_result[k2][0]))
            sub_result[k2] = (l2.no, v2)
            i += 1
            if v2 in ("|", ">", "|-", ">-", "|+", ">+"):
                while i < len(lines) and lines[i].indent > item_indent:
                    i += 1
            elif v2 == "":
                if i < len(lines) and lines[i].indent > item_indent:
                    _, sub, i, sub_dups = parse(lines, i, lines[i].indent)
                    sub_result[k2] = (l2.no, sub)
                    dups.extend(sub_dups)
                elif (i < len(lines) and lines[i].indent == item_indent
                      and lines[i].text.startswith("- ")):
                    _, sub, i, sub_dups = parse(lines, i, item_indent)
                    sub_result[k2] = (l2.no, sub)
                    dups.extend(sub_dups)
        items.append(sub_result)
    return "seq", (items, dups), i, dups


def collect_dups(value, out):
    """递归收集所有嵌套层级里的重复键。"""
    if isinstance(value, tuple) and len(value) == 2 and isinstance(value[1], list):
        return
    if isinstance(value, dict):
        for k, v in value.items():
            if isinstance(v, tuple) and len(v) == 2:
                collect_dups(v[1], out)
    elif isinstance(value, list):
        for it in value:
            collect_dups(it, out)


def find_dups(path):
    rows = read_lines(path)
    problems = []
    if not rows:
        return problems
    _, _, _, dups = parse(rows, 0, rows[0].indent)
    for no, key, first in dups:
        problems.append("  L%d: 重复键 '%s'（同块内已出现于 L%d）" % (no, key, first))
    return problems


def check_tabs(path):
    bad = []
    with open(path, "r", encoding="utf-8") as f:
        for i, raw in enumerate(f, 1):
            if "\t" in raw[:len(raw) - len(raw.lstrip())]:
                bad.append(i)
    return bad


def main():
    ok = True
    if not os.path.isdir(WF_DIR):
        log("!! 找不到 workflow 目录")
        _dump()
        return 1
    for fn in sorted(os.listdir(WF_DIR)):
        if not fn.endswith((".yml", ".yaml")):
            continue
        p = os.path.join(WF_DIR, fn)
        log("=== %s ===" % fn)
        tabs = check_tabs(p)
        if tabs:
            ok = False
            log("  [FAIL] L%s 使用了 Tab 缩进（YAML 不允许）" % tabs)
        else:
            log("  [OK ] 无 Tab 缩进")
        try:
            dups = find_dups(p)
        except Exception as e:  # noqa: BLE001
            ok = False
            log("  [FAIL] 解析异常: %r" % (e,))
            continue
        if dups:
            ok = False
            log("  [FAIL] 重复键:")
            for d in dups:
                log(d)
        else:
            log("  [OK ] 无重复键")
        with open(p, "r", encoding="utf-8") as f:
            txt = f.read()
        log("  jobs=%d  steps=%d" % (
            sum(1 for l in txt.splitlines() if re.match(r"^  [A-Za-z_][\w\-]*:$", l)),
            txt.count("- name:")))
    log("")
    log("workflow syntax check: %s" % ("PASS" if ok else "FAIL"))
    _dump()
    return 0 if ok else 1


def _dump():
    with open(OUT, "w", encoding="utf-8") as f:
        f.write("\n".join(lines))


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception:  # noqa: BLE001
        import traceback
        log("FATAL")
        log(traceback.format_exc())
        _dump()
        sys.exit(2)
