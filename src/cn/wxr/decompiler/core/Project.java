package cn.wxr.decompiler.core;

import cn.wxr.decompiler.engine.Engine;
import cn.wxr.decompiler.engine.EngineLog;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 一次打开的输入（class/归档/文件夹）：解包缓存 + 反编译镜像 + 搜索 */
public class Project {
    public interface Progress {
        /** 返回 false 表示中止 */
        boolean on(String note, int done, int total);
    }

    public final File input;
    public final File workDir;
    public final File unpackedDir;
    public final File decompiledDir;
    public final File flatDir;
    /** 普通文件（非归档/class/dex）直接引用原文件，不复制进缓存，避免大文件卡顿 */
    public final boolean singleFile;
    public final List<String> warnings = new ArrayList<String>();
    public volatile Engine engine;

    private final List<String> relFiles = new ArrayList<String>();
    private volatile boolean fullDone;
    private volatile boolean fullRunning;

    public static Project open(File input, Engine engine) throws IOException {
        return open(input, engine, null, null);
    }

    /** 带进度与取消的打开（解包阶段回调 prog，cancel 置 true 中止） */
    public static Project open(File input, Engine engine, Progress prog,
                               java.util.concurrent.atomic.AtomicBoolean cancel) throws IOException {
        return new Project(input.getAbsoluteFile(), engine, prog, cancel);
    }

    private Project(File absInput, Engine engine, Progress prog,
                    java.util.concurrent.atomic.AtomicBoolean cancel) throws IOException {
        this.input = absInput;
        this.engine = engine;
        String key = IoUtil.hashOf(absInput);
        workDir = new File(Config.get().workRoot, key);
        decompiledDir = new File(workDir, "decompiled");
        flatDir = new File(workDir, "flat");
        if (prog != null) prog.on("定位工作目录…", 0, 1);
        if (engine != null) checkEngineCache();
        if (!absInput.isDirectory() && isPlainFile(absInput)) {
            // 普通文件（文本/图片/视频等）：直接引用原文件，不复制进缓存
            singleFile = true;
            unpackedDir = absInput.getParentFile();
            relFiles.add(absInput.getName());
            return;
        }
        singleFile = false;
        File u;
        if (absInput.isDirectory()) {
            u = absInput;
        } else {
            u = new File(workDir, "unpacked");
            if (!u.isDirectory()) {
                File tmp = new File(workDir, "unpacking");
                IoUtil.deleteDir(tmp);
                if (!tmp.mkdirs()) throw new IOException("无法创建临时目录: " + tmp);
                try {
                    ArchiveOpener.open(absInput, tmp, prog, cancel);
                    warnings.addAll(ArchiveOpener.takeWarnings());
                    if (!tmp.renameTo(u)) u = tmp;
                } catch (IOException e) {
                    IoUtil.deleteDir(tmp);
                    throw e;
                }
            }
        }
        unpackedDir = u;
        if (prog != null) prog.on("扫描文件树…", 0, 1);
        scan();
    }

    private static final String ENGINE_TAG = "engine.txt";
    private static final String EDITED_TAG = "edited-files.txt";

    /** 记录手工编辑过的反编译源码，全量重编译后写回，避免覆盖保存内容 */
    public synchronized void markEdited(String javaRel) {
        if (javaRel == null || javaRel.isEmpty()) return;
        try {
            java.util.LinkedHashSet<String> set = readEditedSet();
            if (set.add(javaRel))
                java.nio.file.Files.write(new File(workDir, EDITED_TAG).toPath(), set,
                        StandardCharsets.UTF_8);
        } catch (IOException ignored) {
        }
    }

    private java.util.LinkedHashSet<String> readEditedSet() throws IOException {
        java.util.LinkedHashSet<String> set = new java.util.LinkedHashSet<String>();
        File tag = new File(workDir, EDITED_TAG);
        if (tag.isFile())
            set.addAll(java.nio.file.Files.readAllLines(tag.toPath(), StandardCharsets.UTF_8));
        return set;
    }

    private Map<String, byte[]> snapshotEdited() {
        Map<String, byte[]> keep = new HashMap<String, byte[]>();
        try {
            for (String rel : readEditedSet()) {
                File f = javaFile(rel);
                if (f.isFile() && f.length() <= 64L * 1024 * 1024)
                    keep.put(rel, java.nio.file.Files.readAllBytes(f.toPath()));
            }
        } catch (Exception ignored) {
        }
        return keep;
    }

