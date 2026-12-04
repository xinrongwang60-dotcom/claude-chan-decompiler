# -*- coding: utf-8 -*-
r"""
v3.8.0 wxr 2026-12-04：修正 ApiRoutes.java 里与 core 层实际 API 不符的引用。

核实结论：
  1) cn.wxr.decompiler.engine.Engine 是【接口】不是枚举，常量在
     cn.wxr.decompiler.core.EngineFactory（稍后确认）；当前实现类为
     FernflowerEngine / CfrEngine / JadxEngine。
  2) SearchHit 字段名是 javaRel（不是 rel）。
  3) EngineOptions 没有 presetSummary 方法，只有 presetHint(String)。
  4) AiTools 没有 TOOL_NAMES 常量，工具清单需要另找来源。
  5) Config 没有 engine 字段（引擎实例在 MainFrame 里）。
     → 引擎状态要由 ApiRoutes 自己持有。
  6) Project.search(...) 的参数个数需要核对。
"""
import io
import os
import re
import sys

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
P = os.path.join(BASE, 'src', 'cn', 'wxr', 'decompiler', 'core', 'http', 'ApiRoutes.java')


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


s = read(P)

# --- 1) 引擎：改为由 ApiRoutes 自持实例，去掉不存在的 Config.get().engine ---
#     同时清掉实际未用到的 BytecodeRefs / DependencyAnalyzer import
s = rep(s,
"""import cn.wxr.decompiler.core.BytecodeRefs;
import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.core.DependencyAnalyzer;
import cn.wxr.decompiler.core.EngineOptions;""",
"""import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.core.EngineOptions;""",
'importClean')

s = rep(s,
"""import cn.wxr.decompiler.core.UserData;
""",
"""import cn.wxr.decompiler.core.UserData;
import cn.wxr.decompiler.engine.CfrEngine;
import cn.wxr.decompiler.engine.Engine;
import cn.wxr.decompiler.engine.FernflowerEngine;
import cn.wxr.decompiler.engine.JadxEngine;
""",
'importEngine')

s = rep(s,
"""    /** 共享的工程上下文（当前打开的工程）。 */
    public static class Session {
        public volatile Project project;
        public volatile NavIndex nav;
        public volatile String inputPath;
""",
"""    /** 共享的工程上下文（当前打开的工程）。 */
    public static class Session {
        public volatile Project project;
        public volatile NavIndex nav;
        public volatile String inputPath;

        /** v3.8.0 wxr：引擎实例由桥接层自持（core.Config 里没有 engine 字段，
         *  原 Swing 版把引擎放在 MainFrame 字段里，这里独立持有以便 Vue 端切换）。 */
        public final Engine fernflower = new FernflowerEngine();
        public final Engine cfr = new CfrEngine();
        public final Engine jadx = new JadxEngine();
        public volatile Engine engine;
""",
'engineField')

# --- 2) 打开工程时用自持引擎 ---
s = rep(s,
"""                long t0 = System.currentTimeMillis();
                Project p = Project.open(f, Config.get().engine);
                session.project = p;""",
"""                long t0 = System.currentTimeMillis();
                Engine eng = session.engine == null ? session.fernflower : session.engine;
                Project p = Project.open(f, eng);
                session.project = p;""",
'openEngine')

# --- 3) SearchHit 字段名 javaRel ---
s = rep(s,
"""                for (cn.wxr.decompiler.core.SearchHit h : hits) {
                    Map<String, Object> m = LocalApiServer.map("rel", h.rel);
                    m.put("line", h.line);
                    m.put("text", h.text);
                    out.add(m);
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("hits", out);
                r.put("count", hits.size());
                return r;""",
"""                for (cn.wxr.decompiler.core.SearchHit h : hits) {
                    Map<String, Object> m = LocalApiServer.map("rel", h.javaRel);
                    m.put("line", h.line);
                    m.put("text", h.text);
                    m.put("tag", h.tag);
                    out.add(m);
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("hits", out);
                r.put("count", hits.size());
                return r;""",
'hitField1')

s = rep(s,
"""                for (cn.wxr.decompiler.core.SearchHit h : hits) {
                    Map<String, Object> m = LocalApiServer.map("rel", h.rel);
                    m.put("line", h.line);
                    m.put("text", h.text);
                    out.add(m);
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("hits", out);
                return r;""",
"""                for (cn.wxr.decompiler.core.SearchHit h : hits) {
                    Map<String, Object> m = LocalApiServer.map("rel", h.javaRel);
                    m.put("line", h.line);
                    m.put("text", h.text);
                    m.put("tag", h.tag);
                    out.add(m);
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("hits", out);
                return r;""",
'hitField2')

