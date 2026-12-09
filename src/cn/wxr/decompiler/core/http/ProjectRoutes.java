/**
 * ProjectRoutes —— 工程相关路由（v3.17.2 拆分自 ApiRoutes）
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

final class ProjectRoutes extends Routes {

    ProjectRoutes(LocalApiServer server, ApiRoutes.Session session) {
        super(server, session);
    }

    void register() {
        server.post("/api/project/open", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                // v3.8.0 wxr：path 允许走 JSON body 或查询参数两种方式（前端/Electron 两种调用都方便）
                String path = str(in.get("path"));
                if (path == null || path.isEmpty()) path = c.q("path", null);
                if (path == null || path.isEmpty()) {
                    throw new IllegalArgumentException("缺少 path");
                }
                File f = new File(path);
                if (!f.exists()) throw new IllegalArgumentException("文件不存在: " + path);
                long t0 = System.currentTimeMillis();
                // v3.8.0 wxr 修复：不再无条件用 Fernflower，改取当前可用引擎。
                // 发布版只内置 CFR，Fernflower 依赖用户本机的 IntelliJ 内核，
                // 硬用它会让搜索/导航在没有 IntelliJ 的机器上直接 500。
                Engine eng = session.currentEngine();
                Project p = Project.open(f, eng);
                // v3.17.0：加入工作区（同一路径重复打开会替换旧条目），并设为活动工程
                ApiRoutes.Session.OpenItem item = session.addOpen(f, p);
                // wxr 2026-12-06：最近打开记录（与 Swing 版共用 userdata.json）
                UserData.addRecent(f.getAbsolutePath());
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("input", item.path);
                r.put("id", item.id);
                r.put("singleFile", p.singleFile);
                r.put("classCount", p.classCount());
                r.put("fileCount", p.relFiles().size());
                r.put("warnings", LocalApiServer.arr(new ArrayList<Object>(p.warnings)));
                r.put("elapsedMs", System.currentTimeMillis() - t0);
                return r;
            }
        });

        // v3.11.1 wxr：一键全量反编译整个工程（jar/war/zip/apk 等一律走这里）。
        // 搜索/导出虽然也会按需触发，但用户需要明确的“一键反编译”入口与完成反馈。
        server.post("/api/project/decompile", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Project p = session.project;
                if (p == null) throw new IllegalStateException("请先打开工程");
                Map<String, Object> in = c.json();
                boolean refresh = Boolean.parseBoolean(String.valueOf(in.get("refresh")))
                        || "1".equals(c.q("refresh", null))
                        || "true".equalsIgnoreCase(c.q("refresh", null));
                if (refresh) p.invalidateDecompiledCache();
                long t0 = System.currentTimeMillis();
                final List<String> logs = new ArrayList<String>();
                p.ensureFullDecompiled(new EngineLog() {
                    public void info(String msg) { logs.add(msg); }
                });
                int javaCount = 0;
                for (String rel : p.relFiles()) if (rel.endsWith(".java")) javaCount++;
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("classCount", p.classCount());
                r.put("javaCount", javaCount);
                r.put("cached", logs.toString().contains("复用已缓存"));
                r.put("logs", LocalApiServer.arr(new ArrayList<Object>(logs)));
                r.put("elapsedMs", System.currentTimeMillis() - t0);
                return r;
            }
        });

        server.get("/api/project/tree", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Project p = session.project;
                // v3.8.0 wxr：没打开工程时返回空树，不抛 500
                if (p == null) {
                    Map<String, Object> r0 = LocalApiServer.map("ok", true);
                    r0.put("files", new ArrayList<Object>());
                    r0.put("classCount", 0);
                    return r0;
                }
                List<Object> out = new ArrayList<Object>();
                for (String rel : p.relFiles()) {
                    Map<String, Object> n = LocalApiServer.map("path", rel);
                    n.put("name", baseName(rel));
                    n.put("dir", dirName(rel));
                    n.put("ext", extOf(rel));
                    n.put("class", rel.endsWith(".class"));
                    n.put("size", sizeOf(p, rel));
                    out.add(n);
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("files", out);
                r.put("classCount", p.classCount());
                return r;
            }
        });

        // ============ v3.17.0 多工程工作区 ============

        /** 已打开的全部根（jar / apk / 目录 / 单文件），供左侧树按根分组展示。 */
        server.get("/api/workspace/list", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                List<Object> roots = new ArrayList<Object>();
                for (ApiRoutes.Session.OpenItem it : session.workspace) {
                    Map<String, Object> m = LocalApiServer.map("id", it.id);
                    m.put("path", it.path);
                    m.put("name", baseName(it.path));
                    m.put("kind", kindOf(new File(it.path)));
                    m.put("classCount", it.project.classCount());
                    m.put("fileCount", it.project.relFiles().size());
                    m.put("singleFile", it.project.singleFile);
                    m.put("active", it.id.equals(session.activeId));
                    roots.add(m);
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("activeId", session.activeId);
                r.put("roots", roots);
                return r;
            }
        });

        /** 取某个根的条目列表（默认取活动根）。切根时前端懒加载，避免一次拉全部树。 */
        server.get("/api/workspace/tree", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                String id = c.q("id", null);
                ApiRoutes.Session.OpenItem it = (id == null || id.isEmpty()) ? session.findOpen(session.activeId) : session.findOpen(id);
                if (it == null) {
                    Map<String, Object> r0 = LocalApiServer.map("ok", true);
                    r0.put("files", new ArrayList<Object>());
                    r0.put("classCount", 0);
                    return r0;
                }
                Project p = it.project;
                List<Object> out = new ArrayList<Object>();
                for (String rel : p.relFiles()) {
                    Map<String, Object> n = LocalApiServer.map("path", rel);
                    n.put("name", baseName(rel));
                    n.put("dir", dirName(rel));
                    n.put("ext", extOf(rel));
                    n.put("class", rel.endsWith(".class"));
                    n.put("size", sizeOf(p, rel));
                    out.add(n);
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("id", it.id);
                r.put("path", it.path);
                r.put("files", out);
                r.put("classCount", p.classCount());
                return r;
            }
        });

        /** 切换活动根。只替换指针，不重新解包，秒切。 */
        server.post("/api/workspace/activate", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                String id = str(in.get("id"));
                ApiRoutes.Session.OpenItem it = session.findOpen(id);
                if (it == null) throw new IllegalArgumentException("未找到已打开的根: " + id);
                session.activate(it);
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("activeId", it.id);
                r.put("input", it.path);
                r.put("classCount", it.project.classCount());
                r.put("fileCount", it.project.relFiles().size());
                return r;
            }
        });

        /** 关闭某个根；关活动根时自动切到下一个，全关则回到未打开状态。 */
        server.post("/api/workspace/close", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                String id = str(in.get("id"));
                session.closeOpen(id);
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("activeId", session.activeId);
                r.put("input", session.inputPath == null ? "" : session.inputPath);
                return r;
            }
        });

        // ============ v3.17.0 一键安全审计 ============

        /**
         * 运行安全审计。
         * body: { path?: 绝对路径, rel?: 工程内相对路径, withMarkdown?: true }
         * 都不传则审计当前打开的工程。
         */
        server.post("/api/audit/run", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                String path = str(in.get("path"));
                String rel = str(in.get("rel"));
                File target;
                if (path != null && !path.isEmpty()) {
                    target = new File(path);
                } else if (rel != null && !rel.isEmpty()) {
                    Project p = session.require();
                    target = p.fileInUnpacked(rel);
                } else {
                    Project p = session.require();
                    target = p.input;
                }
                if (target == null || !target.exists())
                    throw new IllegalArgumentException("审计目标不存在: " + target);
                long t0 = System.currentTimeMillis();
                SecurityAudit.Report rep = SecurityAudit.run(target);
                Map<String, Object> r = rep.toMap();
                r.put("path", target.getAbsolutePath());
                r.put("elapsedMs", System.currentTimeMillis() - t0);
                Object wm = in.get("withMarkdown");
                if (!(wm instanceof Boolean) || ((Boolean) wm).booleanValue()) {
                    r.put("markdown", rep.toMarkdown());
                }
                return r;
            }
        });

        /** 导出审计报告到磁盘。body: { out: 目标路径, content: 文本 } */
        server.post("/api/audit/save", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                String out = str(in.get("out"));
                String content = str(in.get("content"));
                if (out == null || out.isEmpty()) throw new IllegalArgumentException("缺少 out");
                if (content == null) content = "";
                File f = new File(out);
                File parent = f.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs())
                    throw new IOException("无法创建目录: " + parent);
                java.io.OutputStreamWriter w = new java.io.OutputStreamWriter(
                        new java.io.FileOutputStream(f), java.nio.charset.StandardCharsets.UTF_8);
                try {
                    w.write(content);
                } finally {
                    w.close();
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("path", f.getAbsolutePath());
                r.put("size", f.length());
                return r;
            }
        });

        server.get("/api/project/info", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Project p = session.project;
                // v3.8.0 wxr：没打开工程时优雅返回（前端刷新页面后要靠这个探测"后端还开着工程吗"）
                if (p == null) {
                    Map<String, Object> r0 = LocalApiServer.map("ok", true);
                    r0.put("input", "");
                    r0.put("classCount", 0);
                    r0.put("fileCount", 0);
                    return r0;
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("input", session.inputPath);
                r.put("singleFile", p.singleFile);
                r.put("classCount", p.classCount());
                r.put("fileCount", p.relFiles().size());
                r.put("fullDone", p.fullDone());
                r.put("warnings", LocalApiServer.arr(new ArrayList<Object>(p.warnings)));
                return r;
            }
        });
    }

}
