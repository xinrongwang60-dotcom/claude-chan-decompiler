/**
 * LocalApiServer —— 反编译工坊功能组件（本地 HTTP 桥接服务）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * 【用途】
 * v3.8.0 启动 Vue 前端重写计划：本类把现有 core 层的反编译/搜索/AI/历史等
 * 能力，通过本机 HTTP 接口暴露给 Vue 前端调用，实现"后端 Java 逻辑不动、
 * 前端用 Vue 组件库重写"的目标。
 *
 * 【设计要点】
 * 1) 零第三方依赖：直接用 JDK 自带的 com.sun.net.httpserver，
 *    不引入 Netty/Spring/Undertow，保持 jar 体积与启动速度不变。
 * 2) 仅监听 127.0.0.1（回环），不对外网暴露。
 * 3) 每次启动生成随机 token，所有 /api/* 请求必须在 X-CC-Token 头里带上，
 *    防止本机其它进程误调（端口可被其它程序猜到）。
 * 4) 端口随机可用（从 17860 起探测），避免与已运行的实例冲突。
 * 5) SSE 通道用于 AI 流式输出（/api/ai/chat 为 text/event-stream）。
 *
 * 【线程模型】
 * HttpServer 用线程池处理请求；反编译等耗时操作在业务线程池中执行，
 * 通过进度接口轮询状态，避免长时间占用 HTTP 工作线程。
 */
package cn.wxr.decompiler.core.http;

import cn.wxr.decompiler.core.Json;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * v3.8.0 wxr 2026-12-04：本地 HTTP 桥接服务（Vue 前端对接 core 层的通道）。
 */
public class LocalApiServer {

    /** 路由处理函数：入参为查询参数与请求体，返回响应对象（Map / List / 字符串）。 */
    public interface Handler {
        Object handle(Ctx ctx) throws Exception;
    }

    /**
     * v3.9.0 wxr：需要自己接管底层 HttpExchange 的响应（媒体 Range 流式输出）。
     * 返回 Raw 后 dispatch 不再写 JSON、也不再自动 close，由 send() 全权负责。
     */
    public interface Raw {
        void send(HttpExchange exchange) throws IOException;
    }

    /** 请求上下文。 */
    public static class Ctx {
        public final String method;
        public final String path;
        public final Map<String, String> query;
        public final String body;
        private final HttpExchange exchange;

        Ctx(HttpExchange ex, String path, Map<String, String> query, String body) {
            this.exchange = ex;
            this.method = ex.getRequestMethod();
            this.path = path;
            this.query = query;
            this.body = body;
        }

        /** v3.8.0 wxr：暴露底层 exchange，SSE 流式通道需要用它接管响应。 */
        public HttpExchange exchange() {
            return exchange;
        }

        /** 取查询参数，空则返回默认值。 */
        public String q(String key, String def) {
            String v = query.get(key);
            return (v == null || v.isEmpty()) ? def : v;
        }

        public int qi(String key, int def) {
            try {
                return Integer.parseInt(q(key, String.valueOf(def)).trim());
            } catch (Exception e) {
                return def;
            }
        }

        public boolean qb(String key, boolean def) {
            String v = q(key, null);
            if (v == null || v.isEmpty()) return def;
            return "true".equalsIgnoreCase(v.trim()) || "1".equals(v.trim());
        }

        /** 解析 JSON 请求体为 Map（顶层必须是对象）。 */
        @SuppressWarnings("unchecked")
        public Map<String, Object> json() {
            if (body == null || body.trim().isEmpty()) return new LinkedHashMap<String, Object>();
            Object o = Json.parse(body);
            if (o instanceof Map) return (Map<String, Object>) o;
            return new LinkedHashMap<String, Object>();
        }

        public String bodyText() {
            return body == null ? "" : body;
        }
    }

    /** 实际监听端口（start() 遇端口抢占会顺延调整）。 */
    private volatile int port;
    private final String token;
    private final Map<String, Handler> routes = new LinkedHashMap<String, Handler>();
    private final Map<String, SseSession> sse = new HashMap<String, SseSession>();
    private HttpServer server;
    private ExecutorService pool;

    /** SSE 会话（AI 流式输出）。 */
    public static class SseSession {
        final HttpExchange exchange;
        final OutputStream out;

        SseSession(HttpExchange ex, OutputStream o) {
            this.exchange = ex;
            this.out = o;
        }

        /** 推送一条 SSE 数据帧。 */
        public synchronized void send(String event, String data) {
            try {
                StringBuilder sb = new StringBuilder();
                if (event != null && !event.isEmpty()) sb.append("event: ").append(event).append('\n');
                // data 多行需逐行加 data: 前缀
                String[] lines = data == null ? new String[]{""} : data.split("\n", -1);
                for (String ln : lines) sb.append("data: ").append(ln).append('\n');
                sb.append('\n');
                out.write(sb.toString().getBytes(StandardCharsets.UTF_8));
                out.flush();
            } catch (IOException ignored) {
                // 客户端断开属正常情况
            }
        }

