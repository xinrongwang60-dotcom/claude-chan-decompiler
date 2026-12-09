/**
 * ApiRoutes —— 反编译工坊功能组件（本地 HTTP 接口注册）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * 【用途】
 * 把 core 层已有能力注册成 /api/* 路由，供 Vue 前端调用。
 * 这里是"后端逻辑不动、前端 Vue 重写"计划的中枢：所有反编译、搜索、AI、
 * 历史、引擎、导出等行为都落到 core 层原方法上，Vue 只负责呈现与交互。
 *
 * 【接口分组】
 *   工程   /api/project/open  /api/project/tree  /api/project/files
 *   文件   /api/file/read    /api/file/write   /api/file/save
 *   搜索   /api/search       /api/search/replace
 *   导航   /api/nav/goto     /api/nav/callers  /api/nav/hierarchy
 *   引擎   /api/engine/list  /api/engine/use   /api/engine/options
 *   AI     /api/ai/chat(SSE) /api/ai/tools
 *   历史   /api/history/list /api/history/restore
 *   其它   /api/config       /api/i18n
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

/**
 * v3.8.0 wxr 2026-12-04：把 core 能力注册为本地 HTTP 接口（Vue 前端对接层）。
 */
public final class ApiRoutes {

    /** 共享的工程上下文（当前打开的工程）。 */
    public static class Session {
        public volatile Project project;
        public volatile NavIndex nav;
        public volatile String inputPath;

        /**
         * v3.17.0：多工程工作区。
         * 用户可同时打开多个 jar / apk / 目录 / 单文件，左侧树按根分组展示。
         * 设计上仍只保留「一个活动工程」（project 字段），所有既有接口语义不变，
         * 切换根时只做一次指针替换——这是改动面最小、回归风险最低的做法。
         */
        public static final class OpenItem {
            public final String id;
            /** 规范化绝对路径（去重键） */
            public final String path;
            public final Project project;

            OpenItem(String id, String path, Project project) {
                this.id = id;
                this.path = path;
                this.project = project;
            }
        }

        public final java.util.List<OpenItem> workspace =
                new java.util.concurrent.CopyOnWriteArrayList<OpenItem>();
        public volatile String activeId = "";
        private final java.util.concurrent.atomic.AtomicInteger seq =
                new java.util.concurrent.atomic.AtomicInteger(0);

        /** 规范化路径，用于判断"同一个文件是否已打开"。 */
        public static String canonical(File f) {
            try {
                return f.getCanonicalPath();
            } catch (IOException e) {
                return f.getAbsolutePath();
            }
        }

        /** 加入工作区并设为活动工程；同一路径重复打开时替换旧条目。 */
        public OpenItem addOpen(File f, Project p) {
            String cp = canonical(f);
            for (OpenItem it : workspace) {
                if (it.path.equals(cp)) {
                    workspace.remove(it);
                    break;
                }
            }
            OpenItem item = new OpenItem("w" + seq.incrementAndGet(), cp, p);
            workspace.add(item);
            activate(item);
            return item;
        }

        /** 切换活动工程：只替换指针，不重新解包。 */
        public void activate(OpenItem it) {
            if (it == null) return;
            nav = null;
            project = it.project;
            inputPath = it.path;
            activeId = it.id;
        }

        public OpenItem findOpen(String id) {
            if (id == null) return null;
            for (OpenItem it : workspace) if (it.id.equals(id)) return it;
            return null;
        }

        /**
         * 关闭某个根。若关的是活动根，则自动切到列表里的下一个；
         * 全部关完则清空活动工程（前端回到"未打开"状态）。
         */
        public void closeOpen(String id) {
            OpenItem hit = findOpen(id);
            if (hit == null) return;
            workspace.remove(hit);
            if (!hit.id.equals(activeId)) return;
            nav = null;
            if (workspace.isEmpty()) {
                project = null;
                inputPath = "";
                activeId = "";
            } else {
                activate(workspace.get(workspace.size() - 1));
            }
        }

        /** v3.8.0 wxr：引擎实例由桥接层自持（core.Config 里没有 engine 字段，
         *  原 Swing 版把引擎放在 MainFrame 字段里，这里独立持有以便 Vue 端切换）。 */
        public final Engine fernflower = new FernflowerEngine();
        public final Engine cfr = new CfrEngine();
        public final Engine jadx = new JadxEngine();
        public volatile Engine engine;

        /** 取当前工程，未打开则抛异常。 */
        public Project require() {
            Project p = project;
            if (p == null) throw new IllegalStateException("尚未打开工程");
            return p;
        }

        /** 取导航索引，未构建则惰性构建。 */
        public NavIndex navIndex() {
            NavIndex n = nav;
            if (n == null) {
                synchronized (this) {
                    if (nav == null) {
                        n = new NavIndex(require());
                        nav = n;
                    }
                }
            }
            return nav;
        }

        /**
         * v3.8.0 wxr 修复：取当前可用引擎。
         *
         * 原来打开工程时直接用 session.fernflower，但 Fernflower 需要用户本机装
         * IntelliJ（java-decompiler.jar）且要有 Java 21+。发布版只内置 CFR，
         * 所以在没有 IntelliJ 的机器上（CI 的 ubuntu runner、普通用户的电脑）
         * 搜索/导航会直接 500「未找到 Fernflower 内核」。
         *
         * 现在按 Swing 侧（MainFrame 第 3808 行附近）同样的策略回退：
         * 用户显式选的引擎可用就用它，否则依次退到 CFR / jadx / Fernflower。
         * CFR 是唯一随包分发的引擎，所以实际兜底永远有结果。
         */
        public Engine currentEngine() {
            Engine e = engine;
            if (e != null && e.available()) return e;
            if (cfr.available()) return cfr;
            if (jadx.available()) return jadx;
            return e != null ? e : fernflower;
        }

        /** 工程变化时失效索引。 */
        public void invalidate() {
            NavIndex n = nav;
            if (n != null) n.invalidate();
        }
    }

    /** v3.8.0 wxr：AI 专用工具名清单（与 MCP / AI_TOOLS.md 对齐）。 */
    public static final String[] AI_TOOL_NAMES = {
            "list_entries", "find_entries", "explain_class", "read_source", "search_code",
            "api_usage", "string_refs", "security_hints", "bytecode_view", "apk_info",
            "read_file", "list_files", "read_office_document", "read_text_file",
            "decompile_all", "export_gradle", "patch_jar"};

    /** 流式对话的取消标志：session id → flag，停止生成时置 true。 */
    private final Map<String, boolean[]> aiCancels = new ConcurrentHashMap<String, boolean[]>();

    private final LocalApiServer server;
    private final Session session = new Session();

    public ApiRoutes(LocalApiServer server) {
        this.server = server;
    }

    public Session session() {
        return session;
    }

    /** 注册全部路由。 */
    public void register() {
        registerProject();
        registerFile();
        registerSearch();
        registerNav();
        registerEngine();
        registerAi();
        registerHistory();
        registerMisc();
    }

    // ================= 工程 =================

