# -*- coding: utf-8 -*-
r"""
v3.8.0 wxr 2026-12-04：精确修复 i18n properties 的反斜杠转义（最终版）。

【Java Properties 转义语义】
  文件里 \\n   (2反斜杠+n)  →  值 = 字面反斜杠 + 字母 n   （界面显示 "\\n"，错）
  文件里 \n    (1反斜杠+n)  →  值 = 真正的换行 LF            （界面正常，对）
  文件里 \\\n  (3反斜杠+n)  →  值 = 字面反斜杠 + LF          （半错）
  文件里 \x                →  非法转义，Properties 抛异常或吞掉，危险

【本项目实测到的三种混乱状态】
  zh 基准包：118 处 2反斜杠+n  → 界面整段挤成一行、满屏字面 "\\n"   ← 主 bug
  en 包    ：119 处 2反斜杠+n  → 同上
  ja/ko    ：  7 处 2反斜杠+n  → 同上
  de/es/fr/it/pt/ru/vi：仅 FindReplaceDialog.s2 用 3反斜杠，该 key 语义是
       "要显示字面 \\n \\r \\t \\0 给用户看"，需要保持显示字面

【修复策略 —— 按语义分三类处理，不做全局暴力替换】
  A 类（占绝大多数）：2反斜杠+n  →  1反斜杠+n   （真换行）
     例：MainFrame.s51 欢迎页、s27/s44/s175 等提示语
  B 类（仅 FindReplaceDialog.s2）：需要界面【显示】字面 "\\n \\r \\t \\0 \\x"
     → 统一成 1反斜杠+n/r/t/0/x? 不行，那会被解析成控制字符。
     → 正解：2反斜杠+n 解析后是"字面反斜杠+n"，正是要显示的。
        所以 B 类只需把 3反斜杠 降为 2反斜杠，把 1反斜杠 升为 2反斜杠。
  C 类：其它转义（\: \= \\ \" \u0020）保持原样不动

【安全措施】
  - 改前自动备份到 _bak_i18n_380/
  - 改后用真实 java.util.Properties 复核（tools/probe_i18n_escape.py）
  - 幂等：已正确的文件重复执行不产生变更
"""
import io
import os
import re
import shutil
import sys

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
I18N = os.path.join(BASE, 'res', 'i18n')
BAK = os.path.join(BASE, '_bak_i18n_380')

# B 类：语义上要"显示字面转义符"的 key
LITERAL_ESCAPE_KEYS = {'FindReplaceDialog.s2'}

# B 类里需要显示的转义符（补成 2 反斜杠）
LITERAL_CHARS = 'nrt0x'

KV = re.compile(r'^([^=:#\s][^=:]*?)\s*([=:])')


def split_kv(line):
    m = KV.match(line)
    if not m:
        return None
    return m.group(1), m.group(2), line[m.end():]


def fix_normal(value):
    """A 类：把 2反斜杠+n（以及 3反斜杠+n）统一成 1反斜杠+n，即真换行。

    只针对 n/r/t 这三个换行类字符，其余转义原样保留。
    """
    # 3 反斜杠 + n  → 先压成 2 反斜杠 + n（字面反斜杠+n），再压成 1 反斜杠+n
    for _ in range(3):
        value = re.sub(r'\\{3,}([nrt])', lambda m: '\\' + m.group(1), value)
    # 2 反斜杠 + n  →  1 反斜杠 + n
    value = re.sub(r'\\{2}([nrt])', lambda m: '\\' + m.group(1), value)
    return value


def fix_literal(value):
    """B 类：让界面显示字面 "\\n \\r \\t \\0 \\x"。

    Properties 解析规则：2反斜杠+n → 字面反斜杠+n  ← 正是要显示的效果
    所以统一把 1 或 3 反斜杠都补齐成 2 反斜杠。
    """
    for ch in LITERAL_CHARS:
        # 3+ 反斜杠 → 2 反斜杠
        value = re.sub(r'\\{3,}%s' % ch,
                       lambda m, c=ch: '\\\\' + c, value)
        # 1 反斜杠 → 2 反斜杠（负向前瞻确保不重复处理已有的 2 反斜杠）
        value = re.sub(r'(?<!\\)\\%s' % ch,
                       lambda m, c=ch: '\\\\' + c, value)
    return value


def process(path, write=True):
    src = io.open(path, encoding='utf-8').read()
    out_lines = []
    changed = 0
    for line in src.split('\n'):
        kv = split_kv(line)
        if kv is None:
            out_lines.append(line)
            continue
        key, sep, value = kv
        if key in LITERAL_ESCAPE_KEYS:
            new = fix_literal(value)
        else:
            new = fix_normal(value)
        if new != value:
            changed += 1
        out_lines.append(key + sep + new)
    out = '\n'.join(out_lines)
    # 幂等保护：若与原文相同则不写
    if out != src and write:
        io.open(path, 'w', encoding='utf-8').write(out)
    return changed


def backup():
    if os.path.isdir(BAK):
        return
    os.makedirs(BAK)
    for name in os.listdir(I18N):
        if name.startswith('messages') and name.endswith('.properties'):
            shutil.copy2(os.path.join(I18N, name), os.path.join(BAK, name))
    print('已备份到 %s' % BAK)


def main():
    backup()
    total = 0
    for name in sorted(os.listdir(I18N)):
        if not name.startswith('messages') or not name.endswith('.properties'):
            continue
        n = process(os.path.join(I18N, name))
        total += n
        print('%-28s 修正 %d 行' % (name, n))
    print('---- 合计 %d ----' % total)
    # 幂等自检：再跑一次应当为 0
    again = 0
    for name in sorted(os.listdir(I18N)):
        if name.startswith('messages') and name.endswith('.properties'):
            again += process(os.path.join(I18N, name))
    print('幂等自检（应为 0）：%d' % again)


if __name__ == '__main__':
    main()
