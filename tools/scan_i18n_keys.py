# -*- coding: utf-8 -*-
# wxr 2026-12-04: 扫描源码中 I18n key 引用 vs 各资源文件，找缺失 key
import re, io, os, sys

SRC = r"D:\wxr-tools\decompiler-cn\src"
RES = r"D:\wxr-tools\decompiler-cn\res\i18n"

used = set()
pat = re.compile(r'I18n\.t[f]?\(\s*"([A-Za-z0-9_.\-]+)"')
for root, dirs, files in os.walk(SRC):
    for fn in files:
        if fn.endswith(".java"):
            p = os.path.join(root, fn)
            txt = io.open(p, encoding="utf-8", errors="ignore").read()
            for m in pat.finditer(txt):
                used.add(m.group(1))

def load_keys(path):
    ks = set()
    if not os.path.isfile(path):
        return ks
    for line in io.open(path, encoding="utf-8", errors="ignore"):
        line = line.strip()
        if line and not line.startswith("#") and "=" in line:
            ks.add(line.split("=", 1)[0].strip())
    return ks

out = []
for suffix, name in [("", "zh(base)"), ("_en", "en"), ("_ja", "ja"), ("_ko", "ko")]:
    ks = load_keys(os.path.join(RES, "messages%s.properties" % suffix))
    missing = sorted(used - ks)
    extra = sorted(ks - used)
    out.append("== %s: used=%d keys=%d missing-in-file=%d" % (name, len(used), len(ks), len(missing)))
    for k in missing:
        out.append("  MISS: " + k)

out.append("")
out.append("zh 中未被代码引用的 key 数: %d（仅参考）" % len(load_keys(os.path.join(RES, 'messages.properties')) - used))

io.open(r"D:\wxr-tools\decompiler-cn\build\_i18n_missing.txt", "w", encoding="utf-8").write("\n".join(out))
print("done", len(used))