        public synchronized void close() {
            try {
                out.close();
            } catch (Exception ignored) {
            }
            try {
                exchange.close();
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * v3.8.0 wxr：创建服务实例。端口优先用传入值，0 表示自动探测。
     */
    public LocalApiServer(int wantPort) {
        this.port = wantPort > 0 ? wantPort : pickPort();
        this.token = Long.toHexString(Thread.currentThread().getId())
                + "-" + Long.toHexString(new java.security.SecureRandom().nextLong());
    }

    /**
     * 从 17860 起找一个空闲端口。
     *
     * v3.8.0 wxr：不能用 HttpServer.create() 来探测 —— 它会带 SO_REUSEADDR，
     * 探测实例 stop() 之后端口仍处于「可绑定但会冲突」状态，正式 bind 时
     * 抛 Address already in use。改用裸 ServerSocket 试探最可靠。
     */
    private static int pickPort() {
        for (int p = 17860; p < 17960; p++) {
            java.net.ServerSocket ss = null;
            try {
                ss = new java.net.ServerSocket();
                ss.setReuseAddress(false);
                ss.bind(new InetSocketAddress("127.0.0.1", p), 1);
                ss.close();
                ss = null;
                return p;
            } catch (IOException ignored) {
                // 端口被占用，换下一个
            } finally {
                if (ss != null) {
                    try {
                        ss.close();
                    } catch (IOException ignored) {
                    }
                }
            }
        }
        return 17860;
    }

    /** 注册路由。path 形如 "/api/tree"，method 为 "GET"/"POST"（null 表示任意）。 */
    public void route(String path, String method, Handler h) {
        routes.put(key(method, path), h);
    }

    public void get(String path, Handler h) {
        route(path, "GET", h);
    }

    public void post(String path, Handler h) {
        route(path, "POST", h);
    }

    private static String key(String method, String path) {
        return (method == null ? "*" : method) + " " + path;
    }

    public int port() {
        return port;
    }

    public String token() {
        return token;
    }

    /** 前端访问入口（前端跑在浏览器/Electron 里时用）。 */
    public String baseUrl() {
        return "http://127.0.0.1:" + port;
    }

    /**
     * v3.8.0 wxr：启动服务。端口被抢占时自动顺延重试（探测与 bind 之间存在竞态）。
     */
    public void start() throws IOException {
        IOException last = null;
        for (int attempt = 0; attempt < 20; attempt++) {
            try {
                doStart();
                return;
            } catch (IOException e) {
                last = e;
                // 端口被抢占：换一个端口重试（token 不变，port 字段更新）
                int next = port + 1;
                if (next >= 17960) next = 17860;
                port = next;
            }
        }
        throw last == null ? new IOException("无法绑定本地端口") : last;
    }

    private void doStart() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        final AtomicInteger seq = new AtomicInteger();
        ThreadFactory tf = new ThreadFactory() {
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "cc-api-" + seq.incrementAndGet());
                t.setDaemon(true);
                return t;
            }
        };
        pool = Executors.newFixedThreadPool(8, tf);
        server.setExecutor(pool);
        server.createContext("/", new HttpHandler() {
            public void handle(HttpExchange ex) throws IOException {
                dispatch(ex);
            }
        });
        server.start();
    }

    /** 停止服务（关闭全部 SSE 会话）。 */
    public void stop() {
        for (SseSession s : sse.values()) s.close();
        sse.clear();
        if (server != null) server.stop(0);
        if (pool != null) pool.shutdownNow();
    }

    /** 打开一条 SSE 通道并登记会话。 */
    public SseSession openSse(HttpExchange ex, String id) throws IOException {
        ex.getResponseHeaders().add("Content-Type", "text/event-stream; charset=utf-8");
        ex.getResponseHeaders().add("Cache-Control", "no-cache");
        ex.getResponseHeaders().add("Connection", "keep-alive");
        ex.sendResponseHeaders(200, 0);
        OutputStream out = ex.getResponseBody();
        SseSession s = new SseSession(ex, out);
        if (id != null) sse.put(id, s);
        return s;
    }

    public SseSession sse(String id) {
        return sse.get(id);
    }

    public void closeSse(String id) {
        SseSession s = sse.remove(id);
        if (s != null) s.close();
    }