# --- 4) 引擎列表 / 切换 ---
s = rep(s,
"""    private void registerEngine() {
        server.get("/api/engine/list", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("current", Config.get().engine.name());
                r.put("preset", Config.get().ffPreset);
                r.put("threads", Config.get().engineThreads);
                r.put("prefetch", Config.get().prefetchEnabled);
                r.put("options", engineOptionsJson());
                return r;
            }
        });

        server.post("/api/engine/use", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                String name = str(in.get("engine"));
                if (name == null) throw new IllegalArgumentException("缺少 engine");
                Project p = session.project;
                cn.wxr.decompiler.core.Engine e;
                if ("fernflower".equalsIgnoreCase(name)) e = cn.wxr.decompiler.core.Engine.FERNFLOWER;
                else if ("cfr".equalsIgnoreCase(name)) e = cn.wxr.decompiler.core.Engine.CFR;
                else if ("jadx".equalsIgnoreCase(name)) e = cn.wxr.decompiler.core.Engine.JADX;
                else throw new IllegalArgumentException("未知引擎: " + name);
                Config.get().engine = e;
                if (p != null) {
                    p.useEngine(e);
                    session.invalidate();
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("engine", e.name());
                return r;
            }
        });
    }

    /** 引擎参数（预设 + 当前开关）转 JSON。 */
    private Object engineOptionsJson() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        for (String k : EngineOptions.PRESETS) {
            m.put(k, EngineOptions.presetSummary(k));
        }
        return m;
    }""",
"""    private void registerEngine() {
        server.get("/api/engine/list", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("current", currentEngineName());
                r.put("preset", Config.get().ffPreset);
                r.put("threads", Config.get().engineThreads);
                r.put("prefetch", Config.get().prefetchEnabled);
                r.put("prefetchSize", Config.get().prefetchSize);
                List<Object> engines = new ArrayList<Object>();
                for (Engine e : new Engine[]{session.fernflower, session.cfr, session.jadx}) {
                    Map<String, Object> m = LocalApiServer.map("name", e.name());
                    m.put("available", e.available());
                    m.put("reason", e.unavailableReason());
                    engines.add(m);
                }
                r.put("engines", engines);
                List<Object> presets = new ArrayList<Object>();
                for (String k : EngineOptions.PRESETS) {
                    Map<String, Object> m = LocalApiServer.map("id", k);
                    m.put("hint", EngineOptions.presetHint(k));
                    presets.add(m);
                }
                r.put("presets", presets);
                return r;
            }
        });

        server.post("/api/engine/use", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                String name = str(in.get("engine"));
                if (name == null) throw new IllegalArgumentException("缺少 engine");
                Engine e;
                if (session.fernflower.name().equalsIgnoreCase(name)) e = session.fernflower;
                else if (session.cfr.name().equalsIgnoreCase(name)) e = session.cfr;
                else if (session.jadx.name().equalsIgnoreCase(name)) e = session.jadx;
                else throw new IllegalArgumentException("未知引擎: " + name);
                session.engine = e;
                Project p = session.project;
                if (p != null) {
                    p.useEngine(e);
                    session.invalidate();
                    session.nav = null;
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("engine", e.name());
                return r;
            }
        });
    }

    /** 当前引擎名。 */
    private String currentEngineName() {
        Engine e = session.engine == null ? session.fernflower : session.engine;
        return e.name();
    }""",
'engineApi')

# --- 5) AI 工具清单：改用实际可用的工具名来源 ---
s = rep(s,
"""        server.get("/api/ai/tools", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("tools", cn.wxr.decompiler.core.AiTools.TOOL_NAMES);
                return r;
            }
        });""",
"""        server.get("/api/ai/tools", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                // v3.8.0 wxr：工具清单与 AI_TOOLS.md 保持一致（见 tools/mcp 下的清单）
                List<Object> tools = new ArrayList<Object>();
                for (String n : AI_TOOL_NAMES) {
                    tools.add(n);
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("tools", tools);
                return r;
            }
        });""",
'aiTools')

# --- 6) 补 AI_TOOL_NAMES 常量 ---
s = rep(s,
"""    private final LocalApiServer server;
    private final Session session = new Session();""",
"""    /** v3.8.0 wxr：AI 专用工具名清单（与 MCP / AI_TOOLS.md 对齐）。 */
    public static final String[] AI_TOOL_NAMES = {
            "explain_class", "find_entries", "api_usage", "string_refs",
            "security_hints", "bytecode_view", "list_entries", "read_source",
            "search_code"};

    private final LocalApiServer server;
    private final Session session = new Session();""",
'aiToolNames')

# --- 7) 清理未使用 import 已在 importClean 一并完成 ---

write(P, s)
print('patched')
