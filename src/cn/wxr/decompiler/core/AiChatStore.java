/**
 * AiChatStore —— AI 会话本地缓存
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * v3.2.0 AI 助手会话本地缓存（wxr）。
 *
 * - 目录：<workRoot>/chats/<id>.json，一个会话一个文件；
 *   JSON：{"id":"...","title":"...","messages":[{"role":"user|assistant","content":"..."}]}
 * - 会话 id = 创建时间 yyyyMMdd-HHmmss-SSS；标题默认取首条用户消息前 24 字。
 * - 零依赖：解析用 MiniJson，写出用手写转义（与 AiChatDialog.jsonEsc 同策略）。
 * 作者：wxr
 * 日期：2026-12-03
 */
public final class AiChatStore {
    private AiChatStore() {}

    /** 一个会话：独立上下文，重开软件可继续聊 */
    public static final class Session {
        public String id = "";
        public String title = "";
        public final List<String[]> messages = new ArrayList<String[]>(); // {role, content}
    }

    /** 会话目录：<workRoot>/chats */
    public static File root() {
        return new File(Config.get().workRoot, "chats");
    }

    /** 列出全部会话（id、标题），按 id 倒序（新的在前）；返回 String[]{id, title} */
    public static List<String[]> listSessions() {
        List<String[]> out = new ArrayList<String[]>();
        File[] fs = root().listFiles();
        if (fs == null) return out;
        for (File f : fs) {
            if (!f.getName().endsWith(".json")) continue;
            Session s = load(f);
            if (s == null) continue;
            out.add(new String[]{s.id, s.title.isEmpty() ? s.id : s.title});
        }
        Collections.sort(out, new Comparator<String[]>() {
            public int compare(String[] a, String[] b) {
                return b[0].compareTo(a[0]);
            }
        });
        return out;
    }

    /** 按 id 载入会话；文件缺失/损坏返回 null */
    public static Session load(String id) {
        if (id == null || id.isEmpty()) return null;
        File f = new File(root(), id + ".json");
        if (!f.isFile()) return null;
        return load(f);
    }

    /** 保存（新建或更新）；返回会话 id */
    public static String save(Session s) {
        if (s == null) return "";
        if (s.id == null || s.id.isEmpty()) s.id = newTs();
        File dir = root();
        if (!dir.isDirectory() && !dir.mkdirs()) return "";
        File f = new File(dir, s.id + ".json");
        BufferedWriter w = null;
        try {
            w = new BufferedWriter(new OutputStreamWriter(
                    new FileOutputStream(f), StandardCharsets.UTF_8));
            StringBuilder head = new StringBuilder();
            head.append("{\"id\":\"").append(esc(s.id)).append("\",\"title\":\"")
                .append(esc(s.title)).append("\",\"messages\":[");
            w.write(head.toString());
            boolean first = true;
            for (String[] m : s.messages) {
                StringBuilder mb = new StringBuilder();
                if (!first) mb.append(',');
                first = false;
                mb.append("{\"role\":\"").append(esc(m[0])).append("\",\"content\":\"")
                  .append(esc(m[1])).append("\"}");
                w.write(mb.toString());
            }
            w.write("]}");
            return s.id;
        } catch (Exception e) {
            return "";
        } finally {
            if (w != null) try { w.close(); } catch (Exception ignored) { /* 关闭失败无需处理 */ }
        }
    }

    /** 删除会话文件；返回是否删除成功 */
    public static boolean delete(String id) {
        if (id == null || id.isEmpty()) return false;
        return new File(root(), id + ".json").delete();
    }

    /** 新会话 id：时间戳毫秒级（与历史备份同款防撞名策略） */
    public static String newTs() {
        return new java.text.SimpleDateFormat("yyyyMMdd-HHmmss-SSS").format(new java.util.Date());
    }

    // ---------- 内部 ----------

    @SuppressWarnings("unchecked")
    private static Session load(File f) {
        StringBuilder sb = new StringBuilder();
        BufferedReader r = null;
        try {
            r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8));
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
        } catch (Exception e) {
            return null;
        } finally {
            if (r != null) try { r.close(); } catch (Exception ignored) { /* 关闭失败无需处理 */ }
        }
        try {
            Object o = MiniJson.parse(sb.toString());
            if (!(o instanceof Map)) return null;
            Map<String, Object> root = (Map<String, Object>) o;
            Session s = new Session();
            Object id = root.get("id");
            Object title = root.get("title");
            s.id = id == null ? "" : String.valueOf(id);
            s.title = title == null ? "" : String.valueOf(title);
            Object msgs = root.get("messages");
            if (msgs instanceof List) {
                for (Object m : (List<Object>) msgs) {
                    if (!(m instanceof Map)) continue;
                    Map<String, Object> mm = (Map<String, Object>) m;
                    Object role = mm.get("role"), content = mm.get("content");
                    if (role == null || content == null) continue;
                    s.messages.add(new String[]{String.valueOf(role), String.valueOf(content)});
                }
            }
            return s;
        } catch (Exception e) {
            return null;
        }
    }

    private static String esc(String s) {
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
                default:
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
            }
        }
        return b.toString();
    }
}
