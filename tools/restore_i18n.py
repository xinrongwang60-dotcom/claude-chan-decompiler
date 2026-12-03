# -*- coding: utf-8 -*-
"""从 git 原始源码重建 zh 资源（修复 fix 脚本剥掉的尾随空格），并同步 en/ja/ko 的空格。
复刻 i18n_extract.py 的抽取与 key 分配逻辑。作者 wxr，2026-12-03"""
import io
import os
import re
import subprocess

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(BASE, 'src', 'cn', 'wxr', 'decompiler')
RES = os.path.join(BASE, 'res', 'i18n')

TARGETS = [
    'ui/MainFrame.java', 'ui/CodeView.java', 'ui/ApkInfoDialog.java', 'ui/DepsDialog.java',
    'ui/DiffDialog.java', 'ui/EngineDialog.java', 'ui/HistoryDialog.java', 'ui/NewFileDialog.java',
    'ui/ProgressDialog.java', 'ui/ReplaceDialog.java', 'ui/RetraceDialog.java', 'ui/SearchPanel.java',
    'ui/ThemeManager.java', 'ui/ModernMenuUI.java', 'ui/ModernUI.java', 'ui/Syntax.java',
    'Main.java',
]

CN = re.compile(r'"((?:[^"\\\n]|\\.)*)"')
HAS_CN = re.compile(r'[\u4e00-\u9fff]')

BLOCK_START, BLOCK_END = '/*', '*/'


def strip_block_comments(line, in_block):
    out = []
    i = 0
    while i < len(line):
        if in_block:
            e = line.find(BLOCK_END, i)
            if e < 0:
                return ''.join(out), True
            i = e + 2
            in_block = False
        else:
            s = line.find(BLOCK_START, i)
            c = line.find('//', i)
            if s < 0 and c < 0:
                out.append(line[i:])
                break
            if 0 <= c and (s < 0 or c < s):
                out.append(line[i:c])
                break
            out.append(line[i:s])
            i = s + 2
            in_block = True
    return ''.join(out), in_block


def git_show(rel):
    p = 'src/cn/wxr/decompiler/' + rel.replace('\\', '/')
    r = subprocess.run(['git', 'show', 'HEAD:' + p], cwd=BASE, capture_output=True)
    return r.stdout.decode('utf-8')


def extract(rel):
    """返回按出现顺序的中文字符串列表（与 i18n_extract 的遍历顺序一致）"""
    text = git_show(rel)
    lines = text.split('\n')
    found = []
    in_block = False
    for line in lines:
        code, in_block = strip_block_comments(line, in_block)
        if not HAS_CN.search(code):
            continue
        for m in CN.finditer(code):
            t = m.group(1)
            if HAS_CN.search(t):
                found.append(t)
    return found


def parse_props(path):
    d = {}
    order = []
    for line in io.open(path, encoding='utf-8'):
        raw = line.rstrip('\n')
        st = raw.strip()
        if not st or st.startswith('#') or '=' not in raw:
            continue
        i = raw.find('=')
        k, v = raw[:i], raw[i + 1:]
        v = v.replace('\\u0020', ' ').replace('\\n', '\n').replace('\\=', '=').replace('\\:', ':').replace('\\\\', '\\')
        d[k] = v
        order.append(k)
    return d, order


# 1) 按原始顺序重建 key→text
str_map = {}
rebuilt = {}
for rel in TARGETS:
    cls = os.path.basename(rel)[:-5]
    for text in extract(rel):
        if text not in str_map:
            k = '%s.s%d' % (cls, len(str_map) + 1)
            str_map[text] = k
            rebuilt[k] = text

# 2) 读当前四份资源
cur, order = parse_props(os.path.join(RES, 'messages.properties'))
langs = {}
for lg in ('en', 'ja', 'ko'):
    langs[lg] = parse_props(os.path.join(RES, 'messages_%s.properties' % lg))[0]

# 3) 修正 zh：用重建值覆盖（恢复空格）
fixed_zh = 0
for k, v in rebuilt.items():
    if k in cur and cur[k] != v:
        cur[k] = v
        fixed_zh += 1
new_keys = [k for k in rebuilt if k not in cur]
for k in new_keys:
    cur[k] = rebuilt[k]
    order.append(k)

# 4) en/ja/ko 空格对齐：zh 有前导/尾随空格则语言包也补
fixed_lang = {}
for lg, d in langs.items():
    n = 0
    for k, zv in rebuilt.items():
        if k not in d:
            continue
        v = d[k]
        if zv.endswith(' ') and not v.endswith(' '):
            v = v + ' '
            n += 1
        if zv.startswith(' ') and not v.startswith(' '):
            v = ' ' + v
            n += 1
        d[k] = v
    fixed_lang[lg] = n


def esc(s):
    return s.replace('\\', '\\\\').replace('=', '\\=').replace(':', '\\:').replace('\n', '\\n')


def esc_keep_space(s):
    out = esc(s)
    if out.startswith(' '):
        out = '\\u0020' + out[1:]
    return out


with io.open(os.path.join(RES, 'messages.properties'), 'w', encoding='utf-8', newline='\n') as f:
    f.write('# v3.0.0 界面文案（中文，默认/回退基准）\n')
    for k in order:
        f.write('%s=%s\n' % (k, esc_keep_space(cur[k])))

for lg, d in langs.items():
    with io.open(os.path.join(RES, 'messages_%s.properties' % lg), 'w', encoding='utf-8', newline='\n') as f:
        f.write('# v3.0.0 UI texts\n')
        for k, v in d.items():
            f.write('%s=%s\n' % (k, esc_keep_space(v)))

print('rebuilt keys=%d, zh fixed=%d, new=%d' % (len(rebuilt), fixed_zh, len(new_keys)))
for lg, n in fixed_lang.items():
    print('%s space-fixed=%d' % (lg, n))
