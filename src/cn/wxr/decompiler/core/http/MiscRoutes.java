/**
 * MiscRoutes —— 其它相关路由（v3.17.2 拆分自 ApiRoutes）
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

final class MiscRoutes extends Routes {

    MiscRoutes(LocalApiServer server, ApiRoutes.Session session) {
        super(server, session);
    }

    void register() {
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
}
