# -*- coding: utf-8 -*-
"""修复 properties 值的前导空格（保留尾随空格）：Java Properties.load 会吃掉 = 后的空白。"""
import io
import glob

for path in glob.glob(r'res/i18n/messages*.properties'):
    out = []
    changed = 0
    for line in io.open(path, encoding='utf-8'):
        raw = line.rstrip('\n')
        stripped = raw.strip()
        if not stripped or stripped.startswith('#') or '=' not in raw:
            out.append(raw)
            continue
        i = raw.find('=')
        k, v = raw[:i], raw[i + 1:]
        if v.startswith(' '):
            v = '\\u0020' + v.lstrip(' ')
            changed += 1
        out.append(k + '=' + v)
    io.open(path, 'w', encoding='utf-8', newline='\n').write('\n'.join(out) + '\n')
    print(path, 'fixed', changed)
