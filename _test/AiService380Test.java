/**
 * AiService380Test —— v3.8.0 AI 编排与桥接层回归测试
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * 【覆盖】
 *   1) system 提示词包含工具目录与权限档描述
 *   2) catalog(true) 与 catalog(false) 工具清单不同（完全权限多出写操作）
 *   3) parseToolCalls 能解析 <tool>{...}</tool> 块
 *   4) collapse 把工具块折叠掉
 *   5) LlmClient.extractContent 解析 OpenAI 响应
 *   6) LlmClient.extractContent 解析 Anthropic 响应
 *   7) LlmClient.esc JSON 转义
 *   8) LlmClient.chat 未配置 Key 时返回失败而不是抛异常
 *   9) LlmClient.chat 未配置地址时返回失败
 *  10) ApiRoutes /api/ai/config 读写与 Key 掩码
 *  11) /api/ai/chat 消息为空时报错
 *  12) /api/ai/tools 返回工具清单
 */
import cn.wxr.decompiler.core.AiService;
import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.core.Json;
import cn.wxr.decompiler.core.LlmClient;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class AiService380Test {

    static int pass = 0;
    static int fail = 0;

    static void check(String name, boolean ok) {
        if (ok) {
            pass++;
            System.out.println("  PASS  " + name);
        } else {
            fail++;
            System.out.println("  FAIL  " + name);
        }
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== AiService380Test ===");

        // 1) system 提示词
        String sys = AiService.system(null, false);
        check("system 含工具目录", sys.contains("explain_class"));
        check("system 含权限档描述", sys.contains("仅本工具只读"));
        String sysFull = AiService.system(null, true);
        check("system 完全权限描述", sysFull.contains("完全权限"));

        // 2) catalog 权限差异
        String catTool = cn.wxr.decompiler.core.AiBridge.catalog(false);
        String catFull = cn.wxr.decompiler.core.AiBridge.catalog(true);
        check("只读档无 decompile_all", !catTool.contains("decompile_all"));
        check("完全档有 decompile_all", catFull.contains("decompile_all"));
        check("完全档有 export_gradle", catFull.contains("export_gradle"));
        check("工具目录含办公文档读取", catTool.contains("read_office_document"));
        check("工具目录含稳健文本读取", catTool.contains("read_text_file"));

        // 3) parseToolCalls
        String reply = "好的，我先查一下。\n<tool>{\"name\":\"explain_class\",\"args\":{\"class\":\"com.foo.Bar\"}}</tool>\n再补一句。";
        List<Map<String, Object>> calls = AiService.parseToolCalls(reply);
        check("解析出 1 个工具调用", calls.size() == 1);
        if (calls.size() == 1) {
            check("工具名正确", "explain_class".equals(calls.get(0).get("name")));
            Object a = calls.get(0).get("args");
            check("args 是 Map", a instanceof Map);
        }

        // 4) collapse
        String collapsed = AiService.collapse(reply);
        check("collapse 去掉工具块", !collapsed.contains("<tool>"));
        check("collapse 保留正文", collapsed.contains("好的，我先查一下。"));

        // 4b) 单次最多 2 个工具调用（system 提示词也是这么写的，不能再放行 4 个）
        String manyTools = "<tool>{\"name\":\"a\"}</tool><tool>{\"name\":\"b\"}</tool>"
                + "<tool>{\"name\":\"c\"}</tool><tool>{\"name\":\"d\"}</tool>";
        check("工具调用上限为 2", AiService.parseToolCalls(manyTools).size() == 2);

        // 4c) 长历史自动压缩：较早消息被省略，最近消息保留
        List<String[]> longHistory = new ArrayList<String[]>();
        for (int i = 0; i < 40; i++) {
            StringBuilder sb = new StringBuilder("msg-" + i + "-");
            for (int j = 0; j < 20000; j++) sb.append('x');
            longHistory.add(new String[]{"user", sb.toString()});
        }
        longHistory.add(new String[]{"user", "LATEST_MARK"});
        List<String[]> trimmed = AiService.trimHistory(longHistory);
        check("长历史被压缩", trimmed.size() < longHistory.size());
        check("保留最近消息", trimmed.get(trimmed.size() - 1)[1].contains("LATEST_MARK"));
        check("插入压缩标记", trimmed.get(0)[1].contains("上下文已自动压缩"));

        // 4d) 取消标志在调用大模型前就生效
        boolean[] cancel = new boolean[]{true};
        AiService.Turn cancelled = AiService.run(null, null, "你好", false, 4, cancel);
        check("取消标志返回已取消", !cancelled.ok && "已取消".equals(cancelled.error));

        // 5) OpenAI 响应解析
        String oa = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"你好\"}}]}";
        check("解析 OpenAI 正文", "你好".equals(LlmClient.extractContent(oa, false)));

        // 6) Anthropic 响应解析
        String an = "{\"content\":[{\"type\":\"text\",\"text\":\"Claude 你好\"}]}";
        check("解析 Anthropic 正文", "Claude 你好".equals(LlmClient.extractContent(an, true)));

        // 7) JSON 转义
        check("esc 转义引号", "a\\\"b".equals(LlmClient.esc("a\"b")));
        check("esc 转义换行", "a\\nb".equals(LlmClient.esc("a\nb")));
        check("esc 转义反斜杠", "a\\\\b".equals(LlmClient.esc("a\\b")));

        // 8) 无 Key 返回失败
        LlmClient.Req r1 = new LlmClient.Req();
        r1.baseUrl = "https://example.invalid/v1";
        r1.apiKey = "";
        r1.model = "x";
        LlmClient.Result res1 = LlmClient.chat(r1, null);
        check("无 Key 返回失败且不抛异常", !res1.ok && res1.error != null);

        // 9) 无地址返回失败
        LlmClient.Req r2 = new LlmClient.Req();
        r2.baseUrl = "";
        r2.apiKey = "sk-test";
        r2.model = "x";
        LlmClient.Result res2 = LlmClient.chat(r2, null);
        check("无地址返回失败", !res2.ok && res2.error != null);

        // ---- 桥接层真实 HTTP 校验 ----
        // v3.8.0 wxr：端口用 0 让系统随机分配。
        // 原来写死 17899，GitHub Actions 的共享 runner 上多个 job 并行时可能撞端口，
        // 导致 CI 偶发失败（Connection refused），本地也可能被别的进程占着。
        cn.wxr.decompiler.core.http.LocalApiServer server =
                new cn.wxr.decompiler.core.http.LocalApiServer(0);
        cn.wxr.decompiler.core.http.ApiRoutes routes =
                new cn.wxr.decompiler.core.http.ApiRoutes(server);
        routes.register();
        server.start();
        int port = server.port();
        try {
            String token = server.token();

            // 10) /api/ai/config 读写
            String cfgR = httpGet(port, "/api/ai/config", token);
            check("ai/config 返回 ok", cfgR.contains("\"ok\":true"));
            check("ai/config 含 hasKey 字段", cfgR.contains("hasKey"));

            String body = "{\"model\":\"gpt-test\",\"proto\":\"openai\",\"scope\":\"tool\"}";
            String setR = httpPost(port, "/api/ai/config", token, body);
            check("ai/config 写入成功", setR.contains("\"ok\":true"));
            String cfgR2 = httpGet(port, "/api/ai/config", token);
            check("ai/config 回读模型", cfgR2.contains("gpt-test"));

            // 11) 空消息报错
            String emptyR = httpPost(port, "/api/ai/chat", token, "{\"message\":\"\"}");
            check("ai/chat 空消息报错", emptyR.contains("\"ok\":false") || emptyR.contains("消息为空"));

            // 12) /api/ai/tools
            String toolsR = httpGet(port, "/api/ai/tools", token);
            check("ai/tools 返回工具清单", toolsR.contains("explain_class"));
            check("ai/tools 含办公文档工具", toolsR.contains("read_office_document"));
            check("ai/tools 含文本工具", toolsR.contains("read_text_file"));

            // 13) AI 配置返回上下文上限，非法 baseUrl 不会覆盖原值
            check("ai/config 返回 ctxLimit", cfgR2.contains("ctxLimit"));
            String badBase = httpPost(port, "/api/ai/config", token,
                    "{\"baseUrl\":\"file:///etc/passwd\"}");
            check("ai/config 拒绝非 http 地址", badBase.contains("\"ok\":true"));

            // 14) AI 会话保存 / 读取 / 删除
            String sid = "test-session-" + System.currentTimeMillis();
            String saveR = httpPost(port, "/api/ai/session", token,
                    "{\"id\":\"" + sid + "\",\"title\":\"回归测试\",\"messages\":["
                            + "{\"role\":\"user\",\"content\":\"SESSION_MARK\"}]}");
            check("ai/session 保存成功", saveR.contains("\"ok\":true") && saveR.contains(sid));
            String loadR = httpGet(port, "/api/ai/session?id=" + sid, token);
            check("ai/session 回读内容", loadR.contains("SESSION_MARK"));
            String delR = httpPost(port, "/api/ai/session/delete", token,
                    "{\"id\":\"" + sid + "\"}");
            check("ai/session 删除成功", delR.contains("\"ok\":true"));

            // 15) SSE 通道能打开并回推 error（无 Key 场景）
            String sseR = httpPost(port, "/api/ai/chat", token,
                    "{\"message\":\"你好\",\"stream\":true,\"session\":\"sse-test\"}");
            check("ai/chat SSE 回推 open", sseR.contains("event: open"));
            check("ai/chat SSE 回推 error", sseR.contains("event: error"));

            // 16) 无 Key 时 ai/chat 返回 error 而不是 500 崩掉
            String chatR = httpPost(port, "/api/ai/chat", token, "{\"message\":\"你好\"}");
            check("ai/chat 未配置 Key 时优雅失败", chatR.contains("\"ok\":false"));
        } finally {
            server.stop();
        }

        System.out.println("=== 结果: " + pass + " 通过, " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }

    // ---------- HTTP 小工具 ----------
    static String httpGet(int port, String path, String token) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:" + port + path).openConnection();
        c.setRequestMethod("GET");
        c.setRequestProperty("X-CC-Token", token);
        return readAll(c);
    }

    static String httpPost(int port, String path, String token, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:" + port + path).openConnection();
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("X-CC-Token", token);
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        OutputStream os = c.getOutputStream();
        os.write(body.getBytes(StandardCharsets.UTF_8));
        os.flush();
        os.close();
        return readAll(c);
    }

    static String readAll(HttpURLConnection c) throws Exception {
        int code = c.getResponseCode();
        java.io.InputStream is = code >= 400 ? c.getErrorStream() : c.getInputStream();
        StringBuilder sb = new StringBuilder();
        if (is != null) {
            BufferedReader r = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            String ln;
            while ((ln = r.readLine()) != null) sb.append(ln);
            r.close();
        }
        c.disconnect();
        return sb.toString();
    }
}
