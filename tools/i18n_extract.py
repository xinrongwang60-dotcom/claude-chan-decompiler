# -*- coding: utf-8 -*-
"""i18n 抽取替换脚本（v3.0.0，作者 wxr）

扫描目标 Java 文件里的中文字符串字面量：
  1. 相同文案全局合并 → 生成 res/i18n/messages_zh.properties（key → 中文原文）
  2. 源码中把 "中文" 原位替换为 I18n.t("key")（拼接串也逐段替换，结构不动）
  3. 缺 import 自动补；报告拼接/可疑位置供人工复核

用法: python i18n_extract.py            # 处理默认文件清单
      python i18n_extract.py --dry     # 只报告不写
"""
import io
import os
import re
import sys

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(BASE, 'src', 'cn', 'wxr', 'decompiler')
RES_DIR = os.path.join(BASE, 'res', 'i18n')
ZH_PATH = os.path.join(RES_DIR, 'messages_zh.properties')

# 本轮接入 i18n 的文件（ui 包全部 + Main；core/engine 下一轮）
TARGETS = [
    'ui/MainFrame.java', 'ui/CodeView.java', 'ui/ApkInfoDialog.java', 'ui/DepsDialog.java',
    'ui/DiffDialog.java', 'ui/EngineDialog.java', 'ui/HistoryDialog.java', 'ui/NewFileDialog.java',
    'ui/ProgressDialog.java', 'ui/ReplaceDialog.java',     'ui/RetraceDialog.java', 'ui/SearchPanel.java',
    'ui/ThemeManager.java', 'ui/ModernMenuUI.java', 'ui/ModernUI.java', 'ui/Syntax.java',
    'Main.java',
]

CN = re.compile(r'"((?:[^"\\\n]|\\.)*)"')          # 字符串字面量
HAS_CN = re.compile(r'[\u4e00-\u9fff]')
LINE_COMMENT = re.compile(r'//')                    # 行注释起点
BLOCK_START, BLOCK_END = '/*', '*/'

str_map = {}      # 中文原文 -> key（全局合并）
key_text = {}     # key -> 中文原文（写资源文件用）
key_order = []    # key 生成顺序
report = []       # 需要人工复核的位置


def esc_props(s):
    return s.replace('\\', '\\\\').replace('=', '\\=').replace(':', '\\:').replace('\n', '\\n')


def load_existing():
    """已存在的 zh 资源（重复运行时保持 key 稳定）"""
    if os.path.isfile(ZH_PATH):
        with io.open(ZH_PATH, 'r', encoding='utf-8') as f:
            for line in f:
                line = line.strip()
                if not line or line.startswith('#') or '=' not in line:
                    continue
                k, v = line.split('=', 1)
                v = v.replace('\\n', '\n').replace('\\=', '=').replace('\\:', ':').replace('\\\\', '\\')
                str_map[v] = k
                key_text[k] = v
                key_order.append(k)


def key_for(text, cls):
    if text in str_map:
        return str_map[text]
    k = '%s.s%d' % (cls, len(key_order) + 1)
    str_map[text] = k
    key_text[k] = text
    key_order.append(k)
    return k


def strip_block_comments(line, in_block):
    """返回 (纯代码文本, 是否仍在块注释中)；用于判断匹配是否在注释里"""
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


def process_file(rel, dry):
    path = os.path.join(SRC, rel)
    with io.open(path, 'r', encoding='utf-8') as f:
        lines = f.read().split('\n')
    cls = os.path.basename(rel)[:-5]
    changed = 0
    in_block = False
    for idx, line in enumerate(lines):
        code, in_block = strip_block_comments(line, in_block)
        if not HAS_CN.search(code):
            continue
        m = CN.search(code)
        if not m:
            continue  # 整行只有注释中文，跳过
        new_line = line
        pos_offset = 0
        for m2 in CN.finditer(code):
            text = m2.group(1)
            if not HAS_CN.search(text):
                continue
            raw = m2.group(0)
            # 行注释之后的匹配跳过：code 已经把 // 后内容剥掉，天然安全
            k = key_for(text, cls)
            repl = 'I18n.t("%s")' % k
            # 在 new_line 里定位 raw（code 与 line 前缀位置一致，因为块注释截断后前面部分原样）
            p = new_line.find(raw, pos_offset)
            if p < 0:
                continue
            # 判断这个匹配是否处于行注释之后（code 里没它说明在注释内）
            cp = code.find(raw)
            if cp < 0:
                continue
            new_line = new_line[:p] + repl + new_line[p + len(raw):]
            pos_offset = p + len(repl)
            changed += 1
            # 拼接串提示
            rest = code[m2.end():]
            if rest and rest[0] == '"':
                report.append('%s:%d 拼接串紧邻，需人工复核' % (rel, idx + 1))
        if new_line != line:
            lines[idx] = new_line
    # 补 import
    body = '\n'.join(lines)
    if changed and 'package cn.wxr.decompiler.ui;' in body and 'import cn.wxr.decompiler.core.I18n;' not in body:
        body = body.replace('package cn.wxr.decompiler.ui;',
                            'package cn.wxr.decompiler.ui;\n\nimport cn.wxr.decompiler.core.I18n;', 1)
    if changed and not dry:
        with io.open(path, 'w', encoding='utf-8', newline='\n') as f:
            f.write(body)
    return changed


def main():
    dry = '--dry' in sys.argv
    load_existing()
    total = 0
    for rel in TARGETS:
        n = process_file(rel, dry)
        total += n
        if n:
            print('%-28s %d 处' % (rel, n))
    print('TOTAL %d 处, 资源 key %d 个' % (total, len(str_map)))
    if not dry:
        if not os.path.isdir(RES_DIR):
            os.makedirs(RES_DIR)
        with io.open(ZH_PATH, 'w', encoding='utf-8', newline='\n') as f:
            f.write('# v3.0.0 界面文案（中文，默认/回退基准）\n')
            for k in key_order:
                f.write('%s=%s\n' % (k, esc_props(key_text[k])))
        print('zh 资源已写入', ZH_PATH)
    if report:
        print('---- 需人工复核 ----')
        for r in report:
            print(r)


if __name__ == '__main__':
    main()