    private void registerProject() {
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
                Session.OpenItem item = session.addOpen(f, p);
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
                for (Session.OpenItem it : session.workspace) {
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
                Session.OpenItem it = (id == null || id.isEmpty()) ? session.findOpen(session.activeId) : session.findOpen(id);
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
                Session.OpenItem it = session.findOpen(id);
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

    // ================= 文件 =================

    private void registerFile() {
        server.get("/api/file/read", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Project p = session.require();
                String rel = c.q("rel", "");
                if (rel.isEmpty()) throw new IllegalArgumentException("缺少 rel");
                rel = safeRel(rel);
                // wxr 2026-12-06：搜索/引用/导航返回的是反编译后的 .java 相对路径，
                // 但读取/反编译按 .class 组织；没有对应源文件时把 .java 映射回 .class，
                // 避免界面跳转报「找不到 class 文件: xxx.java」。
                if (rel.endsWith(".java")) {
                    File rawJava = p.fileInUnpacked(rel);
                    if (rawJava == null || !rawJava.isFile()) {
                        rel = rel.substring(0, rel.length() - 5) + ".class";
                    }
                }
                // wxr 2026-12-06：支持按指定编码读取（编码转换基础能力）
                String enc = c.q("encoding", null);
                java.nio.charset.Charset forced = null;
                if (enc != null && !enc.trim().isEmpty()) {
                    try {
                        forced = java.nio.charset.Charset.forName(enc.trim());
                    } catch (Exception e) {
                        throw new IllegalArgumentException("未知编码: " + enc);
                    }
                }
                StringBuilder msg = new StringBuilder();
                File java = p.javaFileFor(rel);
                boolean decompiled = false;
                if (java == null || !java.isFile()) {
                    java = p.ensureDecompiled(rel, msg);
                    decompiled = true;
                }
                if (java == null || !java.isFile()) {
                    File raw = p.fileInUnpacked(rel);
                    if (raw != null && raw.isFile()) {
                        String text = TextLoader.readText(raw, 8L * 1024 * 1024, forced);
                        Map<String, Object> r = LocalApiServer.map("ok", true);
                        r.put("rel", rel);
                        r.put("text", text);
                        r.put("binary", false);
                        r.put("encoding", forced != null ? enc.trim() : TextLoader.detectEncoding(raw));
                        r.put("size", raw.length());
                        r.put("note", msg.toString());
                        return r;
                    }
                    throw new IllegalStateException("无法读取: " + rel + (msg.length() > 0 ? " " + msg : ""));
                }
                String text = TextLoader.readText(java, 16L * 1024 * 1024, forced);
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("rel", rel);
                r.put("text", text);
                r.put("binary", false);
                r.put("decompiled", decompiled);
                r.put("encoding", forced != null ? enc.trim() : TextLoader.detectEncoding(java));
                r.put("size", java.length());
                r.put("note", msg.toString());
                return r;
            }
        });

        server.post("/api/file/write", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Project p = session.require();
                Map<String, Object> in = c.json();
                String rel = str(in.get("rel"));
                String text = in.get("text") == null ? "" : String.valueOf(in.get("text"));
                if (rel == null || rel.isEmpty()) throw new IllegalArgumentException("缺少 rel");
                rel = safeRel(rel);
                // wxr 2026-12-06：支持按指定编码写回（编码转换基础能力）
                String enc = str(in.get("encoding"));
                java.nio.charset.Charset cs = java.nio.charset.StandardCharsets.UTF_8;
                if (enc != null && !enc.trim().isEmpty()) {
                    try {
                        cs = java.nio.charset.Charset.forName(enc.trim());
                    } catch (Exception e) {
                        throw new IllegalArgumentException("未知编码: " + enc);
                    }
                }
                // wxr 2026-12-06：写回目标按文件类型区分——
                // .class 写反编译出的 .java；其他文件写回解包目录里的原文件。
                File target;
                if (rel.endsWith(".class")) {
                    target = p.javaFileFor(rel);
                } else {
                    File raw = p.fileInUnpacked(rel);
                    target = (raw != null && raw.isFile()) ? raw : p.javaFileFor(rel);
                }
                if (target == null) throw new IllegalArgumentException("未知文件: " + rel);
                requireInside(p, target, rel);
                // v3.12.0：工程内文件写回前也留版本，失败不影响保存
                try { HistoryStore.beforeWrite(target); } catch (Exception ignored) {}
                java.io.OutputStream os = new java.io.FileOutputStream(target);
                try {
                    os.write(text.getBytes(cs));
                } finally {
                    os.close();
                }
                p.markEdited(rel);
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("rel", rel);
                r.put("editedCount", p.editedRels().size());
                return r;
            }
        });

        // wxr 2026-12-06：另存为（把当前文件/反编译源码复制到指定路径）
        server.post("/api/file/save-as", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Project p = session.require();
                Map<String, Object> in = c.json();
                String rel = str(in.get("rel"));
                String dest = str(in.get("dest"));
                if (rel == null || rel.isEmpty()) throw new IllegalArgumentException("缺少 rel");
                rel = safeRel(rel);
                if (dest == null || dest.trim().isEmpty()) throw new IllegalArgumentException("缺少目标路径");
                StringBuilder msg = new StringBuilder();
                File src;
                if (rel.endsWith(".class")) {
                    src = p.ensureDecompiled(rel, msg);
                } else {
                    src = p.fileInUnpacked(rel);
                }
                if (src == null || !src.isFile()) {
                    throw new IllegalStateException("无法读取源文件: " + rel + (msg.length() > 0 ? " " + msg : ""));
                }
                File out = new File(dest.trim());
                File parent = out.getAbsoluteFile().getParentFile();
                if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                    throw new IllegalStateException("无法创建目录: " + parent);
                }
                String enc = str(in.get("encoding"));
                java.io.OutputStream os = new java.io.FileOutputStream(out);
                try {
                    if (enc != null && !enc.trim().isEmpty()) {
                        java.nio.charset.Charset cs = java.nio.charset.Charset.forName(enc.trim());
                        String text = TextLoader.readText(src, 64L * 1024 * 1024);
                        os.write(text == null ? new byte[0] : text.getBytes(cs));
                    } else {
                        java.io.InputStream is = new java.io.FileInputStream(src);
                        try {
                            byte[] buf = new byte[8192];
                            int n;
                            while ((n = is.read(buf)) > 0) os.write(buf, 0, n);
                        } finally {
                            is.close();
                        }
                    }
                } finally {
                    os.close();
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("dest", out.getAbsolutePath());
                return r;
            }
        });

        // v3.9.0 wxr：Notepad++ 式直接打开本地文件——Office/ODF/EPUB 抽文本，普通文本按编码读。
        // 与 CLI --office / --text 共用 core 实现，前端和 Agent 看到的结果一致。
        // v3.10.2 wxr：无扩展名 / 生僻扩展名文件先按内容嗅探，
        // 前端据此决定走文本编辑器还是反编译工程链路。只读头部 64KB。
        server.get("/api/file/sniff", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                String path = c.q("path", null);
                File f;
                if (path != null && !path.trim().isEmpty()) {
                    f = new File(path.trim());
                } else {
                    // v3.13.0：工程树里的文件用 rel 嗅探真实类型（文件夹逐级浏览时能按类型打开）
                    String rel = c.q("rel", null);
                    if (rel == null || rel.trim().isEmpty()) throw new IllegalArgumentException("缺少 path / rel");
                    f = binaryFile(null, rel);
                }
                if (!f.isFile()) throw new IllegalArgumentException("文件不存在");
                ContentSniff.Result r = ContentSniff.sniff(f);
                Map<String, Object> m = LocalApiServer.map("ok", true);
                m.put("path", f.getAbsolutePath());
                m.put("size", f.length());
                m.put("binary", r.binary);
                m.put("kind", r.kind);
                m.put("lang", r.lang);
                m.put("label", r.label);
                m.put("encoding", r.encoding);
                m.put("confidence", r.confidence);
                return m;
            }
        });

        // v3.13.1：文件磁盘指纹（mtime/size），供前端检测「文件在外部被改动」。
        server.get("/api/file/stat", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                File f = binaryFile(c.q("path", null), c.q("rel", null));
                if (!f.isFile()) throw new IllegalArgumentException("文件不存在");
                Map<String, Object> m = LocalApiServer.map("ok", true);
                m.put("path", f.getAbsolutePath());
                m.put("mtime", f.lastModified());
                m.put("size", f.length());
                return m;
            }
        });

        server.post("/api/document/read", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                String path = str(c.json().get("path"));
                if (path == null || path.trim().isEmpty()) path = c.q("path", null);
                if (path == null || path.trim().isEmpty()) throw new IllegalArgumentException("缺少 path");
                File f = new File(path.trim());
                if (!f.isFile()) throw new IllegalArgumentException("文件不存在: " + path);
                // 独立打开的文件也进「最近打开」，与普通工程保持一致
                UserData.addRecent(f.getAbsolutePath());
                // v3.12.0：打开即备份原版（幂等，只留一次），后端兜底不依赖前端调用
                try { HistoryStore.ensureOrigin(f); } catch (Exception ignored) {}
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("size", f.length()); // 原始文件大小，前端右上角显示用
                if (OfficeText.isOffice(f)) {
                    r.put("text", OfficeText.extract(f));
                    r.put("binary", false);
                    r.put("encoding", "UTF-8");
                    r.put("kind", "office");
                    r.put("note", "Office 文档只读预览：文本由容器抽取，修改请回到原软件");
                } else {
                    // v3.11.1 wxr：硬兜底。PDF/class/压缩包/图片等二进制曾经会在这里被
                    // 当文本读出来变成满屏乱码。读到 TextFile 之前先按魔数判定，二进制一律不返回正文。
                    ContentSniff.Result fileSniff = ContentSniff.sniff(f);
                    if (fileSniff.binary || !"text".equals(fileSniff.kind)) {
                        r.put("text", "");
                        r.put("binary", true);
                        r.put("blocked", true);
                        r.put("kind", fileSniff.kind);
                        r.put("lang", fileSniff.lang);
                        r.put("label", fileSniff.label);
                        r.put("encoding", "binary");
                        r.put("confidence", fileSniff.confidence);
                        r.put("note", "二进制文件已阻止按文本读取，请走 PDF / 压缩包 / 反编译等对应预览链路");
                        return r;
                    }
                    String text = TextFile.read(f);
                    r.put("text", text);
                    r.put("binary", false);
                    r.put("encoding", fileSniff.encoding);
                    r.put("kind", "text");
                    ContentSniff.Result sn = ContentSniff.sniffText(text);
                    r.put("lang", sn.lang);
                    r.put("label", sn.label);
                    r.put("confidence", sn.confidence);
                    r.put("note", "直接读取本地文本（UTF-8/BOM/GBK 自动识别；按内容识别语言）");
                }
                return r;
            }
        });

        // v3.9.0 wxr：办公文档结构化分析——Word 段落/表格、Excel 工作表、PPT 幻灯片。
        // 前端据此渲染专用 Viewer，不再把整份文档塞进 Monaco。
        server.post("/api/document/analyze", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                String path = str(c.json().get("path"));
                if (path == null || path.trim().isEmpty()) path = c.q("path", null);
                if (path == null || path.trim().isEmpty()) throw new IllegalArgumentException("缺少 path");
                File f = new File(path.trim());
                if (!f.isFile()) throw new IllegalArgumentException("文件不存在: " + path);
                if (!OfficeText.isOffice(f))
                    throw new IllegalArgumentException("不是可结构化的办公文档: " + path);
                UserData.addRecent(f.getAbsolutePath());
                Map<String, Object> r = OfficeText.analyze(f);
                r.put("ok", true);
                r.put("size", f.length());
                r.put("name", f.getName());
                r.put("note", "办公文档只读结构化预览");
                return r;
            }
        });

        // v3.9.0 wxr：媒体元信息 + Range 流式输出。
        // <img>/<video>/<audio> 不能带 X-CC-Token 头，所以媒体 URL 用 query token（后端已允许）。
        server.get("/api/media/info", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                File f = mediaFile(c.q("path", null));
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("name", f.getName());
                r.put("kind", MediaTypes.kindOf(f.getName()));
                r.put("mime", MediaTypes.mimeOf(f.getName()));
                r.put("size", f.length());
                return r;
            }
        });
        server.get("/api/media/file", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                File f = mediaFile(c.q("path", null));
                return new MediaStream(f, MediaTypes.mimeOf(f.getName()));
            }
        });
        // v3.10.1 wxr：OOXML 内嵌部件（图片/图表/附件）流式输出，走与媒体相同的 Range 通道
        server.get("/api/office/part", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                String path = c.q("path", null);
                String part = c.q("part", null);
                if (path == null || path.trim().isEmpty()) throw new IllegalArgumentException("缺少 path");
                if (part == null || part.trim().isEmpty()) throw new IllegalArgumentException("缺少 part");
                File doc = new File(path.trim());
                if (!doc.isFile()) throw new IllegalArgumentException("文件不存在: " + path);
                if (!OfficeText.isOffice(doc))
                    throw new IllegalArgumentException("不是支持的办公文档: " + doc.getName());
                File extracted = ArchiveBrowser.extractPart(doc, part.trim());
                return new MediaStream(extracted, MediaTypes.mimeOf(part));
            }
        });

        // v3.13.0 wxr：原生二进制（dll/exe/so/dylib...）十六进制查看——
        // 之前这类文件被当文本读成空白编辑器。支持绝对路径或工程内 rel。
        server.get("/api/binary/info", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                File f = binaryFile(c.q("path", null), c.q("rel", null));
                return cn.wxr.decompiler.core.BinaryDump.header(f).toJson();
            }
        });

        server.get("/api/binary/dump", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                File f = binaryFile(c.q("path", null), c.q("rel", null));
                long offset = c.qi("offset", 0);
                int length = c.qi("length", 512);
                return cn.wxr.decompiler.core.BinaryDump.dump(f, offset, length).toJson();
            }
        });

        server.get("/api/binary/strings", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                File f = binaryFile(c.q("path", null), c.q("rel", null));
                int minLen = c.qi("minLen", 5);
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("strings", LocalApiServer.arr(new ArrayList<Object>(
                        cn.wxr.decompiler.core.BinaryDump.strings(f, minLen))));
                return r;
            }
        });

        // v3.10.0 wxr：压缩包树形浏览。chain = 已经进入的嵌套压缩包条目列表。
        server.post("/api/archive/tree", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                File f = archiveFile(str(in.get("path")));
                List<String> chain = chainOf(in.get("chain"));
                UserData.addRecent(f.getAbsolutePath());
                return ArchiveBrowser.list(f, chain);
            }
        });
        server.post("/api/archive/read", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                File f = archiveFile(str(in.get("path")));
                List<String> chain = chainOf(in.get("chain"));
                return ArchiveBrowser.readText(f, chain, str(in.get("entry")));
            }
        });
        server.post("/api/archive/analyze", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                File f = archiveFile(str(in.get("path")));
                List<String> chain = chainOf(in.get("chain"));
                String entry = str(in.get("entry"));
                File extracted = ArchiveBrowser.extract(f, chain, entry);
                Map<String, Object> r = OfficeText.analyze(extracted);
                r.put("ok", true);
                r.put("size", extracted.length());
                r.put("name", extracted.getName());
                return r;
            }
        });
        server.get("/api/archive/file", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                File f = archiveFile(c.q("path", null));
                List<String> chain = chainOf(Json.parse(c.q("chain", "[]")));
                String entry = c.q("entry", null);
                File extracted = ArchiveBrowser.extract(f, chain, entry);
                return new MediaStream(extracted, MediaTypes.mimeOf(entry));
            }
        });

        // v3.10.0 wxr：基础 XLSX 单元格编辑（值 / 公式），只改目标 sheet 与重算标记
        // v3.10.4 wxr：写回前后都用同一套结构校验器，供界面主动校验 / 结果展示。
        server.get("/api/document/validate", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                String path = c.q("path", null);
                if (path == null || path.trim().isEmpty()) throw new IllegalArgumentException("缺少 path");
                File f = new File(path.trim());
                if (!f.isFile()) throw new IllegalArgumentException("文件不存在: " + path);
                List<String> problems = OfficeValidator.validate(f);
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("path", f.getAbsolutePath());
                r.put("valid", problems.isEmpty());
                r.put("problems", LocalApiServer.arr(new ArrayList<Object>(problems)));
                return r;
            }
        });

        server.post("/api/document/edit-cell", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                String path = str(in.get("path"));
                String sheet = str(in.get("sheet"));
                String ref = str(in.get("ref"));
                String value = str(in.get("value"));
                boolean formula = in.get("formula") == Boolean.TRUE
                        || "true".equalsIgnoreCase(str(in.get("formula")));
                if (path == null || path.trim().isEmpty()) throw new IllegalArgumentException("缺少 path");
                File f = new File(path.trim());
                if (!f.isFile()) throw new IllegalArgumentException("文件不存在: " + path);
                File backup = OfficeEdit.editCell(f, sheet, ref, value, formula);
                UserData.addRecent(f.getAbsolutePath());
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("path", f.getAbsolutePath());
                r.put("sheet", sheet);
                r.put("ref", ref);
                r.put("validated", true);
                r.put("backup", backup == null ? "" : backup.getAbsolutePath());
                return r;
            }
        });

        // 独立文件保存：办公文档只读；纯文本写回原路径（原编码由前端传入）
        server.post("/api/document/write", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                String path = str(in.get("path"));
                String text = str(in.get("text"));
                if (path == null || path.trim().isEmpty()) throw new IllegalArgumentException("缺少 path");
                if (text == null) throw new IllegalArgumentException("缺少 text");
                File f = new File(path.trim());
                if (OfficeText.isOffice(f))
                    throw new IllegalStateException("办公文档为只读预览，请用原软件修改后重新打开");
                java.nio.charset.Charset cs = java.nio.charset.Charset.forName(
                        str(in.get("encoding")) == null ? "UTF-8" : str(in.get("encoding")));
                // v3.12.0：写回前留「保存前」版本，失败不影响保存本身
                try { HistoryStore.beforeWrite(f); } catch (Exception ignored) {}
                java.nio.file.Files.write(f.toPath(), text.getBytes(cs));
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("path", f.getAbsolutePath());
                return r;
            }
        });

        // wxr 2026-12-06：最近打开（与 Swing 共用 UserData）
        server.get("/api/recent", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("recents", LocalApiServer.arr(new ArrayList<Object>(UserData.recents())));
                return r;
            }
        });
        server.post("/api/recent/clear", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                UserData.clearRecents();
                return LocalApiServer.map("ok", true);
            }
        });
    }

    // ================= 搜索 =================

    private void registerSearch() {
        server.get("/api/search", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Project p = session.require();
                String kw = c.q("q", "");
                if (kw.isEmpty()) throw new IllegalArgumentException("缺少 q");
                boolean ic = c.qb("ignoreCase", true);
                boolean re = c.qb("regex", false);
                int type = c.qi("type", 0);
                // v3.8.0 wxr：Project.search 的 8 参重载 = keyword/ic/regex/type/fuzzy/fuzzyName/log/prog
                boolean fuzzy = c.qb("fuzzy", false);
                boolean fuzzyName = c.qb("fuzzyName", false);
                List<cn.wxr.decompiler.core.SearchHit> hits =
                        p.search(kw, ic, re, type, fuzzy, fuzzyName, null, null);
                List<Object> out = new ArrayList<Object>();
                for (cn.wxr.decompiler.core.SearchHit h : hits) {
                    Map<String, Object> m = LocalApiServer.map("rel", h.javaRel);
                    m.put("line", h.line);
                    m.put("text", h.text);
                    m.put("tag", h.tag);
                    out.add(m);
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("hits", out);
                r.put("count", hits.size());
                return r;
            }
        });

        server.get("/api/search/references", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Project p = session.require();
                String word = c.q("word", "");
                int kind = c.qi("kind", 0);
                if (word.isEmpty()) throw new IllegalArgumentException("缺少 word");
                List<cn.wxr.decompiler.core.SearchHit> hits = p.findReferences(word, kind, null, null);
                List<Object> out = new ArrayList<Object>();
                for (cn.wxr.decompiler.core.SearchHit h : hits) {
                    Map<String, Object> m = LocalApiServer.map("rel", h.javaRel);
                    m.put("line", h.line);
                    m.put("text", h.text);
                    m.put("tag", h.tag);
                    out.add(m);
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("hits", out);
                return r;
            }
        });
    }

    // ================= 导航 =================

    private void registerNav() {
        server.get("/api/nav/methods", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                NavIndex idx = session.navIndex();
                String name = c.q("name", "");
                if (name.isEmpty()) throw new IllegalArgumentException("缺少 name");
                List<Object> out = new ArrayList<Object>();
                for (NavIndex.Target t : idx.findMethods(name, c.q("prefer", null))) {
                    out.add(targetJson(t));
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("targets", out);
                return r;
            }
        });

        server.get("/api/nav/classes", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                NavIndex idx = session.navIndex();
                String name = c.q("name", "");
                if (name.isEmpty()) throw new IllegalArgumentException("缺少 name");
                List<Object> out = new ArrayList<Object>();
                for (NavIndex.Target t : idx.findClasses(name, c.q("prefer", null))) {
                    out.add(targetJson(t));
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("targets", out);
                return r;
            }
        });

        server.get("/api/nav/callers", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                NavIndex idx = session.navIndex();
                String internal = c.q("internal", "");
                String sig = c.q("sig", "");
                if (internal.isEmpty()) throw new IllegalArgumentException("缺少 internal");
                List<Object> out = new ArrayList<Object>();
                for (NavIndex.Target t : idx.callersOf(internal, sig)) {
                    out.add(targetJson(t));
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("targets", out);
                return r;
            }
        });

        server.get("/api/nav/hierarchy", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                NavIndex idx = session.navIndex();
                String internal = c.q("internal", "");
                if (internal.isEmpty()) throw new IllegalArgumentException("缺少 internal");
                List<Object> out = new ArrayList<Object>();
                for (NavIndex.Target t : idx.hierarchy(internal)) {
                    out.add(targetJson(t));
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("targets", out);
                return r;
            }
        });

        server.get("/api/nav/line", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Project p = session.require();
                String rel = c.q("rel", "");
                rel = safeRel(rel);
                String method = c.q("method", "");
                int line = NavIndex.methodLine(p.javaFileFor(rel), method);
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("line", line);
                return r;
            }
        });
    }

    // ================= 引擎 =================

    private void registerEngine() {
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
    private static cn.wxr.decompiler.engine.EngineLog log(final StringBuilder sb) {
        return new cn.wxr.decompiler.engine.EngineLog() {
            public void info(String m) {
                if (m != null && !m.isEmpty() && sb.length() < 8000) sb.append(m).append('\n');
            }
        };
    }

    /** 当前引擎名。 */
    private String currentEngineName() {
        Engine e = session.engine == null ? session.fernflower : session.engine;
        return e.name();
    }

    // ================= AI =================

    private void registerAi() {
        // v3.8.0 wxr：真实 AI 对话。
        //   普通模式（默认）：POST {message, scope, history[]} → {ok, reply, tools[]}
        //   流式模式：POST {message, scope, history[], stream:true} → SSE，事件类型
        //            open / delta / tool / done / error
        server.post("/api/ai/chat", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                String message = str(in.get("message"));
                if (message == null || message.trim().isEmpty()) {
                    throw new IllegalArgumentException("消息为空");
                }
                String scope = str(in.get("scope"));
                boolean full = "full".equals(scope);
                boolean stream = Boolean.TRUE.equals(in.get("stream"));

                List<String[]> history = readHistory(in.get("history"));
                File input = session.inputPath == null ? null : new File(session.inputPath);

                if (!stream) {
                    AiService.Turn t = AiService.run(input, history, message, full, 4);
                    Map<String, Object> r = LocalApiServer.map("ok", t.ok);
                    r.put("reply", t.text);
                    r.put("tools", toolCallsJson(t));
                    if (t.error != null) r.put("error", t.error);
                    return r;
                }

                // SSE 流式：开通道后后台跑对话，工具输出与最终回复即时回推。
                String sid0 = str(in.get("session"));
                if (sid0 == null || sid0.isEmpty()) sid0 = "ai-" + System.currentTimeMillis();
                final String sid = sid0;
                final boolean[] cancelFlag = new boolean[]{false};
                aiCancels.put(sid, cancelFlag);
                final LocalApiServer.SseSession sse = server.openSse(c.exchange(), sid);
                sse.send("open", "{\"ok\":true}");
                final File fin = input;
                final List<String[]> fh = history;
                final String fmsg = message;
                final boolean ffull = full;
                AiService.Listener listener = new AiService.Listener() {
                    public void onTool(String name, String output) {
                        Map<String, Object> m = LocalApiServer.map("name", name);
                        m.put("output", output);
                        sse.send("tool", cn.wxr.decompiler.core.Json.write(m));
                    }
                    public void onReply(String text) {
                        Map<String, Object> m = LocalApiServer.map("text", text);
                        sse.send("delta", cn.wxr.decompiler.core.Json.write(m));
                    }
                };
                Thread th = new Thread(new Runnable() {
                    public void run() {
                        try {
                            AiService.Turn t = AiService.run(fin, fh, fmsg, ffull, 4, cancelFlag, listener);
                            if (t.ok) {
                                Map<String, Object> m = LocalApiServer.map("reply", t.text);
                                sse.send("done", cn.wxr.decompiler.core.Json.write(m));
                            } else {
                                Map<String, Object> m = LocalApiServer.map("error",
                                        t.error == null ? "未知错误" : t.error);
                                sse.send("error", cn.wxr.decompiler.core.Json.write(m));
                            }
                        } catch (Exception e) {
                            try {
                                Map<String, Object> m = LocalApiServer.map("error", String.valueOf(e));
                                sse.send("error", cn.wxr.decompiler.core.Json.write(m));
                            } catch (Exception ignored) {
                            }
                        } finally {
                            aiCancels.remove(sid);
                            server.closeSse(sid);
                        }
                    }
                }, "cc-ai-sse");
                th.setDaemon(true);
                th.start();
                return sse;
            }
        });

        // 停止生成：把对应 session 的取消标志置 true。
        server.post("/api/ai/cancel", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                String sid = str(c.json().get("session"));
                boolean[] flag = sid == null ? null : aiCancels.get(sid);
                if (flag != null) flag[0] = true;
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("cancelled", flag != null);
                return r;
            }
        });

        // AI 会话列表/读写：Vue 面板与 Swing 共用 <workRoot>/chats 目录。
        server.get("/api/ai/sessions", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                List<Object> out = new ArrayList<Object>();
                for (String[] s : AiChatStore.listSessions()) {
                    Map<String, Object> m = LocalApiServer.map("id", s[0]);
                    m.put("title", s[1]);
                    out.add(m);
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("sessions", out);
                return r;
            }
        });

        server.get("/api/ai/session", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                String id = safeSessionId(c.q("id", ""));
                AiChatStore.Session s = AiChatStore.load(id);
                Map<String, Object> r = LocalApiServer.map("ok", s != null);
                if (s == null) {
                    r.put("error", "会话不存在或已损坏");
                    return r;
                }
                List<Object> msgs = new ArrayList<Object>();
                for (String[] m : s.messages) {
                    Map<String, Object> one = LocalApiServer.map("role", m[0]);
                    one.put("content", m[1]);
                    msgs.add(one);
                }
                r.put("id", s.id);
                r.put("title", s.title);
                r.put("messages", msgs);
                return r;
            }
        });

        server.post("/api/ai/session", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                AiChatStore.Session s = new AiChatStore.Session();
                s.id = safeSessionId(str(in.get("id")));
                s.title = str(in.get("title"));
                List<String[]> msgs = readHistory(in.get("messages"));
                for (String[] m : msgs) s.messages.add(m);
                String id = AiChatStore.save(s);
                Map<String, Object> r = LocalApiServer.map("ok", !id.isEmpty());
                r.put("id", id);
                return r;
            }
        });

        server.post("/api/ai/session/delete", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                String id = safeSessionId(str(c.json().get("id")));
                boolean ok = AiChatStore.delete(id);
                Map<String, Object> r = LocalApiServer.map("ok", ok);
                return r;
            }
        });

        // AI 配置读写（Vue 设置中心用）
        server.get("/api/ai/config", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Config cfg = Config.get();
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("baseUrl", cfg.aiBaseUrl);
                r.put("model", cfg.aiModel);
                r.put("proto", cfg.aiProto);
                r.put("scope", cfg.aiScope);
                r.put("ctxLimit", cfg.aiCtxLimit);
                // API Key 只回传是否已配置，不回传明文
                r.put("hasKey", cfg.aiApiKey != null && !cfg.aiApiKey.trim().isEmpty());
                r.put("keyMask", maskKey(cfg.aiApiKey));
                return r;
            }
        });

        server.post("/api/ai/config", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                Config cfg = Config.get();
                String base = str(in.get("baseUrl"));
                if (base != null && !base.trim().isEmpty()) {
                    String b = base.trim();
                    while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
                    // 只接受 http(s)，避免 file:// 之类被 HttpURLConnection 误用；
                    // 非法值直接忽略，不覆盖原本能用的地址。
                    if (b.startsWith("http://") || b.startsWith("https://")) cfg.aiBaseUrl = b;
                }
                String model = str(in.get("model"));
                if (model != null) cfg.aiModel = model.trim();
                String proto = str(in.get("proto"));
                if (proto != null) cfg.aiProto = "anthropic".equalsIgnoreCase(proto) ? "anthropic" : "openai";
                String scope = str(in.get("scope"));
                if (scope != null) cfg.aiScope = "full".equalsIgnoreCase(scope) ? "full" : "tool";
                Object ctx = in.get("ctxLimit");
                if (ctx instanceof Number) {
                    int n = ((Number) ctx).intValue();
                    cfg.aiCtxLimit = n < 20000 ? 20000 : (n > 2000000 ? 2000000 : n);
                }
                String key = str(in.get("apiKey"));
                // 空字符串表示"保持原值"，传 "***clear***" 表示清除
                if (key != null && !key.trim().isEmpty()) {
                    if ("***clear***".equals(key.trim())) cfg.aiApiKey = "";
                    else cfg.aiApiKey = key.trim();
                }
                cfg.save();
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("hasKey", cfg.aiApiKey != null && !cfg.aiApiKey.trim().isEmpty());
                r.put("keyMask", maskKey(cfg.aiApiKey));
                r.put("ctxLimit", cfg.aiCtxLimit);
                return r;
            }
        });

        server.get("/api/ai/tools", new LocalApiServer.Handler() {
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
        });
    }

    /** 工具调用记录 → JSON 数组。 */
    private static List<Object> toolCallsJson(AiService.Turn t) {
        List<Object> out = new ArrayList<Object>();
        for (String[] tc : t.toolCalls) {
            Map<String, Object> m = LocalApiServer.map("name", tc[0]);
            m.put("output", tc[1]);
            out.add(m);
        }
        return out;
    }

    /** 请求里的 history 数组 → {role, content} 表。 */
    @SuppressWarnings("unchecked")
    private static List<String[]> readHistory(Object raw) {
        List<String[]> out = new ArrayList<String[]>();
        if (!(raw instanceof List)) return out;
        for (Object o : (List<Object>) raw) {
            if (!(o instanceof Map)) continue;
            Map<String, Object> m = (Map<String, Object>) o;
            Object role = m.get("role");
            Object content = m.get("content");
            if (role == null || content == null) continue;
            out.add(new String[]{String.valueOf(role), String.valueOf(content)});
        }
        return out;
    }

    /** 会话 id 必须是纯文件名，拒绝 .. / 路径分隔符，防目录穿越。 */
    private static String safeSessionId(String id) {
        if (id == null) return "";
        String s = id.trim();
        if (s.isEmpty()) return "";
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            boolean ok = Character.isLetterOrDigit(ch) || ch == '-' || ch == '_';
            if (!ok) return "";
        }
        return s;
    }

    /** API Key 掩码显示。 */
    private static String maskKey(String k) {
        if (k == null || k.trim().isEmpty()) return "";
        String t = k.trim();
        if (t.length() <= 8) return t.substring(0, 1) + "****";
        return t.substring(0, 4) + "****" + t.substring(t.length() - 4);
    }

    // ================= 历史 =================

    private void registerHistory() {
        server.get("/api/history/list", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Project p = session.require();
                List<Object> out = new ArrayList<Object>();
                for (String rel : p.editedRels()) {
                    Map<String, Object> m = LocalApiServer.map("rel", rel);
                    out.add(m);
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("edited", out);
                return r;
            }
        });

        // v3.12.0：真正的文件版本历史（HistoryStore）—— Electron 前端此前完全没接上
        server.post("/api/history/open", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                String path = str(c.json().get("path"));
                if (path == null || path.trim().isEmpty()) path = c.q("path", null);
                if (path == null || path.trim().isEmpty()) throw new IllegalArgumentException("缺少 path");
                File f = new File(path.trim());
                if (!f.isFile()) throw new IllegalArgumentException("文件不存在: " + path);
                HistoryStore.ensureOrigin(f); // 打开即备份原版（同步，保证返回即可列出）
                return versionOf(f);
            }
        });

        // 按路径/内容指纹识别某个文件的版本历史（拖进历史版本或改过的文件也能认出）
        server.get("/api/history/versions", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                String path = c.q("path", "");
                if (path == null || path.trim().isEmpty()) throw new IllegalArgumentException("缺少 path");
                File f = new File(path.trim());
                if (!f.isFile()) throw new IllegalArgumentException("文件不存在: " + path);
                return versionOf(f);
            }
        });

        // 全部版本组（左侧版本面板总览）
        server.get("/api/history/groups", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                List<Object> out = new ArrayList<Object>();
                for (HistoryStore.Group g : HistoryStore.groups()) out.add(groupJson(g));
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("groups", LocalApiServer.arr(out));
                return r;
            }
        });

        // 一次「打开→修改→关闭」落成一个编辑版本
        server.post("/api/history/session", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                String path = str(in.get("path"));
                if (path == null || path.trim().isEmpty()) path = c.q("path", null);
                String text = str(in.get("text"));
                if (path == null || path.trim().isEmpty()) throw new IllegalArgumentException("缺少 path");
                if (text == null) throw new IllegalArgumentException("缺少 text");
                File f = new File(path.trim());
                String note = str(in.get("note"));
                String ts = HistoryStore.commitSession(f, text, note);
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("committed", ts != null);
                r.put("ts", ts == null ? "" : ts);
                return r;
            }
        });

        // 还原某个版本；原版组内文件缺失时自动回退到不可变保险库
        server.post("/api/history/restore", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                String groupName = str(in.get("group"));
                String ts = str(in.get("ts"));
                if (groupName == null || ts == null) throw new IllegalArgumentException("缺少 group / ts");
                File group = HistoryStore.groupByName(groupName);
                if (group == null) throw new IllegalArgumentException("版本组不存在: " + groupName);
                HistoryStore.Version found = null;
                for (HistoryStore.Version v : HistoryStore.versions(group))
                    if (ts.equals(v.ts)) { found = v; break; }
                if (found == null) throw new IllegalArgumentException("版本不存在: " + ts);
                String source = HistoryStore.restore(group, found);
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("source", source);
                return r;
            }
        });

        // 版本内容预览（只读，限 1MB）
        server.get("/api/history/content", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                String groupName = c.q("group", "");
                String file = c.q("file", "");
                File group = HistoryStore.groupByName(groupName);
                if (group == null) throw new IllegalArgumentException("版本组不存在: " + groupName);
                String text = HistoryStore.versionText(group, file, 1024 * 1024);
                if (text == null) throw new IllegalArgumentException("版本内容不存在: " + file);
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("text", text);
                r.put("truncated", text.length() >= 1024 * 1024);
                return r;
            }
        });

        // 清空历史（默认保留不可变原版保险库）
        server.post("/api/history/wipe", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                String groupName = str(c.json().get("group"));
                long freed;
                if (groupName == null || groupName.trim().isEmpty()) freed = HistoryStore.wipeAll();
                else {
                    File group = HistoryStore.groupByName(groupName);
                    if (group == null) throw new IllegalArgumentException("版本组不存在: " + groupName);
                    freed = HistoryStore.wipeGroup(group);
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("freed", freed);
                return r;
            }
        });

        server.get("/api/bookmarks", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                List<Object> out = new ArrayList<Object>();
                for (UserData.Bookmark b : UserData.bookmarks()) {
                    Map<String, Object> m = LocalApiServer.map("rel", b.rel);
                    m.put("input", b.input);
                    m.put("label", b.label);
                    m.put("line", b.line);
                    m.put("note", b.note);
                    m.put("created", b.created);
                    out.add(m);
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("bookmarks", out);
                return r;
            }
        });
    }

    // ================= 其它 =================

    private void registerMisc() {
        server.get("/api/config", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("version", Config.VERSION);
                r.put("lang", Config.get().uiLanguage);
                r.put("fontSize", Config.get().uiFontSize);
                r.put("scale", Config.get().uiScale);
                r.put("theme", Config.get().theme);
                return r;
            }
        });

        server.get("/api/i18n", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("lang", I18n.lang());
                // 前端文案表由前端自持，这里只回传当前语言，供前端切换资源包
                return r;
            }
        });

        // v3.8.0 wxr：写配置（字号 / 缩放 / 主题 / 语言 / 编辑器字号）
        server.post("/api/config", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                Config cfg = Config.get();
                int fs = intOf(in.get("fontSize"), cfg.uiFontSize);
                if (fs < 10 || fs > 22) fs = 13;
                cfg.uiFontSize = fs;
                int sc = intOf(in.get("scale"), cfg.uiScale);
                if (sc < 80 || sc > 150) sc = 100;
                cfg.uiScale = sc;
                int ef = intOf(in.get("editorFontSize"), cfg.editorFontSize);
                if (ef < 11 || ef > 30) ef = 15;
                cfg.editorFontSize = ef;
                String th = Config.normalizeTheme(str(in.get("theme")));
                // 非法主题值会让前端落进暗色分支且持久化脏数据，直接在入口拦住
                if (th != null) cfg.theme = th;
                String lang = Config.normalizeLang(str(in.get("lang")));
                if (lang != null) cfg.uiLanguage = lang;
                cfg.save();
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("version", cfg.VERSION);
                r.put("lang", cfg.uiLanguage);
                r.put("fontSize", cfg.uiFontSize);
                r.put("scale", cfg.uiScale);
                r.put("editorFontSize", cfg.editorFontSize);
                r.put("theme", cfg.theme);
                return r;
            }
        });
    }

    /** 请求里的整数（容错）。 */
    private static int intOf(Object o, int def) {
        if (o instanceof Number) return ((Number) o).intValue();
        if (o == null) return def;
        try {
            return Integer.parseInt(String.valueOf(o).trim());
        } catch (Exception e) {
            return def;
        }
    }

    // ---------- 工具 ----------

    private static Map<String, Object> targetJson(NavIndex.Target t) {
        Map<String, Object> m = LocalApiServer.map("kind", t.kind);
        m.put("internal", t.internal);
        m.put("sig", t.sig);
        m.put("display", t.display);
        m.put("javaRel", t.javaRel());
        return m;
    }

    /**
     * wxr 2026-12-06 安全加固：客户端传入的 rel 必须是工程内相对路径。
     * 拒绝绝对路径、盘符路径和 .. 回溯，防止越界读写。
     */
    private static String safeRel(String rel) {
        if (rel == null) return null;
        String r = rel.replace('\\', '/');
        while (r.startsWith("./")) r = r.substring(2);
        if (r.startsWith("/") || r.matches("^[A-Za-z]:.*") || "..".equals(r)
                || r.contains("../") || r.endsWith("/..")) {
            throw new IllegalArgumentException("非法文件路径: " + rel);
        }
        return r;
    }

    /** 写目标必须落在解包目录或反编译目录内。 */
    private static void requireInside(Project p, File target, String rel) throws Exception {
        String canon = target.getCanonicalPath();
        String dec = p.decompiledDir.getCanonicalPath();
        String unp = p.unpackedDir.getCanonicalPath();
        boolean ok = canon.equals(dec) || canon.startsWith(dec + File.separator)
                || canon.equals(unp) || canon.startsWith(unp + File.separator);
        if (!ok) throw new IllegalArgumentException("拒绝访问工程目录之外的文件: " + rel);
    }

    private static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private static String baseName(String rel) {
        int i = rel.lastIndexOf('/');
        return i < 0 ? rel : rel.substring(i + 1);
    }

    private static String dirName(String rel) {
        int i = rel.lastIndexOf('/');
        return i < 0 ? "" : rel.substring(0, i);
    }

    private static String extOf(String rel) {
        String b = baseName(rel);
        int i = b.lastIndexOf('.');
        return i <= 0 ? "" : b.substring(i + 1);
    }

    /** v3.17.0：工作区根的类型（决定左侧树用什么图标与默认打开方式）。 */
    private static String kindOf(File f) {
        if (f == null) return "file";
        if (f.isDirectory()) return "folder";
        String n = f.getName().toLowerCase();
        if (n.endsWith(".apk") || n.endsWith(".aab")) return "apk";
        if (n.endsWith(".dex")) return "dex";
        if (n.endsWith(".class")) return "class";
        if (n.endsWith(".jar") || n.endsWith(".war") || n.endsWith(".ear")
                || n.endsWith(".aar") || n.endsWith(".jmod") || n.endsWith(".zip")
                || n.endsWith(".tar") || n.endsWith(".tgz") || n.endsWith(".gz")) return "archive";
        return "file";
    }

    private static long sizeOf(Project p, String rel) {
        try {
            File f = p.javaFileFor(rel);
            if (f == null || !f.isFile()) f = p.fileInUnpacked(rel);
            return (f != null && f.isFile()) ? f.length() : 0L;
        } catch (Exception ignored) {
            return 0L;
        }
    }

    // ---------- v3.12.0 版本历史 JSON ----------

    /** 按文件识别版本组并回传完整版本列表（按内容指纹，拖入历史版本也能认出）。 */
    private static Map<String, Object> versionOf(File f) throws Exception {
        HistoryStore.Group g = HistoryStore.identify(f);
        Map<String, Object> r = LocalApiServer.map("ok", true);
        r.put("path", f.getAbsolutePath());
        r.put("matched", g != null);
        if (g == null) {
            r.put("group", "");
            r.put("source", f.getAbsolutePath());
            r.put("versions", LocalApiServer.arr(new ArrayList<Object>()));
        } else {
            r.putAll(groupJson(g));
        }
        return r;
    }

    private static Map<String, Object> groupJson(HistoryStore.Group g) {
        Map<String, Object> m = LocalApiServer.map("group", g.dir.getName());
        m.put("source", g.source == null ? "" : g.source);
        List<Object> vs = new ArrayList<Object>();
        for (HistoryStore.Version v : g.versions) vs.add(versionJson(v));
        m.put("versions", LocalApiServer.arr(vs));
        return m;
    }

    private static Map<String, Object> versionJson(HistoryStore.Version v) {
        Map<String, Object> m = LocalApiServer.map("ts", v.ts);
        m.put("type", v.type);
        m.put("label", v.display());
        m.put("size", v.size);
        m.put("file", v.file);
        m.put("note", v.note == null ? "" : v.note);
        m.put("immutable", v.immutable);
        return m;
    }

    /** 二进制查看接口入参：绝对路径 path 或工程内 rel 二选一，必须是真实文件。 */
    private File binaryFile(String path, String rel) throws Exception {
        File f = null;
        if (path != null && !path.trim().isEmpty()) {
            f = new File(path.trim());
        } else if (rel != null && !rel.trim().isEmpty()) {
            Project p = session.require();
            String safe = safeRel(rel);
            f = p.fileInUnpacked(safe);
            if (f == null || !f.isFile()) f = p.javaFileFor(safe);
            if (f != null) requireInside(p, f, safe);
        } else {
            throw new IllegalArgumentException("缺少 path / rel");
        }
        if (f == null || !f.isFile()) throw new IllegalArgumentException("文件不存在: " + (path == null ? rel : path));
        return f;
    }

    /** 压缩包接口入参校验：不存在 / 不支持的格式都给出可读错误。 */
    private static File archiveFile(String path) {
        if (path == null || path.trim().isEmpty()) throw new IllegalArgumentException("缺少 path");
        File f = new File(path.trim());
        if (!f.isFile()) throw new IllegalArgumentException("文件不存在: " + path);
        if (!ArchiveBrowser.isArchive(f))
            throw new IllegalArgumentException(ArchiveBrowser.unsupportedReason(f.getName()));
        return f;
    }

    @SuppressWarnings("unchecked")
    private static List<String> chainOf(Object o) {
        List<String> out = new ArrayList<String>();
        if (o instanceof List) {
            for (Object x : (List<Object>) o) if (x != null) out.add(String.valueOf(x));
        }
        return out;
    }

    /** 媒体接口只允许白名单扩展名，避免任意本地文件被当媒体读走。 */
    private static File mediaFile(String path) {
        if (path == null || path.trim().isEmpty()) throw new IllegalArgumentException("缺少 path");
        File f = new File(path.trim());
        if (!f.isFile()) throw new IllegalArgumentException("文件不存在: " + path);
        if (!MediaTypes.isMedia(f.getName()))
            throw new IllegalArgumentException("不支持的媒体格式: " + f.getName());
        return f;
    }

    /**
     * v3.9.0 wxr：媒体文件流式响应。
     * 关键点：整文件绝不进 byte[]，按 Range 定位后 64KB 缓冲拷贝；
     * 浏览器拖动视频进度条走 206，首屏走 200，内存占用与文件大小无关。
     */
    private static final class MediaStream implements LocalApiServer.Raw {
        private final File file;
        private final String mime;

        MediaStream(File file, String mime) {
            this.file = file;
            this.mime = mime;
        }

        public void send(com.sun.net.httpserver.HttpExchange ex) throws IOException {
            long size = file.length();
            long start = 0L;
            long end = size - 1L;
            int status = 200;
            String range = ex.getRequestHeaders().getFirst("Range");
            if (range != null && !range.trim().isEmpty()) {
                long[] r = parseRange(range, size);
                if (r != null) {
                    if (r[0] < 0) {
                        ex.getResponseHeaders().set("Accept-Ranges", "bytes");
                        ex.getResponseHeaders().set("Content-Range", "bytes */" + size);
                        ex.sendResponseHeaders(416, -1);
                        return;
                    }
                    start = r[0];
                    end = r[1];
                    status = 206;
                }
            }
            long length = size <= 0L ? 0L : (end - start + 1L);
            ex.getResponseHeaders().set("Content-Type", mime);
            ex.getResponseHeaders().set("Accept-Ranges", "bytes");
            ex.getResponseHeaders().set("Cache-Control", "private, max-age=3600");
            ex.getResponseHeaders().set("Content-Disposition",
                    "inline; filename*=UTF-8''" + percentEncode(file.getName()));
            if (status == 206)
                ex.getResponseHeaders().set("Content-Range", "bytes " + start + "-" + end + "/" + size);
            if (length <= 0L) {
                ex.sendResponseHeaders(status, -1);
                return;
            }
            ex.sendResponseHeaders(status, length);
            java.io.InputStream in = new java.io.FileInputStream(file);
            try {
                skipFully(in, start);
                java.io.OutputStream out = ex.getResponseBody();
                try {
                    byte[] buf = new byte[65536];
                    long left = length;
                    while (left > 0) {
                        int want = (int) Math.min(left, buf.length);
                        int n = in.read(buf, 0, want);
                        if (n <= 0) break;
                        out.write(buf, 0, n);
                        left -= n;
                    }
                    out.flush();
                } finally {
                    try { out.close(); } catch (Exception ignored) { }
                }
            } finally {
                try { in.close(); } catch (Exception ignored) { }
                try { ex.close(); } catch (Exception ignored) { }
            }
        }

        /** null = Range 头无法识别（按 200 全量返回）；{-1,-1} = 范围非法（416）。 */
        private static long[] parseRange(String header, long size) {
            if (!header.regionMatches(true, 0, "bytes=", 0, 6)) return null;
            try {
                String spec = header.substring(6).trim();
                int comma = spec.indexOf(',');
                if (comma >= 0) spec = spec.substring(0, comma); // 多段 Range 只取第一段
                int dash = spec.indexOf('-');
                if (dash < 0) return new long[]{-1L, -1L};
                if (size <= 0L) return new long[]{-1L, -1L};
                long start, end;
                if (dash == 0) {
                    long suffix = Long.parseLong(spec.substring(1).trim());
                    if (suffix <= 0L) return new long[]{-1L, -1L};
                    start = Math.max(0L, size - suffix);
                    end = size - 1L;
                } else {
                    start = Long.parseLong(spec.substring(0, dash).trim());
                    String right = spec.substring(dash + 1).trim();
                    end = right.isEmpty() ? size - 1L : Long.parseLong(right);
                    if (end >= size) end = size - 1L;
                }
                if (start < 0L || start > end || start >= size) return new long[]{-1L, -1L};
                return new long[]{start, end};
            } catch (Exception e) {
                return new long[]{-1L, -1L};
            }
        }

        private static void skipFully(java.io.InputStream in, long n) throws IOException {
            while (n > 0L) {
                long k = in.skip(n);
                if (k <= 0L) {
                    if (in.read() < 0) return;
                    n--;
                } else {
                    n -= k;
                }
            }
        }

        private static String percentEncode(String s) {
            byte[] bytes;
            try {
                bytes = s.getBytes("UTF-8");
            } catch (Exception e) {
                bytes = s.getBytes();
            }
            StringBuilder b = new StringBuilder(bytes.length * 3);
            for (byte bb : bytes) {
                int c = bb & 0xFF;
                if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                        || c == '-' || c == '_' || c == '.' || c == '~') {
                    b.append((char) c);
                } else {
                    b.append('%');
                    b.append(Character.toUpperCase(Character.forDigit((c >> 4) & 0xF, 16)));
                    b.append(Character.toUpperCase(Character.forDigit(c & 0xF, 16)));
                }
            }
            return b.toString();
        }
    }
}
