/**
 * ApiRoutes —— 本地 HTTP 接口注册入口（门面）（v3.17.2）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-10（v3.17.2）
 *
 * 【用途】
 * 把 core 层已有能力注册成 /api/* 路由，供 Vue 前端调用。
 *
 * 【v3.17.2 拆分说明】
 * 原文件 2000 行、八块业务挤在一起。现在按业务拆成：
 *   ProjectRoutes  工程   /api/project/*  /api/workspace/*
 *   FileRoutes     文件   /api/file/*  /api/binary/*  /api/media/*  /api/archive/*  /api/document/*
 *   SearchRoutes   搜索   /api/search/*
 *   NavRoutes      导航   /api/nav/*
 *   EngineRoutes   引擎   /api/engine/*
 *   AiRoutes       AI     /api/ai/*（SSE）
 *   HistoryRoutes  历史   /api/history/*
 *   MiscRoutes     其它   /api/config  /api/i18n  /api/audit 等
 *
 * 本类只保留三样东西：Session（工程上下文，被各路由共享）、AI 工具名清单、
 * 以及一个把各业务路由注册起来的 register()。**对外 URL 契约完全不变**，
 * 因此前端 / MCP / CLI 都不用改。
 */
package cn.wxr.decompiler.core.http;

import cn.wxr.decompiler.core.NavIndex;
import cn.wxr.decompiler.core.Project;
import cn.wxr.decompiler.engine.CfrEngine;
import cn.wxr.decompiler.engine.Engine;
import cn.wxr.decompiler.engine.FernflowerEngine;
import cn.wxr.decompiler.engine.JadxEngine;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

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
            // v3.19.0：包内条目读写（与 CLI --archive-* / MCP archive_* 同名同义）
            "archive_list", "archive_read", "archive_write", "archive_export", "archive_formats",
            "decompile_all", "export_gradle", "patch_jar"};

    private final LocalApiServer server;
    private final Session session = new Session();

    public ApiRoutes(LocalApiServer server) {
        this.server = server;
    }

    public Session session() {
        return session;
    }

    /** 注册全部路由（顺序不影响匹配，仅便于排查）。 */
    public void register() {
        new ProjectRoutes(server, session).register();
        new FileRoutes(server, session).register();
        new SearchRoutes(server, session).register();
        new NavRoutes(server, session).register();
        new EngineRoutes(server, session).register();
        new AiRoutes(server, session).register();
        new HistoryRoutes(server, session).register();
        new MiscRoutes(server, session).register();
    }
}
