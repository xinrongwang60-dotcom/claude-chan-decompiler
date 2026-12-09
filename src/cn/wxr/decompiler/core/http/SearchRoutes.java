/**
 * SearchRoutes —— 搜索相关路由（v3.17.2 拆分自 ApiRoutes）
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

final class SearchRoutes extends Routes {

    SearchRoutes(LocalApiServer server, ApiRoutes.Session session) {
        super(server, session);
    }

    void register() {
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

}
