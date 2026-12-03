# -*- coding: utf-8 -*-
# wxr 2026-12-04: 验证 opencc 是否可用（绝对路径写结果）
import io, traceback

OUT = r"D:\wxr-tools\decompiler-cn\build\_opencc_ok.txt"
try:
    from opencc import OpenCC
    cc = OpenCC("s2twp")
    sample = cc.convert("设置中心·语言切换·反编译·历史备份·外部编辑器·引擎")
    io.open(OUT, "w", encoding="utf-8").write("OK\n" + sample)
except Exception:
    io.open(OUT, "w", encoding="utf-8").write("FAIL\n" + traceback.format_exc())
