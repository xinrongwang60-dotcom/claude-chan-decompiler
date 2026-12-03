# -*- coding: utf-8 -*-
# wxr 2026-12-04: 修正 OpenCC s2twp 的少数大陆化转换（全局→全域 等），带异常捕获
import io, traceback

RES = r"D:\wxr-tools\decompiler-cn\res\i18n\messages_zh_TW.properties"
OUT = r"D:\wxr-tools\decompiler-cn\build\_zhtw_fix.txt"
try:
    t = io.open(RES, encoding="utf-8").read()
    for a, b in [(u"\u5168\u57df\u6027", u"\u5168\u57df"), (u"\u5168\u5c40\u6027", u"\u5168\u57df")]:
        t = t.replace(a, b)
    io.open(RES, "w", encoding="utf-8").write(t)
    io.open(OUT, "w", encoding="utf-8").write("fixed ok")
except Exception:
    io.open(OUT, "w", encoding="utf-8").write(traceback.format_exc())
