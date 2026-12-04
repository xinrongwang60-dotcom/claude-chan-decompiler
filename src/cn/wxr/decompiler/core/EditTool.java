/**
 * EditTool —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 全局/单文件查找替换 + hg 风格改动记录（快照 + manifest + diff + 还原） */
public final class EditTool {
    private EditTool() {
    }

    public static final class Change {
        public final String rel;
        public final int count;

        Change(String rel, int count) {
            this.rel = rel;
            this.count = count;
        }
    }

    public static final class Preview {
        public final List<Change> changes;
        public final int total;
        public final List<String> samples;

        Preview(List<Change> changes, int total, List<String> samples) {
            this.changes = changes;
            this.total = total;
            this.samples = samples;
        }
    }

    /** 模糊匹配：关键字按顺序出现即可（子序列），忽略大小写 */
    public static boolean fuzzyContains(String hay, String needle) {
        if (needle == null || needle.isEmpty()) return true;
        int i = 0;
        for (int j = 0; j < hay.length() && i < needle.length(); j++)
            if (hay.charAt(j) == needle.charAt(i)) i++;
        return i == needle.length();
    }

    public static Preview preview(File root, String find, String repl, boolean regex, boolean ignoreCase,
                                  String onlyRel, Project.Progress prog) throws Exception {
        List<File> files = collect(root, onlyRel);
        Pattern pat = regex ? Pattern.compile(find, ignoreCase ? Pattern.CASE_INSENSITIVE : 0) : null;
        List<Change> changes = new ArrayList<Change>();
        List<String> samples = new ArrayList<String>();
        int total = 0;
        for (int fi = 0; fi < files.size(); fi++) {
            File f = files.get(fi);
            if (prog != null && fi % 20 == 0 && !prog.on("预览 " + f.getName(), fi, files.size())) break;
            String text = read(f);
            String[] lines = text.split("\n", -1);
            int count = 0;
            for (int li = 0; li < lines.length; li++) {
                String line = lines[li];
                boolean hit = pat != null ? pat.matcher(line).find()
                        : ignoreCase ? line.toLowerCase().contains(find.toLowerCase()) : line.contains(find);
                if (!hit) continue;
                count++;
                total++;
                if (samples.size() < 300) {
                    String now = replaceLine(line, find, repl, pat, ignoreCase);
                    samples.add(rel(root, f) + ":" + (li + 1) + "\n  - " + trim(line) + "\n  + " + trim(now));
                }
            }
            if (count > 0) changes.add(new Change(rel(root, f), count));
        }
        return new Preview(changes, total, samples);
    }

