/**
 * UserData —— 用户数据持久化
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 书签与搜索历史：跨会话保存在程序目录 userdata.json */
public final class UserData {
    public static final class Bookmark {
        public String input = "";
        public String rel = "";
        public String label = "";
        public String note = "";
        public int line;
        public long created;

        public String display() {
            String name = label == null || label.isEmpty() ? rel : label;
            String n = note == null || note.isEmpty() ? "" : "  — " + note;
            return name + "  (" + rel + ":" + line + ")" + n;
        }
    }

    public static final class SearchRec {
        public String query = "";
        public String flags = "";
        public long time;

        public String display() {
            return query + (flags == null || flags.isEmpty() ? "" : "   [" + flags + "]");
        }
    }

    private static final List<Bookmark> BOOKMARKS = new ArrayList<Bookmark>();
    private static final List<SearchRec> SEARCHES = new ArrayList<SearchRec>();
    private static final List<String> RECENTS = new ArrayList<String>();
    private static boolean loaded;

    private UserData() {
    }

    public static File file() {
        return new File(Config.get().appDir, "userdata.json");
    }

    public static synchronized void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        File f = file();
        if (!f.isFile()) return;
        try {
            StringBuilder sb = new StringBuilder();
            Reader r = new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8);
            try {
                char[] buf = new char[8192];
                int n;
                while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
            } finally {
                r.close();
            }
            Object rootObj = MiniJson.parse(sb.toString());
            if (!(rootObj instanceof Map)) return;
            Map<?, ?> root = (Map<?, ?>) rootObj;
            Object bs = root.get("bookmarks");
            if (bs instanceof List) {
                for (Object o : (List<?>) bs) {
                    if (!(o instanceof Map)) continue;
                    Map<?, ?> m = (Map<?, ?>) o;
                    Bookmark b = new Bookmark();
                    b.input = str(m.get("input"));
                    b.rel = str(m.get("rel"));
                    b.label = str(m.get("label"));
                    b.note = str(m.get("note"));
                    b.line = (int) num(m.get("line"));
                    b.created = num(m.get("created"));
                    if (!b.input.isEmpty() && !b.rel.isEmpty()) BOOKMARKS.add(b);
                }
            }
            Object ss = root.get("searches");
            if (ss instanceof List) {
                for (Object o : (List<?>) ss) {
                    if (!(o instanceof Map)) continue;
                    Map<?, ?> m = (Map<?, ?>) o;
                    SearchRec s = new SearchRec();
                    s.query = str(m.get("query"));
                    s.flags = str(m.get("flags"));
                    s.time = num(m.get("time"));
                    if (!s.query.isEmpty()) SEARCHES.add(s);
                }
            }
            Object rs = root.get("recents");
            if (rs instanceof List) {
                for (Object o : (List<?>) rs) {
                    String p = str(o);
                    if (!p.isEmpty()) RECENTS.add(p);
                }
            }
        } catch (Exception ignored) {
            // 文件损坏时从空数据开始，不阻塞启动
        }
    }

    private static String str(Object o) {
        return o instanceof String ? (String) o : "";
    }

    private static long num(Object o) {
        return o instanceof Number ? ((Number) o).longValue() : 0L;
    }

    public static synchronized List<Bookmark> bookmarks() {
        ensureLoaded();
        return new ArrayList<Bookmark>(BOOKMARKS);
    }

    public static synchronized List<Bookmark> bookmarksFor(String inputPath) {
        ensureLoaded();
        List<Bookmark> out = new ArrayList<Bookmark>();
        for (Bookmark b : BOOKMARKS) if (b.input.equals(inputPath)) out.add(b);
        return out;
    }

    public static synchronized void addBookmark(Bookmark b) {
        ensureLoaded();
        if (b == null || b.input.isEmpty() || b.rel.isEmpty()) return;
        for (Bookmark old : BOOKMARKS) {
            if (old.input.equals(b.input) && old.rel.equals(b.rel) && old.line == b.line) {
                old.label = b.label;
                old.note = b.note;
                save();
                return;
            }
        }
        if (b.created == 0) b.created = System.currentTimeMillis();
        BOOKMARKS.add(0, b);
        if (BOOKMARKS.size() > 500) BOOKMARKS.subList(500, BOOKMARKS.size()).clear();
        save();
    }

    public static synchronized boolean removeBookmark(Bookmark b) {
        ensureLoaded();
        boolean ok = BOOKMARKS.remove(b);
        if (ok) save();
        return ok;
    }

    public static synchronized void addSearch(String query, String flags) {
        ensureLoaded();
        if (query == null || query.trim().isEmpty()) return;
        query = query.trim();
        for (int i = 0; i < SEARCHES.size(); i++) {
            if (SEARCHES.get(i).query.equals(query)) {
                SEARCHES.remove(i);
                break;
            }
        }
        SearchRec s = new SearchRec();
        s.query = query;
        s.flags = flags == null ? "" : flags;
        s.time = System.currentTimeMillis();
        SEARCHES.add(0, s);
        if (SEARCHES.size() > 50) SEARCHES.subList(50, SEARCHES.size()).clear();
        save();
    }

    public static synchronized List<SearchRec> searches() {
        ensureLoaded();
        return new ArrayList<SearchRec>(SEARCHES);
    }

    /** 最近打开的输入路径（最新在前，≤10 条） */
    public static synchronized List<String> recents() {
        ensureLoaded();
        return new ArrayList<String>(RECENTS);
    }

    public static synchronized void addRecent(String path) {
        ensureLoaded();
        if (path == null || path.isEmpty()) return;
        for (int i = 0; i < RECENTS.size(); i++) {
            if (RECENTS.get(i).equals(path)) {
                RECENTS.remove(i);
                break;
            }
        }
        RECENTS.add(0, path);
        if (RECENTS.size() > 10) RECENTS.subList(10, RECENTS.size()).clear();
        save();
    }

    public static synchronized void clearRecents() {
        ensureLoaded();
        RECENTS.clear();
        save();
    }

    public static synchronized void save() {
        File f = file();
        File tmp = new File(f.getParentFile(), "userdata.json.tmp");
        try {
            StringBuilder sb = new StringBuilder();
            sb.append("{\n  \"bookmarks\": [");
            for (int i = 0; i < BOOKMARKS.size(); i++) {
                Bookmark b = BOOKMARKS.get(i);
                if (i > 0) sb.append(',');
                sb.append("\n    {\"input\":\"").append(esc(b.input)).append("\",\"rel\":\"")
                        .append(esc(b.rel)).append("\",\"label\":\"").append(esc(b.label))
                        .append("\",\"note\":\"").append(esc(b.note)).append("\",\"line\":")
                        .append(b.line).append(",\"created\":").append(b.created).append('}');
            }
            sb.append(BOOKMARKS.isEmpty() ? "],\n" : "\n  ],\n");
            sb.append("  \"searches\": [");
            for (int i = 0; i < SEARCHES.size(); i++) {
                SearchRec s = SEARCHES.get(i);
                if (i > 0) sb.append(',');
                sb.append("\n    {\"query\":\"").append(esc(s.query)).append("\",\"flags\":\"")
                        .append(esc(s.flags)).append("\",\"time\":").append(s.time).append('}');
            }
            sb.append(SEARCHES.isEmpty() ? "],\n" : "\n  ],\n");
            sb.append("  \"recents\": [");
            for (int i = 0; i < RECENTS.size(); i++) {
                if (i > 0) sb.append(',');
                sb.append("\n    \"").append(esc(RECENTS.get(i))).append('"');
            }
            sb.append(RECENTS.isEmpty() ? "]\n" : "\n  ]\n");
            sb.append("}\n");
            Writer w = new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8);
            try {
                w.write(sb.toString());
            } finally {
                w.close();
            }
            if (!tmp.renameTo(f)) {
                f.delete();
                if (!tmp.renameTo(f)) {
                    tmp.delete();
                }
            }
        } catch (IOException ignored) {
            tmp.delete();
        }
    }

    private static String esc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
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
