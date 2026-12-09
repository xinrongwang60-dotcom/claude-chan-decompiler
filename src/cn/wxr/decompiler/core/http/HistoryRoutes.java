/**
 * HistoryRoutes —— 历史相关路由（v3.17.2 拆分自 ApiRoutes）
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

final class HistoryRoutes extends Routes {

    HistoryRoutes(LocalApiServer server, ApiRoutes.Session session) {
        super(server, session);
    }

    void register() {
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

}