    private void restoreEdited(Map<String, byte[]> keep) {
        for (Map.Entry<String, byte[]> en : keep.entrySet()) {
            try {
                File f = javaFile(en.getKey());
                File parent = f.getParentFile();
                if (parent != null) parent.mkdirs();
                java.nio.file.Files.write(f.toPath(), en.getValue());
            } catch (IOException ignored) {
            }
        }
    }

    /** 同一输入的缓存若来自其他引擎，丢弃旧反编译产物，避免串引擎 */
    private void checkEngineCache() {
        File tag = new File(workDir, ENGINE_TAG);
        String cur = engine == null ? "" : engine.name();
        String old = null;
        if (tag.isFile()) {
            try {
                old = new String(java.nio.file.Files.readAllBytes(tag.toPath()),
                        StandardCharsets.UTF_8).trim();
            } catch (IOException ignored) {
            }
        }
        if (old != null && !old.isEmpty() && !old.equals(cur)) {
            IoUtil.deleteDir(decompiledDir);
            IoUtil.deleteDir(flatDir);
        }
        writeEngineTag(cur);
    }

    private void writeEngineTag(String tag) {
        try {
            if (!workDir.isDirectory()) workDir.mkdirs();
            java.nio.file.Files.write(new File(workDir, ENGINE_TAG).toPath(),
                    tag.getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
        }
    }

    /** 切换引擎：清空当前引擎的反编译缓存（历史快照保留） */
    public synchronized void useEngine(Engine e) {
        if (e == engine) return;
        engine = e;
        IoUtil.deleteDir(decompiledDir);
        IoUtil.deleteDir(flatDir);
        fullDone = false;
        writeEngineTag(e == null ? "" : e.name());
    }

    /** 归档/dex/class/gz/tar 需要解包处理；其余（文本/图片/Office 等）直接引用原文件 */
    private static boolean isPlainFile(File f) {
        String n = f.getName().toLowerCase(java.util.Locale.ROOT);
        if (n.endsWith(".class")) return false;
        FormatDetect.Info i = FormatDetect.detect(f);
        if (i.archive || i.dexLike) return false;
        if (i.kind == FormatDetect.Kind.GZIP || i.kind == FormatDetect.Kind.TAR) return false;
        return true;
    }

    private void scan() {
        relFiles.clear();
        scanRec(unpackedDir, "");
        Collections.sort(relFiles, String.CASE_INSENSITIVE_ORDER);
        if (relFiles.size() > 100000)
            relFiles.subList(100000, relFiles.size()).clear();
    }

    private void scanRec(File dir, String prefix) {
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (relFiles.size() >= 100000) return;
            String rel = prefix.isEmpty() ? f.getName() : prefix + "/" + f.getName();
            if (f.isDirectory()) scanRec(f, rel);
            else relFiles.add(rel);
        }
    }

    public List<String> relFiles() {
        return relFiles;
    }

    /** 新建文件后把相对路径并入列表（不解包/不重扫，保持原顺序规则） */
    public void addRel(String rel) {
        if (rel == null || rel.isEmpty() || relFiles.contains(rel)) return;
        relFiles.add(rel);
        Collections.sort(relFiles, String.CASE_INSENSITIVE_ORDER);
    }

    public int classCount() {
        int n = 0;
        for (String s : relFiles)
            if (s.endsWith(".class")) n++;
        return n;
    }

    public List<String> classRels() {
        List<String> r = new ArrayList<String>();
        for (String s : relFiles)
            if (s.endsWith(".class")) r.add(s);
        return r;
    }

    public File fileInUnpacked(String rel) {
        return new File(unpackedDir, rel);
    }

    public File javaFile(String javaRel) {
        return new File(decompiledDir, javaRel);
    }

    /** 内部类映射到外部类路径：a/b/Foo$1.class → a/b/Foo.class */
    public static String outerRel(String rel) {
        if (!rel.endsWith(".class")) return rel;
        String base = rel.substring(0, rel.length() - 6);
        int slash = base.lastIndexOf('/');
        String dirPart = slash < 0 ? "" : base.substring(0, slash);
        String filePart = slash < 0 ? base : base.substring(slash + 1);
        int dollar = filePart.indexOf('$');
        if (dollar > 0) filePart = filePart.substring(0, dollar);
        String ob = dirPart.isEmpty() ? filePart : dirPart + "/" + filePart;
        return ob + ".class";
    }

