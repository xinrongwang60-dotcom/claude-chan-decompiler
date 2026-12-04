# -*- coding: utf-8 -*-
"""
v3.8.0 wxr 2026-12-04：扫描 i18n 值里的反斜杠序列上下文（只读，不改文件）。

目的：为"降级/升级转义"补丁确定精确边界，避免误伤真正需要显示字面反斜杠的文案。
"""
import io
import os
import re
import collections

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
I18N = os.path.join(BASE, 'res', 'i18n')

# 不需要显示字面反斜杠的例外 key（要显示 \n \r \t \0 \x 提示符）
LITERAL_KEYS = {'FindReplaceDialog.s2'}

# 统计所有 "反斜杠 + 字符" 组合
PAT = re.compile(r'(\\+)(.)?')


def scan(path):
    s = io.open(path, encoding='utf-8').read()
    counter = collections.Counter()
    tail = []
    samples = {}
    for raw in s.split('\n'):
        if '=' not in raw:
            continue
        key, value = raw.split('=', 1)
        # 找连续反斜杠段
        for m in re.finditer(r'\\+(.)', value):
            n = len(m.group(0)) - len(m.group(1))
            nxt = m.group(1)
            counter[(n, nxt)] += 1
            samples.setdefault((n, nxt), []).append((key, value[:70]))
        # 行尾反斜杠
        if value.endswith('\\'):
            tail.append((key, value[-40:]))
    return counter, tail, samples


def main():
    print('=' * 90)
    print('(反斜杠个数, 后续字符) -> 出现次数   [\\uXXXX 已排除]')
    print('=' * 90)
    for name in sorted(os.listdir(I18N)):
        if not name.startswith('messages') or not name.endswith('.properties'):
            continue
        counter, tail, samples = scan(os.path.join(I18N, name))
        print('\n--- %s ---' % name)
        for (n, nxt), cnt in sorted(counter.items(), key=lambda x: (-x[1])):
            if nxt == 'u':
                continue
            keys = [k for k, _ in samples[(n, nxt)]]
            print('  \\ x%d + %-4r  x%-4d  例: %s' %
                  (n, nxt, cnt, ','.join(keys[:4])))
        if tail:
            print('  !! 行尾反斜杠 %d 处: %s' % (len(tail),
                  ','.join(k for k, _ in tail[:6])))


if __name__ == '__main__':
    main()
