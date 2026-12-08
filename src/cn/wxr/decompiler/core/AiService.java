/**
 * AiService —— 反编译工坊功能组件（AI 对话编排服务）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * 【用途】
 * v3.8.0 前端重写：把 Swing 侧 AiChatPanel 里的「system 提示词构造 + 工具调用循环 +
 * 上下文压缩」三段逻辑抽到 core 层，Swing 与 Vue 前端（经 HTTP 桥接层）共用，
 * 避免两套 AI 行为跑偏（历史上 Swing 版每改一处，Vue 版就得跟一次）。
 *
 * 【流程】
 *   1) 用 AiService.system(...) 造 system 提示词（工具目录 + 行为约束）
 *   2) 用 LlmClient 发一轮请求
 *   3) 若回复里含 <tool>{...}</tool> 块 → AiBridge.exec 执行 → 结果以
 *      TOOL_RESULT 回喂为一条 user 消息 → 再请求下一轮（最多 maxRounds 轮）
 *   4) 全部轮次结束，把最终回复（折叠掉工具块）交给前端
 *
 * 【权限】
 *   scope = "tool" 只读分析；scope = "full" 追加写操作（全量反编译/导出工程/打补丁）。
 */
package cn.wxr.decompiler.core;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v3.8.0 wxr 2026-12-04：AI 对话编排（core 层，Swing / Vue 共用）。
 */
public final class AiService {

    /** 工具调用块：<tool>{...}</tool> */
    private static final Pattern TOOL_CALL =
            Pattern.compile("<tool>\\s*([\\s\\S]*?)\\s*</tool>");

    /** 过程回调：SSE 用它把工具输出和最终回复即时推给前端。 */
    public interface Listener {
        void onTool(String name, String output);
        void onReply(String text);
    }

    /** 单轮对话结果。 */
    public static final class Turn {
        /** 最终展示文本（已折叠工具块）。 */
        public String text = "";
        /** 实际发生的工具调用记录：{工具名, 输出}。 */
        public final List<String[]> toolCalls = new ArrayList<String[]>();
        /** 错误信息（null 表示成功）。 */
        public String error;
        /** 是否成功。 */
        public boolean ok;
    }

    private AiService() {
    }