    public File javaFileFor(String relClass) {
        String rp = relClass.substring(0, relClass.length() - 6) + ".java";
        return new File(decompiledDir, rp);
    }

    /** 保证单个类已反编译；成功返回 .java，失败返回 null 并在 msg 里给出原因 */
    public File ensureDecompiled(String relClass, StringBuilder msg) {
        String rel = outerRel(relClass);
        File out = javaFileFor(rel);
        if (out.isFile()) return out;
        Engine e = engine;
        if (e == null || !e.available()) {
            msg.append(e == null ? "未选择引擎" : e.unavailableReason());
            return null;
        }
        synchronized (this) {
            if (out.isFile()) return out;
            List<File> group = collectGroup(rel);
            if (group.isEmpty()) {
                msg.append("找不到 class 文件: ").append(rel);
                return null;
            }
            try {
                File flatOut = new File(flatDir, "s" + Integer.toHexString(Math.abs(rel.hashCode())));
                IoUtil.deleteDir(flatOut);
                List<File> produced = e.decompileFiles(group, flatOut, null);
                String simple = rel.substring(rel.lastIndexOf('/') + 1);
                String want = simple.substring(0, simple.length() - 6) + ".java";
                File found = null;
                for (File f : produced)
                    if (f.getName().equals(want)) {
                        found = f;
                        break;
                    }
                if (found == null) {
                    IoUtil.deleteDir(flatOut);
                    msg.append("引擎未产出 ").append(want).append("（该类可能无法反编译）");
                    return null;
                }
                File parent = out.getParentFile();
                if (parent != null) parent.mkdirs();
                IoUtil.copyFile(found, out);
                IoUtil.deleteDir(flatOut);
                return out;
            } catch (Exception ex) {
                msg.append("反编译失败: ").append(ex.getMessage());
                return null;
            }
        }
    }

    private List<File> collectGroup(String outerRel) {
        List<File> group = new ArrayList<File>();
        File cls = new File(unpackedDir, outerRel);
        if (!cls.isFile()) return group;
        group.add(cls);
        String base = outerRel.substring(0, outerRel.length() - 6);
        String simple = base.substring(base.lastIndexOf('/') + 1);
        File dir = cls.getParentFile();
        File[] fs = dir.listFiles();
        if (fs != null && !simple.isEmpty()) {
            String prefix = simple + "$";
            for (File f : fs) {
                String n = f.getName();
                if (n.startsWith(prefix) && n.endsWith(".class") && group.size() < 500) group.add(f);
            }
        }
        return group;
    }

    /** 全量反编译（幂等；引擎不可用/被取消抛异常） */
    public synchronized void ensureFullDecompiled(EngineLog log) throws Exception {
        if (singleFile) {
            fullDone = true;
            return;
        }
        while (fullRunning) {
            try {
                wait();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new Exception("已取消");
            }
            if (fullDone) return;
        }
        if (fullDone) return;
        Engine e = engine;
        if (e == null || !e.available())
            throw new Exception(e == null ? "未选择引擎" : e.unavailableReason());
        fullRunning = true;
        try {
            // 全量反编译前清空旧产物：不同引擎/不同落盘方式会留下两套路径的重复 .java，
            // 反复全量后文件数翻倍（手工编辑文件先快照、后写回）
            Map<String, byte[]> edited = snapshotEdited();
            IoUtil.deleteDir(decompiledDir);
            if (!decompiledDir.isDirectory() && !decompiledDir.mkdirs())
                throw new IOException("无法创建目录 " + decompiledDir);
            e.decompileDir(unpackedDir, decompiledDir, log);
            reconcile();
            restoreEdited(edited); // 手工编辑保存的源码不被全量反编译覆盖
            fullDone = true;
        } finally {
            fullRunning = false;
            notifyAll();
        }
    }

    public boolean fullDone() {
        return fullDone;
    }

    public boolean isBusy() {
        return fullRunning;
    }

