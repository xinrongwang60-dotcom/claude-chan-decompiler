/**
 * AiRoutes —— AI相关路由（v3.17.2 拆分自 ApiRoutes）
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

final class AiRoutes extends Routes {

    /** 流式对话的取消标志：session id → flag，停止生成时置 true。 */
    final Map<String, boolean[]> aiCancels = new ConcurrentHashMap<String, boolean[]>();

    AiRoutes(LocalApiServer server, ApiRoutes.Session session) {
        super(server, session);
    }

    void register() {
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
                for (String n : ApiRoutes.AI_TOOL_NAMES) {
                    tools.add(n);
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("tools", tools);
                return r;
            }
        });
    }

    /** 工具调用记录 → JSON 数组。 */
    static List<Object> toolCallsJson(AiService.Turn t) {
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
    static List<String[]> readHistory(Object raw) {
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
    static String safeSessionId(String id) {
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
    static String maskKey(String k) {
        if (k == null || k.trim().isEmpty()) return "";
        String t = k.trim();
        if (t.length() <= 8) return t.substring(0, 1) + "****";
        return t.substring(0, 4) + "****" + t.substring(t.length() - 4);
    }

}
