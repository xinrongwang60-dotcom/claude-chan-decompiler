/**
 * LlmClient —— 反编译工坊功能组件（大模型调用客户端）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * 【用途】
 * v3.8.0 前端重写：把原来写在 ui/AiChatPanel.java 里的 LLM 请求逻辑抽到 core 层，
 * 让 Swing 界面与 Vue 前端（经 HTTP 桥接层）共用同一份实现，避免两套代码跑偏。
 *
 * 【支持协议】
 *   openai    —— OpenAI 兼容 /chat/completions
 *                （DeepSeek / Kimi / OpenAI / Codex / Gemini / Groq / 通义 / 智谱 / Ollama）
 *   anthropic —— Anthropic 官方 /v1/messages（Claude）
 */
package cn.wxr.decompiler.core;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * v3.8.0 wxr 2026-12-04：大模型调用客户端（Swing 与 Vue 前端共用）。
 */
public final class LlmClient {

    /** 单次请求结果（文本 + 出错信息）。 */
    public static final class Result {
        public final boolean ok;
        public final String text;
        public final String error;

        Result(boolean ok, String text, String error) {
            this.ok = ok;
            this.text = text;
            this.error = error;
        }

        static Result good(String t) {
            return new Result(true, t, null);
        }

        static Result bad(String e) {
            return new Result(false, null, e);
        }
    }

    /** 请求参数。 */
    public static final class Req {
        public String baseUrl = "";
        public String apiKey = "";
        public String model = "";
        /** openai / anthropic */
        public String proto = "openai";
        public String system = "";
        /** 消息表，每项 {role, content}，role 取 user / assistant */
        public List<String[]> messages;
        /** >0 时附加 max_tokens 上限 */
        public int maxTokens;
    }

    private LlmClient() {
    }

    /**
     * 发一次对话请求（同步，阻塞直到返回或超时）。
     *
     * @param cancelFlag 若非 null 且变为 true 则提前中止（用于"停止生成"）
     */
    public static Result chat(Req req, final boolean[] cancelFlag) {
        if (req == null) return Result.bad("请求参数为空");
        if (req.baseUrl == null || req.baseUrl.trim().isEmpty()) return Result.bad("未配置 API 地址");
        if (req.apiKey == null || req.apiKey.trim().isEmpty()) return Result.bad("未配置 API Key");
        boolean anthropic = "anthropic".equalsIgnoreCase(req.proto);
        String url;
        StringBuilder body = new StringBuilder();
        String modelStr = esc(req.model == null ? "" : req.model);
        if (anthropic) {
            url = req.baseUrl.endsWith("/") ? req.baseUrl + "v1/messages" : req.baseUrl + "/v1/messages";
            body.append("{\"model\": \"").append(modelStr)
                    .append("\", \"temperature\": 0.2, \"stream\": false");
            body.append(", \"max_tokens\": ").append(req.maxTokens > 0 ? req.maxTokens : 4096);
            body.append(", \"system\": \"").append(esc(req.system)).append("\"");
            body.append(", \"messages\": [");
            boolean first = true;
            if (req.messages != null) {
                for (String[] msg : req.messages) {
                    if (msg == null || msg.length < 2) continue;
                    if (!"user".equals(msg[0]) && !"assistant".equals(msg[0])) continue;
                    if (!first) body.append(", ");
                    first = false;
                    body.append("{\"role\": \"").append(msg[0]).append("\", \"content\": \"")
                            .append(esc(msg[1])).append("\"}");
                }
            }
            body.append("]}");
        } else {
            url = req.baseUrl.endsWith("/") ? req.baseUrl + "chat/completions" : req.baseUrl + "/chat/completions";
            body.append("{\"model\": \"").append(modelStr)
                    .append("\", \"temperature\": 0.2, \"stream\": false");
            if (req.maxTokens > 0) body.append(", \"max_tokens\": ").append(req.maxTokens);
            body.append(", \"messages\": [");
            body.append("{\"role\": \"system\", \"content\": \"").append(esc(req.system)).append("\"}");
            if (req.messages != null) {
                for (String[] msg : req.messages) {
                    if (msg == null || msg.length < 2) continue;
                    body.append(", {\"role\": \"").append(msg[0]).append("\", \"content\": \"")
                            .append(esc(msg[1])).append("\"}");
                }
            }
            body.append("]}");
        }

        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(180000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            if (anthropic) {
                conn.setRequestProperty("x-api-key", req.apiKey);
                conn.setRequestProperty("anthropic-version", "2023-06-01");
            } else {
                conn.setRequestProperty("Authorization", "Bearer " + req.apiKey);
            }
            byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
            OutputStream os = conn.getOutputStream();
            try {
                os.write(payload);
                os.flush();
            } finally {
                os.close();
            }
            int code = conn.getResponseCode();
            InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            StringBuilder sb = new StringBuilder();
            if (is != null) {
                InputStreamReader r = new InputStreamReader(is, StandardCharsets.UTF_8);
                try {
                    char[] buf = new char[4096];
                    int n;
                    while ((n = r.read(buf)) > 0) {
                        if (cancelFlag != null && cancelFlag[0]) return Result.bad("已取消");
                        sb.append(buf, 0, n);
                    }
                } finally {
                    r.close();
                }
            }
            String text = sb.toString();
            if (code >= 400) {
                return Result.bad("HTTP " + code + ": " + trim(text, 400));
            }
            return Result.good(extractContent(text, anthropic));
        } catch (Exception e) {
            return Result.bad(e.getMessage() == null ? e.toString() : e.getMessage());
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** 从响应 JSON 里取正文。OpenAI 取 choices[0].message.content，Anthropic 取 content[0].text。 */
    public static String extractContent(String json, boolean anthropic) {
        try {
            Object o = Json.parse(json);
            if (!(o instanceof java.util.Map)) return json;
            @SuppressWarnings("unchecked")
            java.util.Map<String, Object> m = (java.util.Map<String, Object>) o;
            if (anthropic) {
                Object cs = m.get("content");
                if (cs instanceof List) {
                    List<?> arr = (List<?>) cs;
                    StringBuilder sb = new StringBuilder();
                    for (Object c : arr) {
                        if (c instanceof java.util.Map) {
                            Object t = ((java.util.Map<?, ?>) c).get("text");
                            if (t != null) sb.append(t);
                        }
                    }
                    if (sb.length() > 0) return sb.toString();
                }
                return json;
            }
            Object choices = m.get("choices");
            if (choices instanceof List) {
                List<?> arr = (List<?>) choices;
                if (!arr.isEmpty() && arr.get(0) instanceof java.util.Map) {
                    Object msg = ((java.util.Map<?, ?>) arr.get(0)).get("message");
                    if (msg instanceof java.util.Map) {
                        Object c = ((java.util.Map<?, ?>) msg).get("content");
                        if (c != null) return String.valueOf(c);
                    }
                }
            }
            return json;
        } catch (Exception e) {
            return json;
        }
    }

    /** JSON 字符串转义。 */
    public static String esc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                case '\b': b.append("\\b"); break;
                case '\f': b.append("\\f"); break;
                default:
                    if (c < 0x20) {
                        b.append(String.format("\\u%04x", (int) c));
                    } else {
                        b.append(c);
                    }
            }
        }
        return b.toString();
    }

    private static String trim(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
