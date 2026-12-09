/**
 * NavRoutes —— 导航相关路由（v3.17.2 拆分自 ApiRoutes）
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

final class NavRoutes extends Routes {

    NavRoutes(LocalApiServer server, ApiRoutes.Session session) {
        super(server, session);
    }

    void register() {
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

}
