# -*- coding: utf-8 -*-
r"""
v3.8.0 wxr 2026-12-04：修正桥接层首轮编译的 4 个错误。

编译报错与修法：
  1) LocalApiServer: Random.currentThread() 是笔误 → 改用 Thread.currentThread()
  2) ApiRoutes: Ctx 没有 exchange() 访问器 → 在 Ctx 里补一个
  3) ApiRoutes: UserData.Bookmark 字段是 input/rel/label/note/line，
     没有 path → 改用 rel + label
  4) ApiRoutes: Project.search 没有 limit 参数（只有 6 参/8 参两个重载）
     → 用 8 参重载，去掉 limit
"""
import io
import os
import sys

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
P_API = os.path.join(BASE, 'src', 'cn', 'wxr', 'decompiler', 'core', 'http', 'ApiRoutes.java')
P_SRV = os.path.join(BASE, 'src', 'cn', 'wxr', 'decompiler', 'core', 'http', 'LocalApiServer.java')


def read(p):
    return io.open(p, encoding='utf-8').read()


def write(p, s):
    io.open(p, 'w', encoding='utf-8').write(s)


def rep(s, old, new, tag):
    if s.count(old) != 1:
        print('FAIL[%s] count=%d' % (tag, s.count(old)))
        sys.exit(2)
    print('OK ' + tag)
    return s.replace(old, new, 1)


# ---------- LocalApiServer ----------
# 说明：Random.currentThread() 笔误与 Ctx.exchange() 访问器在初版文件中已修正，
# 此处做一次幂等断言，确认磁盘状态正确即可。
s = read(P_SRV)
if 'Thread.currentThread().getId()' not in s:
    print('FAIL[randomFix] LocalApiServer 缺少修正后的 token 生成')
    sys.exit(2)
print('OK randomFix (已是修正态)')
if 'public HttpExchange exchange()' not in s:
    print('FAIL[ctxExchange] LocalApiServer 缺少 Ctx.exchange()')
    sys.exit(2)
print('OK ctxExchange (已是修正态)')
write(P_SRV, s)

# ---------- ApiRoutes ----------
s = read(P_API)

if 'int limit = c.qi("limit", 300);' in s:
    s = rep(s,
    """                int type = c.qi("type", 0);
                int limit = c.qi("limit", 300);
                List<cn.wxr.decompiler.core.SearchHit> hits =
                        p.search(kw, ic, re, type, null, null, limit);""",
    """                int type = c.qi("type", 0);
                // v3.8.0 wxr：Project.search 的 8 参重载 = keyword/ic/regex/type/fuzzy/fuzzyName/log/prog
                boolean fuzzy = c.qb("fuzzy", false);
                boolean fuzzyName = c.qb("fuzzyName", false);
                List<cn.wxr.decompiler.core.SearchHit> hits =
                        p.search(kw, ic, re, type, fuzzy, fuzzyName, null, null);""",
    'searchSig')
else:
    print('OK searchSig (已是修正态)')

if 'LocalApiServer.map("path", b.path)' in s:
    s = rep(s,
    """                for (UserData.Bookmark b : UserData.bookmarks()) {
                    Map<String, Object> m = LocalApiServer.map("path", b.path);
                    m.put("line", b.line);
                    m.put("note", b.note);
                    out.add(m);
                }""",
    """                for (UserData.Bookmark b : UserData.bookmarks()) {
                    Map<String, Object> m = LocalApiServer.map("rel", b.rel);
                    m.put("input", b.input);
                    m.put("label", b.label);
                    m.put("line", b.line);
                    m.put("note", b.note);
                    m.put("created", b.created);
                    out.add(m);
                }""",
    'bookmarkFields')
else:
    print('OK bookmarkFields (已是修正态)')

write(P_API, s)
print('patched')
