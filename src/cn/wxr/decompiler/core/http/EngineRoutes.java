/**
 * EngineRoutes —— 引擎相关路由（v3.17.2 拆分自 ApiRoutes）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-10（v3.17.2）
 */
package cn.wxr.decompiler.core.http;

import cn.wxr.decompiler.core.AiChatStore;
import cn.wxr.decompiler.core.AiService;
import cn.wxr.decompiler.core.ArchiveBrowser;
import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.core.ContentSniff;
import cn.wxr.decompiler.core.EngineOptions;
import cn.wxr.decompiler.core.GradleExporter;
import cn.wxr.decompiler.core.HistoryStore;
import cn.wxr.decompiler.core.Log;
import cn.wxr.decompiler.core.I18n;
import cn.wxr.decompiler.core.Json;
import cn.wxr.decompiler.core.MediaTypes;
import cn.wxr.decompiler.core.NavIndex;
import cn.wxr.decompiler.core.OfficeEdit;
import cn.wxr.decompiler.core.OfficeText;
import cn.wxr.decompiler.core.OfficeValidator;
import cn.wxr.decompiler.core.Project;
import cn.wxr.decompiler.core.SecurityAudit;
import cn.wxr.decompiler.core.TextFile;
import cn.wxr.decompiler.core.TextLoader;
import cn.wxr.decompiler.core.UserData;
import cn.wxr.decompiler.engine.CfrEngine;
import cn.wxr.decompiler.engine.Engine;
import cn.wxr.decompiler.engine.EngineLog;
import cn.wxr.decompiler.engine.FernflowerEngine;
import cn.wxr.decompiler.engine.JadxEngine;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

final class EngineRoutes extends Routes {

    EngineRoutes(LocalApiServer server, ApiRoutes.Session session) {
        super(server, session);
    }

    void register() {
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

        // v3.8.0 wxr：引擎参数（预设 + 自定义 + 线程数 + 预取开关）
        server.get("/api/engine/options", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Config cfg = Config.get();
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("preset", cfg.ffPreset);
                r.put("threads", cfg.engineThreads);
                r.put("prefetch", cfg.prefetchEnabled);
                r.put("prefetchSize", cfg.prefetchSize);
                r.put("customArgs", cfg.ffCustom);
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

        server.post("/api/engine/options", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                Config cfg = Config.get();
                String preset = str(in.get("preset"));
                if (preset != null && !preset.trim().isEmpty()) {
                    EngineOptions.applyPreset(cfg, preset.trim());
                }
                String custom = str(in.get("customArgs"));
                if (custom != null) cfg.ffCustom = custom;
                Integer th = in.get("threads") instanceof Number
                        ? Integer.valueOf(((Number) in.get("threads")).intValue()) : null;
                if (th != null) {
                    cfg.engineThreads = th.intValue();
                    if (cfg.engineThreads < 1) cfg.engineThreads = 1;
                    if (cfg.engineThreads > 16) cfg.engineThreads = 16;
                }
                Object pf = in.get("prefetch");
                if (pf instanceof Boolean) cfg.prefetchEnabled = ((Boolean) pf).booleanValue();
                Integer ps = in.get("prefetchSize") instanceof Number
                        ? Integer.valueOf(((Number) in.get("prefetchSize")).intValue()) : null;
                if (ps != null) {
                    cfg.prefetchSize = ps.intValue();
                    if (cfg.prefetchSize < 1) cfg.prefetchSize = 1;
                }
                cfg.save();
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("preset", cfg.ffPreset);
                r.put("threads", cfg.engineThreads);
                r.put("prefetch", cfg.prefetchEnabled);
                r.put("prefetchSize", cfg.prefetchSize);
                r.put("customArgs", cfg.ffCustom);
                return r;
            }
        });

        // v3.18.0 wxr：热修补回写 —— 把改过的 .java 编译回 .class，重打进补丁包。
        // 此前这条能力只在 CLI / Swing / AI 工具里存在，Vue 界面拿不到，
        // 于是"改完源码就断了"：用户能看到修改，却没办法把它变成一个能跑的包。
        server.post("/api/project/patch", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Project p = session.require();
                Map<String, Object> in = c.json();
                String out = str(in.get("out"));
                List<String> rels = new ArrayList<String>();
                Object raw = in.get("rels");
                if (raw instanceof List) {
                    for (Object o : (List<?>) raw) {
                        String s = str(o);
                        if (s != null && !s.trim().isEmpty()) rels.add(safeRel(s.trim()));
                    }
                }
                if (rels.isEmpty()) rels.addAll(p.editedRels());
                if (rels.isEmpty()) throw new IllegalStateException("没有需要回写的修改：请先编辑并保存至少一个源文件");
                File outJar;
                if (out == null || out.trim().isEmpty()) {
                    String base = p.input.getName();
                    int dot = base.lastIndexOf('.');
                    String stem = dot > 0 ? base.substring(0, dot) : base;
                    outJar = new File(p.input.getParentFile(), stem + "_patched.jar");
                } else {
                    outJar = new File(out.trim());
                }
                StringBuilder msg = new StringBuilder();
                cn.wxr.decompiler.core.Recompiler.Result r =
                        cn.wxr.decompiler.core.Recompiler.patchJar(p, rels, outJar, msg);
                Map<String, Object> m = LocalApiServer.map("ok", true);
                m.put("success", r.ok());
                m.put("out", r.outJar == null ? "" : r.outJar.getAbsolutePath());
                m.put("size", r.outJar != null && r.outJar.isFile() ? r.outJar.length() : 0L);
                m.put("replaced", new ArrayList<Object>(r.replaced));
                m.put("errors", new ArrayList<Object>(r.errors));
                m.put("elapsedMs", r.ms);
                m.put("message", msg.toString());
                return m;
            }
        });

        // v3.8.0 wxr：导出 Gradle 工程
        server.post("/api/project/export", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Project p = session.require();
                Map<String, Object> in = c.json();
                String dir = str(in.get("dir"));
                if (dir == null || dir.trim().isEmpty()) throw new IllegalArgumentException("缺少导出目录");
                final StringBuilder log = new StringBuilder();
                GradleExporter.Result res = GradleExporter.export(p, new File(dir.trim()), log(log));
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("dir", new File(dir.trim()).getAbsolutePath());
                r.put("deps", res.deps);
                r.put("log", log.toString());
                return r;
            }
        });
    }

    /** 引擎日志收集器（导出等长任务用）。 */
}