    /** CFR 目录模式按字节码包名落盘，可能和解包路径不一致：把产物归位到期望路径 */
    private void reconcile() {
        try {
            List<File> all = new ArrayList<File>();
            collectJava(decompiledDir, all);
            Map<String, List<File>> byName = new HashMap<String, List<File>>();
            for (File f : all) {
                List<File> l = byName.get(f.getName());
                if (l == null) {
                    l = new ArrayList<File>();
                    byName.put(f.getName(), l);
                }
                l.add(f);
            }
            Set<String> expected = new HashSet<String>();
            for (String rel : classRels())
                expected.add(javaFileFor(outerRel(rel)).getAbsolutePath().toLowerCase());
            for (String rel : classRels()) {
                File wantRel = javaFileFor(outerRel(rel));
                if (wantRel.isFile()) continue;
                String simple = rel.substring(rel.lastIndexOf('/') + 1);
                String n = simple.substring(0, simple.length() - 6) + ".java";
                List<File> cand = byName.get(n);
                if (cand != null && cand.size() == 1) {
                    File c = cand.get(0);
                    if (expected.contains(c.getAbsolutePath().toLowerCase())) continue;
                    File parent = wantRel.getParentFile();
                    if (parent != null) parent.mkdirs();
                    c.renameTo(wantRel);
                }
            }
        } catch (Exception ignored) {
        }
    }

    /** 全文搜索（先保证全量反编译完成） */
    public List<SearchHit> search(String keyword, boolean ignoreCase, EngineLog log, Progress prog) throws Exception {
        return search(keyword, ignoreCase, false, 0, log, prog);
    }

    /** 全文搜索增强版：regex 正则；typeFilter 0 全部 1 类声明 2 方法 3 字段 4 字符串 5 注释 */
    public List<SearchHit> search(String keyword, boolean ignoreCase, boolean regex, int typeFilter,
                                  EngineLog log, Progress prog) throws Exception {
        return search(keyword, ignoreCase, regex, typeFilter, false, false, log, prog);
    }