    /**
     * 造 system 提示词。
     *
     * @param input    当前目标文件（jar/apk），可为 null
     * @param full     是否完全权限
     */
    public static String system(File input, boolean full) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是反编译工具「").append(Config.APP_NAME).append("」内嵌的 AI 助手。")
          .append("用简体中文回答，简洁专业，重点突出。");
        if (input != null) {
            sb.append("\n当前目标文件: ").append(input.getAbsolutePath());
        }
        sb.append("\n权限档: ").append(full
                        ? "完全权限（可执行全量反编译/导出工程/打补丁，执行前会向用户确认）"
                        : "仅本工具只读（写操作不可用）");
        sb.append("\n\n").append(AiBridge.catalog(full));
        sb.append("\n规则：\n")
          .append("- 需要分析数据时优先用工具获取真实结果，不要凭空编造类名/方法名。\n")
          .append("- 一次回复最多 2 个工具调用；拿到 TOOL_RESULT 后再决定下一步。\n")
          .append("- 工具结果已经过截断，尾部 [xx ms] 是耗时。\n");
        return sb.toString();
    }

    /**
     * 跑一轮完整对话（含工具调用循环）。
     *
     * @param input    当前目标文件，可为 null
     * @param history  历史消息表 {role, content}，可为 null
     * @param message  本轮用户输入
     * @param full     权限档
     * @param maxRounds 工具循环上限（最多几轮模型请求）
     */
    public static Turn run(File input, List<String[]> history, String message,
                           boolean full, int maxRounds) {
        return run(input, history, message, full, maxRounds, null, null);
    }

    /**
     * 带取消标志的入口。cancelFlag[0] 被置 true 时，当前 LLM 请求读循环会退出，
     * 后续轮次也不再执行——「停止生成」真正能停下来，而不是只关前端界面。
     */
    public static Turn run(File input, List<String[]> history, String message,
                           boolean full, int maxRounds, boolean[] cancelFlag) {
        return run(input, history, message, full, maxRounds, cancelFlag, null);
    }

    public static Turn run(File input, List<String[]> history, String message,
                           boolean full, int maxRounds, boolean[] cancelFlag,
                           Listener listener) {
        Turn turn = new Turn();
        Config cfg = Config.get();

        LlmClient.Req req = new LlmClient.Req();
        req.baseUrl = cfg.aiBaseUrl;
        req.apiKey = cfg.aiApiKey;
        req.model = cfg.aiModel;
        req.proto = cfg.aiProto;
        req.system = system(input, full);

        List<String[]> msgs = trimHistory(history);
        msgs.add(new String[]{"user", message == null ? "" : message});
        req.messages = msgs;

        int rounds = maxRounds <= 0 ? 1 : maxRounds;
        String reply = "";
        for (int i = 0; i < rounds; i++) {
            if (cancelled(cancelFlag)) return cancelledTurn(turn, reply);
            LlmClient.Result res = LlmClient.chat(req, cancelFlag);
            if (cancelled(cancelFlag)) return cancelledTurn(turn, reply);
            if (!res.ok) {
                turn.ok = false;
                turn.error = res.error;
                turn.text = i == 0 ? "" : reply;
                return turn;
            }
            reply = res.text == null ? "" : res.text;

            List<Map<String, Object>> calls = parseToolCalls(reply);
            if (calls.isEmpty()) {
                turn.ok = true;
                turn.text = collapse(reply);
                notifyReply(listener, turn.text);
                return turn;
            }

            // 执行工具，把结果回喂。listener 存在时边执行边推 SSE，用户不用等整轮跑完。
            StringBuilder feed = new StringBuilder();
            for (Map<String, Object> call : calls) {
                if (cancelled(cancelFlag)) return cancelledTurn(turn, reply);
                String name = str(call.get("name"));
                if (name.isEmpty()) continue;
                Object a = call.get("args");
                @SuppressWarnings("unchecked")
                Map<String, Object> args = (a instanceof Map) ? (Map<String, Object>) a : new java.util.HashMap<String, Object>();
                String out = AiBridge.exec(input, name, args, full);
                turn.toolCalls.add(new String[]{name, out});
                feed.append("TOOL_RESULT ").append(name).append(":\n").append(out).append('\n');
                if (listener != null) listener.onTool(name, out);
            }
            if (feed.length() == 0) {
                turn.ok = true;
                turn.text = collapse(reply);
                notifyReply(listener, turn.text);
                return turn;
            }
            req.messages = new ArrayList<String[]>(msgs);
            req.messages.add(new String[]{"assistant", reply});
            req.messages.add(new String[]{"user", feed.toString()});
            msgs = req.messages;
        }
        turn.ok = true;
        turn.text = collapse(reply);
        notifyReply(listener, turn.text);
        return turn;
    }

    private static boolean cancelled(boolean[] flag) {
        return flag != null && flag.length > 0 && flag[0];
    }

    private static Turn cancelledTurn(Turn turn, String reply) {
        turn.ok = false;
        turn.error = "已取消";
        turn.text = collapse(reply);
        return turn;
    }

    private static void notifyReply(Listener listener, String text) {
        if (listener != null) listener.onReply(text);
    }

    /**
     * 按 aiCtxLimit 裁剪历史：保留最近消息，超限部分用一条 user 提示替代，
     * 避免长聊后请求体无限膨胀拖慢接口甚至被服务端 413 拒绝。
     */
    public static List<String[]> trimHistory(List<String[]> history) {
        List<String[]> out = new ArrayList<String[]>();
        if (history == null || history.isEmpty()) return out;
        int budget = Config.get().aiCtxLimit;
        if (budget < 2000) budget = 350000;

        long total = 0;
        for (String[] h : history) {
            if (h != null && h.length >= 2) total += h[1] == null ? 0 : h[1].length();
        }
        if (total <= budget) {
            for (String[] h : history) {
                if (h != null && h.length >= 2) out.add(new String[]{h[0], h[1]});
            }
            return out;
        }

        long keepBudget = budget * 3L / 4L;
        long kept = 0;
        int skip = 0;
        long skipChars = 0;
        for (int i = history.size() - 1; i >= 0; i--) {
            String[] h = history.get(i);
            if (h == null || h.length < 2) continue;
            int len = h[1] == null ? 0 : h[1].length();
            if (!out.isEmpty() && kept + len > keepBudget) {
                skip = i + 1;
                break;
            }
            out.add(0, new String[]{h[0], h[1]});
            kept += len;
        }
        if (skip > 0) {
            skipChars = total - kept;
            out.add(0, new String[]{"user",
                    "[上下文已自动压缩：省略较早的 " + skip + " 条消息 / "
                            + skipChars + " 字符，以下为最近对话]"});
        }
        return out;
    }

    /** 解析回复里的工具调用块。 */
    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> parseToolCalls(String reply) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        if (reply == null) return out;
        Matcher m = TOOL_CALL.matcher(reply);
        while (m.find() && out.size() < 2) {
            String body = m.group(1);
            if (body == null) continue;
            try {
                Object o = MiniJson.parse(body);
                if (o instanceof Map) {
                    Map<String, Object> map = (Map<String, Object>) o;
                    if (map.get("name") != null) out.add(map);
                }
            } catch (Exception ignored) {
                // 工具块不是合法 JSON → 视为普通文本
            }
        }
        return out;
    }

    /** 把回复里的工具块折叠掉（只留人话）。 */
    public static String collapse(String reply) {
        if (reply == null) return "";
        return TOOL_CALL.matcher(reply).replaceAll(" ").replaceAll("\\n{3,}", "\n\n").trim();
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }
}
