# -*- coding: utf-8 -*-
"""
v3.8.0 wxr 2026-12-04：分析 i18n properties 里的反斜杠转义现状。

背景：
  Java Properties.load() 的转义规则：
    文件里 "\\\\n"（两反斜杠+n）→ 解析结果是【字面反斜杠 + 字母 n】（两个字符）
    文件里 "\\n"  （一反斜杠+n）  → 解析结果是【真正的换行符 LF】
  当前项目多处写成 "\\\\n"，导致欢迎页等文案在界面上打印出字面 "\n"，
  整段文字挤成一行，观感很差（用户 v3.8.0 反馈"文字描述观感差"）。

本脚本只做只读分析，输出每种转义的实际分布，供后续修复脚本参考。
"""
import io
import glob
import os
import re
import collections

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
I18N = os.path.join(BASE, 'res', 'i18n')

# properties 语法里，\ 后面能跟这些字符（\u 开头是 unicode 转义）
SIMPLE_ESC = set('nrtf\\"\'=:!# \t')


def scan(path):
    """返回 (统计字典, 需要关注的行列表)"""
    s = io.open(path, encoding='utf-8').read()
    stat = collections.Counter()
    lines = []
    for raw in s.split('\n'):
        # 只看值部分（第一个未被转义的 = 之后）
        m = re.match(r'^([^=:#\s]*)\s*[=:](.*)$', raw)
        if not m:
            continue
        key = m.group(1)
        val = m.group(2)
        if '\\' not in val:
            continue
        # 统计值里的转义序列
        i = 0
        while i < len(val):
            if val[i] == '\\' and i + 1 < len(val):
                c = val[i + 1]
                if c == 'u':
                    stat['\\uXXXX'] += 1
                    i += 6
                    continue
                if c == 'n':
                    stat['LF-real'] += 1
                elif c == 'r':
                    stat['CR-real'] += 1
                elif c == 't':
                    stat['TAB-real'] += 1
                elif c in '01234567':
                    stat['OCTAL'] += 1
                elif c == 'x':
                    stat['HEX-invalid-in-props'] += 1
                else:
                    stat['other:' + c] += 1
                i += 2
                continue
            i += 1
        lines.append((key, val))
    return stat, lines


def main():
    files = sorted(glob.glob(os.path.join(I18N, 'messages*.properties')))
    print('=' * 78)
    print('转义分布（LF-real = 文件里单反斜杠 n，解析为真换行）')
    print('=' * 78)
    for f in files:
        stat, lines = scan(f)
        name = os.path.basename(f)
        # 只统计"字面反斜杠+n"的行数：值里出现 \\n 两字符
        s = io.open(f, encoding='utf-8').read()
        literal = len(re.findall(r'\\\\n', s))
        print('%-28s literal-\\n=%-4d %s' % (name, literal, dict(stat)))

    print()
    print('=' * 78)
    print('zh 基准包：含字面 \\n（两字符反斜杠+n）的 key 清单')
    print('=' * 78)
    zh = os.path.join(I18N, 'messages.properties')
    s = io.open(zh, encoding='utf-8').read()
    for raw in s.split('\n'):
        if '\\\\n' in raw and '=' in raw:
            k = raw.split('=', 1)[0]
            print('  ', k)


if __name__ == '__main__':
    main()
