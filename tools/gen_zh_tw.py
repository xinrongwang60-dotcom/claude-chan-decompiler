# -*- coding: utf-8 -*-
# wxr 2026-12-04: 用 OpenCC 生成 messages_zh_TW.properties（简→繁台湾正体+常用词转换）
import io, os

OUT = r"D:\wxr-tools\decompiler-cn\build\_zh_tw_result.txt"
RES = r"D:\wxr-tools\decompiler-cn\res\i18n"
try:
    from opencc import OpenCC
    cc = OpenCC("s2twp")

    src = io.open(os.path.join(RES, "messages.properties"), encoding="utf-8").read().splitlines(True)
    out_lines = []
    for line in src:
        st = line.rstrip("\n")
        if st.startswith("#") or "=" not in st or not st.strip():
            out_lines.append(line)
            continue
        k, v = st.split("=", 1)
        # 只转换值；\u0020 转义占位不动；值里的「·」等符号保留
        out_lines.append(k + "=" + cc.convert(v) + "\n")
    io.open(os.path.join(RES, "messages_zh_TW.properties"), "w", encoding="utf-8").write("".join(out_lines))
    io.open(OUT, "w", encoding="utf-8").write(
        "OK lines=%d\nsample:\n%s" % (len(out_lines), "".join(out_lines[700:720]).encode("utf-8").decode("utf-8")))
except Exception:
    import traceback
    io.open(OUT, "w", encoding="utf-8").write("FAIL\n" + traceback.format_exc())