    /** 路由分发 + token 校验 + 统一错误处理。 */
    private void dispatch(HttpExchange ex) throws IOException {
        boolean rawHandled = false;
        try {
            String raw = ex.getRequestURI().getRawPath();
            String path = raw;
            String qs = ex.getRequestURI().getRawQuery();
            Map<String, String> query = parseQuery(qs);

            // wxr 2026-12-06 安全加固：不再全局放开 CORS。
            // 只允许 Electron 渲染进程（file:// 的 Origin: null）与本地 Vite dev server；
            // 普通网页来源拿不到 CORS 头，也就读不到任何响应。
            String origin = ex.getRequestHeaders().getFirst("Origin");
            boolean devOrigin = origin != null
                    && origin.matches("^http://(localhost|127\\.0\\.0\\.1)(:\\d+)?$");
            if (devOrigin) {
                ex.getResponseHeaders().add("Access-Control-Allow-Origin", origin);
                ex.getResponseHeaders().add("Vary", "Origin");
            } else if ("null".equals(origin)) {
                ex.getResponseHeaders().add("Access-Control-Allow-Origin", "null");
                ex.getResponseHeaders().add("Vary", "Origin");
            }
            ex.getResponseHeaders().add("Access-Control-Allow-Headers", "Content-Type, X-CC-Token");
            ex.getResponseHeaders().add("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
            if ("OPTIONS".equalsIgnoreCase(ex.getRequestMethod())) {
                ex.sendResponseHeaders(204, -1);
                ex.close();
                return;
            }

            // 内置接口
            if ("/api/ping".equals(path)) {
                writeJson(ex, 200, map("ok", true, "version", cn.wxr.decompiler.core.Config.VERSION,
                        "port", port));
                return;
            }
            // 前端引导页：返回 token
            // wxr 2026-12-06 安全加固：只允许本地开发来源或无 Origin 的本机进程读取；
            // Electron 渲染进程的 token 由 preload 直接从后端 stdout 注入，不依赖此接口。
            if ("/api/bootstrap".equals(path)) {
                if (origin != null && !devOrigin) {
                    writeJson(ex, 403, map("ok", false, "error", "来源不被允许"));
                    return;
                }
                writeJson(ex, 200, map("ok", true, "token", token,
                        "version", cn.wxr.decompiler.core.Config.VERSION));
                return;
            }

            // 业务路由：token 校验
            if (path.startsWith("/api/")) {
                String tk = ex.getRequestHeaders().getFirst("X-CC-Token");
                if (tk == null) tk = query.get("token");
                if (!token.equals(tk)) {
                    writeJson(ex, 403, map("ok", false, "error", "token 无效"));
                    return;
                }
            }

            Handler h = routes.get(key(ex.getRequestMethod(), path));
            if (h == null) h = routes.get(key(null, path));
            if (h == null) {
                writeJson(ex, 404, map("ok", false, "error", "未知接口 " + path));
                return;
            }
            String body = readBody(ex);
            Ctx ctx = new Ctx(ex, path, query, body);
            Object result;
            try {
                result = h.handle(ctx);
            } catch (Exception e) {
                String msg = e.getMessage() == null ? e.toString() : e.getMessage();
                writeJson(ex, 500, map("ok", false, "error", msg));
                return;
            }
            if (result instanceof SseSession) {
                // SSE 通道由 handler 后台线程持有，不能在这里 close，
                // 否则只发出第一帧 open 就把 exchange 关掉，前端永远等不到 done/error。
                rawHandled = true;
                return;
            }
            if (result instanceof Raw) {
                // 媒体流式响应自己写状态码/响应头/正文并关闭 exchange。
                rawHandled = true;
                ((Raw) result).send(ex);
                return;
            }
            writeJson(ex, 200, result);
        } catch (Throwable t) {
            try {
                writeJson(ex, 500, map("ok", false, "error", String.valueOf(t)));
            } catch (Exception ignored) {
            }
        } finally {
            if (!rawHandled) {
                try {
                    ex.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    /** 读请求体（UTF-8）。 */
    private static String readBody(HttpExchange ex) throws IOException {
        InputStream in = ex.getRequestBody();
        if (in == null) return "";
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    /** 解析查询串。 */
    static Map<String, String> parseQuery(String qs) {
        Map<String, String> m = new HashMap<String, String>();
        if (qs == null || qs.isEmpty()) return m;
        for (String pair : qs.split("&")) {
            if (pair.isEmpty()) continue;
            int i = pair.indexOf('=');
            String k = i < 0 ? pair : pair.substring(0, i);
            String v = i < 0 ? "" : pair.substring(i + 1);
            try {
                k = URLDecoder.decode(k, "UTF-8");
                v = URLDecoder.decode(v, "UTF-8");
            } catch (Exception ignored) {
            }
            m.put(k, v);
        }
        return m;
    }

    /** 输出 JSON 响应。 */
    static void writeJson(HttpExchange ex, int code, Object body) throws IOException {
        byte[] data = Json.write(body).getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(code, data.length);
        OutputStream os = ex.getResponseBody();
        os.write(data);
        os.flush();
    }

    // ---------- 小工具 ----------

    /** 构造单键 Map（值可为 null）。 */
    public static Map<String, Object> map(String k, Object v) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put(k, v);
        return m;
    }

    /** 构造双键 Map。 */
    public static Map<String, Object> map(String k1, Object v1, String k2, Object v2) {
        Map<String, Object> m = map(k1, v1);
        m.put(k2, v2);
        return m;
    }

    /** 构造三键 Map。 */
    public static Map<String, Object> map(String k1, Object v1, String k2, Object v2,
            String k3, Object v3) {
        Map<String, Object> m = map(k1, v1, k2, v2);
        m.put(k3, v3);
        return m;
    }

    /** 把 List 转成 JSON 数组（null 安全）。 */
    public static List<Object> arr(List<?> src) {
        return src == null ? new java.util.ArrayList<Object>() : new java.util.ArrayList<Object>(src);
    }
}
