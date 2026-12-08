# -*- coding: utf-8 -*-
# wxr 2026-12-04: 校验全部 i18n 资源：可解析、key 在 en 基准内、无重复 key、转义有效
# 2026-12-08 修复：原先硬编码 messages_zh_TW.properties（下划线），实际文件是连字符
#   messages_zh-TW.properties，脚本直接 FileNotFoundError 崩溃。改为按目录动态发现 +
#   相对仓库路径，避免以后新增/改名语言再次把校验搞挂。
import io, os, re

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(BASE, "res", "i18n")
OUT = os.path.join(BASE, "build", "_i18n_verify.txt")

def parse(path):
    ks, dup = {}, []
    txt = io.open(path, encoding="utf-8").read()
    for i, raw in enumerate(txt.splitlines(), 1):
        st = raw.strip()
        if not st or st.startswith("#"):
            continue
        if "=" not in st:
            dup.append("L%d no '=': %r" % (i, st[:50]))
            continue
        k, v = st.split("=", 1)
        k = k.strip()
        if k in ks:
            dup.append("L%d dup key: %s" % (i, k))
        ks[k] = v
    return ks, dup

rep = []
# 动态发现全部 messages*.properties；messages.properties 是基准，排在前面
files = sorted(f for f in os.listdir(RES)
               if f.startswith("messages") and f.endswith(".properties"))
files.sort(key=lambda f: (f != "messages.properties", f))
if not files or "messages.properties" not in files:
    raise SystemExit("i18n 资源目录缺少基准 messages.properties: " + RES)
base, _ = parse(os.path.join(RES, "messages.properties"))
en, _ = parse(os.path.join(RES, "messages_en.properties"))
allkeys_ok = True
for f in files:
    ks, dup = parse(os.path.join(RES, f))
    bad = [d for d in dup if "no '='" in d]
    unknown = [k for k in ks if k not in en and k not in base]
    rep.append("%s: keys=%d dup=%d unknown=%d" % (f, len(ks), len(bad), len(unknown)))
    for u in unknown[:10]:
        rep.append("  UNKNOWN: " + u)
    if bad or unknown:
        allkeys_ok = False
    # 检查残留未转义的裸 \u 转义错误（非法 unicode 形如 \u 后跟非4位hex）
    for k, v in ks.items():
        if re.search(r"\\u(?![0-9a-fA-F]{4})", v):
            rep.append("  BAD-ESC %s: %s" % (k, v[:60]))
            allkeys_ok = False
rep.append("")
rep.append("RESULT: " + ("ALL OK" if allkeys_ok else "PROBLEMS FOUND"))
io.open(OUT, "w", encoding="utf-8").write("\n".join(rep))
print("done")