    /** 模糊搜索：fuzzy 关键字子序列；fuzzyName 先按文件名子序列过滤 */
    public List<SearchHit> search(String keyword, boolean ignoreCase, boolean regex, int typeFilter,
                                  boolean fuzzy, boolean fuzzyName, EngineLog log, Progress prog) throws Exception {
        if (!fullDone) {
            if (log != null) log.info("首次搜索：正在全量反编译（可能耗时较长）…");
            ensureFullDecompiled(log);
        }
        List<SearchHit> hits = new ArrayList<SearchHit>();
        if (keyword == null || keyword.isEmpty()) return hits;
        Pattern pat = null;
        if (regex) {
            try {
                pat = Pattern.compile(keyword, ignoreCase ? Pattern.CASE_INSENSITIVE : 0);
            } catch (Exception e) {
                throw new Exception("正则表达式无效: " + e.getMessage());
            }
        }
        String needle = ignoreCase ? keyword.toLowerCase() : keyword;
        List<File> javas = new ArrayList<File>();
        collectJava(decompiledDir, javas);
        int total = javas.size();
        String tag = typeLabel(typeFilter);
        for (int i = 0; i < total; i++) {
            if (prog != null && i % 20 == 0) {
                if (!prog.on("扫描 " + javas.get(i).getName(), i, total)) break;
            }
            File f = javas.get(i);
            String rel = relUnder(decompiledDir, f);
            if (fuzzyName && !EditTool.fuzzyContains(rel.toLowerCase(), needle)) continue;
            BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8));
            try {
                String l;
                int ln = 0;
                while ((l = r.readLine()) != null) {
                    ln++;
                    boolean match;
                    if (pat != null) {
                        match = pat.matcher(l).find();
                    } else {
                        String hay = ignoreCase ? l.toLowerCase() : l;
                        match = fuzzy ? EditTool.fuzzyContains(hay, needle) : hay.contains(needle);
                    }
                    if (!match) continue;
                    if (typeFilter != 0 && !typeMatches(l, typeFilter)) continue;
                    hits.add(new SearchHit(rel, ln, trim(l, 240), tag));
                    if (hits.size() >= 2000) return hits;
                }
            } finally {
                r.close();
            }
        }
        return hits;
    }

    /** 查找引用：kind 0 自动（类/方法/字段混排） 1 类名。结果带「声明/引用」标签 */
    public List<SearchHit> findReferences(String word, int kind, EngineLog log, Progress prog) throws Exception {
        List<SearchHit> hits = new ArrayList<SearchHit>();
        if (word == null || (word = word.trim()).isEmpty()) return hits;
        if (!fullDone) {
            if (log != null) log.info("首次查找：正在全量反编译（可能耗时较长）…");
            ensureFullDecompiled(log);
        }
        Pattern pat = Pattern.compile("\\b" + Pattern.quote(word) + "\\b");
        List<File> javas = new ArrayList<File>();
        collectJava(decompiledDir, javas);
        int total = javas.size();
        for (int i = 0; i < total; i++) {
            if (prog != null && i % 20 == 0) {
                if (!prog.on("扫描 " + javas.get(i).getName(), i, total)) break;
            }
            File f = javas.get(i);
            String rel = relUnder(decompiledDir, f);
            BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8));
            try {
                String l;
                int ln = 0;
                while ((l = r.readLine()) != null) {
                    ln++;
                    if (!pat.matcher(l).find()) continue;
                    String tag = occurrenceTag(l, word, kind);
                    hits.add(new SearchHit(rel, ln, trim(l, 240), tag));
                    if (hits.size() >= 3000) return hits;
                }
            } finally {
                r.close();
            }
        }
        return hits;
    }

    private static String occurrenceTag(String line, String word, int kind) {
        String t = line.trim();
        if (kind == 1 && t.matches(".*\\b(class|interface|enum|record|@interface)\\s+"
                + Pattern.quote(word) + "\\b.*")) return "类声明";
        if (kind != 1 && looksLikeMethodDecl(t, word)) return "声明";
        if (kind == 1 && looksLikeMethodDecl(t, word)) return "声明";
        return "引用";
    }

    /** 方法/构造器声明启发式：含 word( 且以 { 或 ; 结尾，行首不是 new/return/控制语句 */
    private static boolean looksLikeMethodDecl(String t, String w) {
        if (!t.contains(w + "(")) return false;
        boolean end = t.endsWith("{") || t.endsWith(";")
                || t.contains(") throws ") || t.contains(") {");
        if (!end) return false;
        String low = t.toLowerCase();
        String[] ctrl = {"new ", "return ", "if ", "if(", "for ", "for(", "while ", "while(",
                "switch ", "catch ", "throw ", "else ", "do ", "assert "};
        for (String c : ctrl)
            if (low.startsWith(c)) return false;
        int i = t.indexOf(w + "(");
        if (i <= 0) return false;
        char prev = t.charAt(i - 1);
        if (prev == '.' || prev == '$') return false; // 调用/内部类引用，不是声明
        if (t.startsWith("@")) {
            int sp = t.indexOf(' ');
            if (sp < 0) return false;
        }
        return true;
    }

    private static boolean typeMatches(String line, int type) {
        switch (type) {
            case 1:
                return line.matches(".*\\b(class|interface|enum|record|@interface)\\s+\\w+.*");
            case 2:
                return line.matches(".*\\b\\w+\\s*\\(.*");
            case 3:
                return line.matches("^\\s*(public|private|protected|static|final|volatile|transient|\\s)*"
                        + "[\\w<>\\[\\].]+\\s+\\w+\\s*(=|;).*");
            case 4:
                return line.indexOf('"') >= 0 || line.indexOf('\'') >= 0;
            case 5:
                String t = line.trim();
                return t.startsWith("//") || t.startsWith("*") || t.startsWith("/*") || line.contains("//");
            default:
                return true;
        }
    }

    private static String typeLabel(int type) {
        switch (type) {
            case 1: return "类";
            case 2: return "方法";
            case 3: return "字段";
            case 4: return "字符串";
            case 5: return "注释";
            default: return null;
        }
    }

    private static String trim(String s, int max) {
        s = s.trim();
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }

    private static void collectJava(File dir, List<File> out) {
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isDirectory()) collectJava(f, out);
            else if (f.getName().endsWith(".java")) out.add(f);
        }
    }

    private static String relUnder(File root, File f) {
        String a = root.getAbsolutePath();
        String b = f.getAbsolutePath();
        if (b.startsWith(a) && b.length() > a.length())
            return b.substring(a.length() + 1).replace('\\', '/');
        return f.getName();
    }
}