    /** 执行替换；每个被改文件先快照，返回历史目录 id */
    public static String apply(File root, File historyRoot, String find, String repl, boolean regex,
                               boolean ignoreCase, String onlyRel, Project.Progress prog) throws Exception {
        String id = new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date());
        File opDir = new File(historyRoot, id);
        File filesDir = new File(opDir, "files");
        if (!filesDir.isDirectory() && !filesDir.mkdirs()) throw new IOException("无法创建历史目录 " + filesDir);
        Pattern pat = regex ? Pattern.compile(find, ignoreCase ? Pattern.CASE_INSENSITIVE : 0) : null;
        List<File> files = collect(root, onlyRel);
        StringBuilder manifest = new StringBuilder();
        manifest.append("time=").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date())).append('\n');
        manifest.append("find=").append(find).append('\n');
        manifest.append("replace=").append(repl).append('\n');
        manifest.append("scope=").append(onlyRel == null || onlyRel.isEmpty() ? "all" : onlyRel).append('\n');
        StringBuilder diff = new StringBuilder();
        int changedFiles = 0, changedHits = 0;
        for (int fi = 0; fi < files.size(); fi++) {
            File f = files.get(fi);
            if (prog != null && fi % 20 == 0 && !prog.on("替换 " + f.getName(), fi, files.size())) break;
            String oldText = read(f);
            String newText = replaceText(oldText, find, repl, pat, ignoreCase);
            if (newText.equals(oldText)) continue;
            String rel = rel(root, f);
            File snap = new File(filesDir, rel);
            File parent = snap.getParentFile();
            if (parent != null) parent.mkdirs();
            IoUtil.copyFile(f, snap);
            int hits = countMatches(oldText, find, pat, ignoreCase);
            manifest.append(rel).append('\t').append(hits).append('\n');
            appendDiff(diff, rel, oldText, newText);
            write(f, newText);
            changedFiles++;
            changedHits += hits;
        }
        manifest.append("summary=").append(changedFiles).append(" files / ").append(changedHits).append(" hits\n");
        write(new File(opDir, "manifest.txt"), manifest.toString());
        write(new File(opDir, "changes.diff"), diff.toString());
        return changedFiles == 0 ? null : id;
    }

    public static final class Entry {
        public final String id;
        public final String time;
        public final String find;
        public final String replace;
        public final String scope;
        public final int files;

        Entry(String id, String time, String find, String replace, String scope, int files) {
            this.id = id;
            this.time = time;
            this.find = find;
            this.replace = replace;
            this.scope = scope;
            this.files = files;
        }

        public String toString() {
            return time + "  [" + files + " 文件]  " + find + " → " + replace;
        }
    }

    public static List<Entry> history(File historyRoot) {
        List<Entry> out = new ArrayList<Entry>();
        File[] dirs = historyRoot.listFiles();
        if (dirs == null) return out;
        for (File d : dirs) {
            if (!d.isDirectory()) continue;
            File mf = new File(d, "manifest.txt");
            if (!mf.isFile()) continue;
            String time = d.getName(), find = "", repl = "", scope = "";
            int files = 0;
            try {
                BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(mf), StandardCharsets.UTF_8));
                try {
                    String l;
                    while ((l = r.readLine()) != null) {
                        if (l.startsWith("time=")) time = l.substring(5);
                        else if (l.startsWith("find=")) find = l.substring(5);
                        else if (l.startsWith("replace=")) repl = l.substring(8);
                        else if (l.startsWith("scope=")) scope = l.substring(6);
                        else if (!l.startsWith("summary=")) files++;
                    }
                } finally {
                    r.close();
                }
            } catch (IOException ignored) {
            }
            out.add(new Entry(d.getName(), time, find, repl, scope, files));
        }
        Collections.sort(out, new Comparator<Entry>() {
            public int compare(Entry a, Entry b) {
                return b.id.compareTo(a.id);
            }
        });
        return out;
    }

    public static String diff(File historyRoot, String id) {
        File f = new File(new File(historyRoot, id), "changes.diff");
        if (!f.isFile()) return "（无 diff）";
        try {
            return read(f);
        } catch (Exception e) {
            return "读取失败: " + e.getMessage();
        }
    }

    /** 还原某个历史条目下的全部文件；返回还原数量 */
    public static int restore(File historyRoot, File root, String id) throws IOException {
        File filesDir = new File(new File(historyRoot, id), "files");
        int n = 0;
        n += restoreRec(filesDir, filesDir, root);
        return n;
    }

    private static int restoreRec(File base, File dir, File root) throws IOException {
        File[] fs = dir.listFiles();
        if (fs == null) return 0;
        int n = 0;
        for (File f : fs) {
            if (f.isDirectory()) {
                n += restoreRec(base, f, root);
            } else {
                String rel = f.getAbsolutePath().substring(base.getAbsolutePath().length() + 1).replace('\\', '/');
                File dst = new File(root, rel);
                if (!dst.getCanonicalPath().startsWith(root.getCanonicalPath())) continue;
                IoUtil.copyFile(f, dst);
                n++;
            }
        }
        return n;
    }

    // ---------- 内部 ----------

    private static List<File> collect(File root, String onlyRel) {
        List<File> out = new ArrayList<File>();
        if (onlyRel != null && !onlyRel.isEmpty()) {
            File f = new File(root, onlyRel);
            if (f.isFile()) out.add(f);
            return out;
        }
        collectRec(root, out);
        return out;
    }

    private static void collectRec(File dir, List<File> out) {
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isDirectory()) collectRec(f, out);
            else if (f.getName().endsWith(".java")) out.add(f);
        }
    }

    private static String replaceLine(String line, String find, String repl, Pattern pat, boolean ic) {
        if (pat != null) return pat.matcher(line).replaceAll(Matcher.quoteReplacement(repl));
        return ic ? Pattern.compile(Pattern.quote(find), Pattern.CASE_INSENSITIVE)
                .matcher(line).replaceAll(Matcher.quoteReplacement(repl))
                : line.replace(find, repl);
    }

    private static String replaceText(String text, String find, String repl, Pattern pat, boolean ic) {
        if (pat != null) return pat.matcher(text).replaceAll(Matcher.quoteReplacement(repl));
        if (ic) return Pattern.compile(Pattern.quote(find), Pattern.CASE_INSENSITIVE)
                .matcher(text).replaceAll(Matcher.quoteReplacement(repl));
        return text.replace(find, repl);
    }

    private static int countMatches(String text, String find, Pattern pat, boolean ic) {
        int n = 0;
        if (pat != null) {
            Matcher m = pat.matcher(text);
            while (m.find()) n++;
        } else if (ic) {
            Matcher m = Pattern.compile(Pattern.quote(find), Pattern.CASE_INSENSITIVE).matcher(text);
            while (m.find()) n++;
        } else {
            int i = 0;
            while ((i = text.indexOf(find, i)) >= 0) {
                n++;
                i += find.length();
            }
        }
        return n;
    }

    private static void appendDiff(StringBuilder sb, String rel, String oldText, String newText) {
        if (sb.length() > 2_000_000) return;
        String[] a = oldText.split("\n", -1);
        String[] b = newText.split("\n", -1);
        sb.append("--- ").append(rel).append('\n').append("+++ ").append(rel).append('\n');
        int max = Math.max(a.length, b.length), shown = 0;
        for (int i = 0; i < max && shown < 300; i++) {
            String x = i < a.length ? a[i] : "";
            String y = i < b.length ? b[i] : "";
            if (x.equals(y)) continue;
            sb.append("@@ 行 ").append(i + 1).append(" @@\n-").append(x).append("\n+").append(y).append('\n');
            shown++;
        }
    }

    private static String read(File f) throws IOException {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    private static void write(File f, String s) throws IOException {
        File parent = f.getParentFile();
        if (parent != null) parent.mkdirs();
        Writer w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8);
        try {
            w.write(s);
        } finally {
            w.close();
        }
    }

    private static String rel(File root, File f) {
        String a = root.getAbsolutePath(), b = f.getAbsolutePath();
        if (b.startsWith(a) && b.length() > a.length())
            return b.substring(a.length() + 1).replace('\\', '/');
        return f.getName();
    }

    private static String trim(String s) {
        s = s.trim();
        return s.length() > 200 ? s.substring(0, 200) + "…" : s;
    }

    static List<String> list(File dir) {
        String[] a = dir.list();
        return a == null ? new ArrayList<String>() : Arrays.asList(a);
    }
}
