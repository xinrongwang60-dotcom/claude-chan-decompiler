/**
 * AiTools —— AI 可调用工具集定义
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * v3.0.0 AI 专用任务工具：按任务拆分的高层分析接口（MCP / CLI 双通道复用）。
 * 每个方法对应一类 AI 常见任务，输出为人类可读的结构化文本，长度受控（防撑爆 Agent 上下文）：
 *
 *   explainClass   类解读：声明/字段/方法/外部调用/字符串常量/注解/反编译源码
 *   findEntries    入口分析：main / Spring 组件与配置 / Servlet / Android 组件 / SPI
 *   apiUsage       API 用法：某类/方法在包内被哪些类调用（字节码级，无需反编译）
 *   stringRefs     字符串引用：关键字出现在哪些类的字符串常量里（定位 URL/密钥/配置）
 *   securityHints  安全线索：硬编码 URL/密钥/口令、反射、动态加载、Crypto 用法
 *   bytecodeView   字节码视图：javap -p -c 输出（探测 JDK 的 javap）
 *
 * 作者 wxr，日期 2026-12-03。
 */
public final class AiTools {
    private AiTools() {
    }

    private static final int MAX_OUT = 48000; // 输出截断保护（约 48KB）

    // ================= 1) 类解读 =================

    public static String explainClass(File input, String className) throws Exception {
        Project p = Project.open(input, null);
        String rel = resolveClassRel(p, className);
        if (rel == null) return "FAIL: 未找到类 " + className + "（试试先 --list 查看包内条目，或用内部名 com/foo/Bar）";
        byte[] b = classBytes(p, rel);
        if (b == null) return "FAIL: 读取 class 字节失败 " + rel;
        ClassSummary cs = ClassSummary.parse(b);
        BytecodeRefs br = BytecodeRefs.parse(b);
        StringBuilder sb = new StringBuilder();
        if (cs != null) {
            sb.append("CLASS ").append(Descriptors.javaName(cs.name)).append('\n');
            if (cs.superName != null) sb.append("EXTENDS ").append(Descriptors.javaName(cs.superName)).append('\n');
            for (String i : cs.interfaces) sb.append("IMPLEMENTS ").append(Descriptors.javaName(i)).append('\n');
            if (!cs.annotations.isEmpty()) {
                sb.append("ANNOTATIONS");
                for (String a : cs.annotations) sb.append(' ').append(a);
                sb.append('\n');
            }
            sb.append("MAJOR ").append(cs.major).append('\n');
            if (!cs.fields.isEmpty()) {
                sb.append("\nFIELDS (").append(cs.fields.size()).append(")\n");
                for (String f : sorted(cs.fields)) sb.append("  ").append(prettyField(f)).append('\n');
            }
            if (!cs.methods.isEmpty()) {
                sb.append("\nMETHODS (").append(cs.methods.size()).append(")\n");
                for (String m : sorted(cs.methods)) {
                    String[] mm = m.split(" ", 2);
                    sb.append("  ").append(Descriptors.prettyMethod(mm[0], mm.length > 1 ? mm[1] : "")).append('\n');
                }
            }
        }
        if (br != null && !br.methodCalls.isEmpty()) {
            // 每个方法引用的外部 API 摘要（按被调次数排序，只保留本包之外的 owner）
            String self = cs != null ? cs.name : "";
            Map<String, Integer> ext = new LinkedHashMap<String, Integer>();
            for (Set<String> calls : br.methodCalls.values()) {
                for (String c : calls) {
                    int h = c.indexOf('#');
                    String owner = h > 0 ? c.substring(0, h) : c;
                    if (owner.equals(self) || owner.startsWith(self + '$')) continue;
                    Integer n = ext.get(c);
                    ext.put(c, n == null ? 1 : n + 1);
                }
            }
            if (!ext.isEmpty()) {
                sb.append("\nEXTERNAL CALLS (").append(ext.size()).append(")\n");
                List<Map.Entry<String, Integer>> es = new ArrayList<Map.Entry<String, Integer>>(ext.entrySet());
                Collections.sort(es, new java.util.Comparator<Map.Entry<String, Integer>>() {
                    public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) {
                        return b.getValue() - a.getValue();
                    }
                });
                int shown = 0;
                for (Map.Entry<String, Integer> e : es) {
                    if (shown++ >= 40) {
                        sb.append("  ... 共 ").append(es.size()).append(" 项\n");
                        break;
                    }
                    sb.append("  ").append(e.getValue() > 1 ? e.getValue() + "x " : "    ")
                            .append(prettyCall(e.getKey())).append('\n');
                }
            }
        }
        if (cs != null && !cs.strings.isEmpty()) {
            sb.append("\nSTRING CONSTANTS (").append(cs.strings.size()).append(")\n");
            List<String> ss = sorted(cs.strings);
            int shown = 0, chars = 0;
            for (String s : ss) {
                if (shown++ >= 60 || chars > 6000) {
                    sb.append("  ... 共 ").append(ss.size()).append(" 条\n");
                    break;
                }
                String one = s.length() > 200 ? s.substring(0, 200) + "…" : s;
                sb.append("  ").append(one.replace("\n", "\\n")).append('\n');
                chars += one.length();
            }
        }
        // 反编译源码（附带：AI 直接读源码最省力；超长截断）
        try {
            StringBuilder msg = new StringBuilder();
            File srcFile = p.ensureDecompiled(rel, msg);
            if (srcFile != null && srcFile.isFile()) {
                String src = new String(java.nio.file.Files.readAllBytes(srcFile.toPath()), StandardCharsets.UTF_8);
                if (src.length() > 30000) src = src.substring(0, 30000) + "\n... [源码截断，完整文件: " + srcFile.getAbsolutePath() + "]";
                sb.append("\nDECOMPILED SOURCE (").append(srcFile.getName()).append(")\n").append(src).append('\n');
            }
        } catch (Exception ignored) {
        }
        return truncate(sb);
    }

    // ================= 2) 入口分析 =================

    public static String findEntries(File input) throws Exception {
        Project p = Project.open(input, null);
        StringBuilder sb = new StringBuilder();
        List<String> mains = new ArrayList<String>();
        List<String> spring = new ArrayList<String>();
        List<String> servlet = new ArrayList<String>();
        List<String> android = new ArrayList<String>();
        List<String> spi = new ArrayList<String>();
        List<String> guiceJavax = new ArrayList<String>();
        for (String rel : p.classRels()) {
            byte[] b = classBytes(p, rel);
            if (b == null) continue;
            ClassSummary cs = ClassSummary.parse(b);
            if (cs == null) continue;
            String jn = Descriptors.javaName(cs.name);
            boolean hasMain = false;
            for (String m : cs.methods) if (m.startsWith("main ([Ljava/lang/String;)V") || m.startsWith("main (Ljava/lang/String;)V")) hasMain = true;
            if (hasMain) mains.add(jn);
            boolean springBean = false;
            for (String a : cs.annotations) {
                if (a.startsWith("org.springframework.") || a.equals("javax.inject.Singleton") || a.equals("javax.inject.Named")
                        || a.equals("jakarta.inject.Singleton") || a.equals("com.google.inject.Singleton")) {
                    springBean = true;
                    break;
                }
            }
            if (springBean) spring.add(jn + (cs.annotations.isEmpty() ? "" : "  @" + shortNames(cs.annotations)));
            String sn = cs.superName == null ? "" : cs.superName;
            if (sn.startsWith("javax/servlet/") || sn.startsWith("jakarta/servlet/")) servlet.add(jn + " extends " + Descriptors.javaName(sn));
            if (sn.equals("android/app/Activity") || sn.equals("android/app/Service")
                    || sn.equals("android/content/BroadcastReceiver") || sn.equals("android/content/ContentProvider")
                    || sn.equals("android/app/Application") || sn.equals("android/app/Fragment")) {
                android.add(jn + " extends " + Descriptors.javaName(sn));
            }
        }
        // SPI 注册文件（META-INF/services）
        for (String rel : p.relFiles()) {
            if (rel.startsWith("META-INF/services/")) spi.add(rel.substring("META-INF/services/".length()) + "  <- " + rel);
        }
        sb.append("ENTRY POINT ANALYSIS: ").append(p.input.getName()).append('\n');
        appendList(sb, "JAVA MAIN", mains, 40);
        appendList(sb, "SPRING / DI BEANS", spring, 60);
        appendList(sb, "SERVLETS", servlet, 40);
        appendList(sb, "ANDROID COMPONENTS", android, 60);
        appendList(sb, "SPI PROVIDERS (META-INF/services)", spi, 40);
        sb.append("\n提示：Spring Boot 可执行 jar 的真正入口是 MANIFEST.MF 的 Start-Class；Web 应用看 web.xml / @WebServlet。").append('\n');
        return truncate(sb);
    }

    // ================= 3) API 用法 =================

    public static String apiUsage(File input, String pattern, int limit) throws Exception {
        Project p = Project.open(input, null);
        String pat = pattern == null ? "" : pattern.trim().replace('.', '/');
        StringBuilder sb = new StringBuilder();
        sb.append("API USAGE: \"").append(pattern).append("\" in ").append(p.input.getName()).append('\n');
        Map<String, Set<String>> byCaller = new LinkedHashMap<String, Set<String>>(); // caller -> refs
        for (String rel : p.classRels()) {
            byte[] b = classBytes(p, rel);
            if (b == null) continue;
            BytecodeRefs br = BytecodeRefs.parse(b);
            if (br == null) continue;
            Set<String> hit = null;
            for (String r : br.methodRefs) {
                if (matchesPattern(r, pat)) {
                    if (hit == null) hit = new LinkedHashSet<String>();
                    hit.add(r);
                }
            }
            if (hit != null) byCaller.put(Descriptors.javaName(br.name), hit);
        }
        if (byCaller.isEmpty()) {
            sb.append("（未找到调用点。pattern 支持类名片段 com/foo/Bar 或 owner#method）\n");
        } else {
            sb.append("调用方 ").append(byCaller.size()).append(" 个类：\n");
            int shown = 0;
            for (Map.Entry<String, Set<String>> e : byCaller.entrySet()) {
                if (shown++ >= Math.max(1, limit)) {
                    sb.append("  ... 其余 ").append(byCaller.size() - limit).append(" 个类略\n");
                    break;
                }
                sb.append("  ").append(e.getKey()).append('\n');
                int s2 = 0;
                for (String r : e.getValue()) {
                    if (s2++ >= 12) {
                        sb.append("    ... 其余 ").append(e.getValue().size() - 12).append(" 条\n");
                        break;
                    }
                    sb.append("    -> ").append(prettyCall(r)).append('\n');
                }
            }
        }
        return truncate(sb);
    }

    // ================= 4) 字符串引用 =================

    public static String stringRefs(File input, String keyword, int limit) throws Exception {
        Project p = Project.open(input, null);
        String kw = keyword == null ? "" : keyword.toLowerCase();
        StringBuilder sb = new StringBuilder();
        sb.append("STRING REFS: \"").append(keyword).append("\" in ").append(p.input.getName()).append('\n');
        int files = 0, hits = 0;
        for (String rel : p.classRels()) {
            byte[] b = classBytes(p, rel);
            if (b == null) continue;
            ClassSummary cs = ClassSummary.parse(b);
            if (cs == null) continue;
            List<String> found = new ArrayList<String>();
            for (String s : cs.strings) {
                if (kw.isEmpty() || s.toLowerCase().contains(kw)) found.add(s);
            }
            if (found.isEmpty()) continue;
            files++;
            sb.append("  ").append(Descriptors.javaName(cs.name)).append('\n');
            int s2 = 0;
            for (String s : found) {
                if (s2++ >= 15) {
                    sb.append("    ... 其余 ").append(found.size() - 15).append(" 条\n");
                    break;
                }
                hits++;
                String one = s.length() > 180 ? s.substring(0, 180) + "…" : s;
                sb.append("    \"").append(one.replace("\n", "\\n")).append("\"\n");
            }
            if (files >= Math.max(1, limit)) {
                sb.append("  ... 更多类略（已达 ").append(limit).append(" 上限）\n");
                break;
            }
        }
        if (files == 0) sb.append("（未找到包含该关键字的字符串常量）\n");
        else sb.append("命中类数 ").append(files).append("，字符串 ").append(hits).append(" 条\n");
        return truncate(sb);
    }

    // ================= 5) 安全线索 =================

    private static final Pattern P_URL = Pattern.compile("^https?://", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_KEYISH = Pattern.compile("(?i)(api[_-]?key|secret|token|passwd|password|pwd|credential)");

    public static String securityHints(File input) throws Exception {
        Project p = Project.open(input, null);
        StringBuilder sb = new StringBuilder();
        sb.append("SECURITY HINTS: ").append(p.input.getName()).append('\n');
        Map<String, List<String>> urls = new LinkedHashMap<String, List<String>>();
        List<String> keyish = new ArrayList<String>();
        List<String> crypto = new ArrayList<String>();
        List<String> reflect = new ArrayList<String>();
        List<String> dynload = new ArrayList<String>();
        List<String> exec = new ArrayList<String>();
        for (String rel : p.classRels()) {
            byte[] b = classBytes(p, rel);
            if (b == null) continue;
            ClassSummary cs = ClassSummary.parse(b);
            BytecodeRefs br = BytecodeRefs.parse(b);
            String jn = cs != null ? Descriptors.javaName(cs.name) : rel;
            if (cs != null) {
                for (String s : cs.strings) {
                    if (P_URL.matcher(s).find()) {
                        String u = s.length() > 120 ? s.substring(0, 120) + "…" : s;
                        addMap(urls, u, jn);
                    }
                    if (P_KEYISH.matcher(s).find() && keyish.size() < 40 && !keyish.contains(jn)) keyish.add(jn);
                    if ((s.contains("AES") || s.contains("DES") || s.contains("RSA") || s.contains("javax.crypto"))
                            && crypto.size() < 40 && !crypto.contains(jn)) crypto.add(jn);
                }
            }
            if (br != null) {
                for (String r : br.methodRefs) {
                    if (r.startsWith("java/lang/Class#forName") || r.contains("java/lang/reflect/Method#invoke")
                            || r.contains("java/lang/reflect/Field#set")) {
                        if (!reflect.contains(jn)) reflect.add(jn);
                    }
                    if (r.contains("ClassLoader#loadClass") || r.contains("DexClassLoader")
                            || r.contains("URLClassLoader")) {
                        if (!dynload.contains(jn)) dynload.add(jn);
                    }
                    if (r.contains("Runtime#getRuntime") || r.contains("ProcessBuilder#start")) {
                        if (!exec.contains(jn)) exec.add(jn);
                    }
                }
            }
        }
        appendUrlMap(sb, "HTTP(S) URL 硬编码（前 25 条）", urls, 25);
        appendList(sb, "口令/密钥相关字面量（类，前 40）", keyish, 40);
        appendList(sb, "加密 API 使用（类，前 40）", crypto, 40);
        appendList(sb, "反射（Class.forName / Method.invoke）", reflect, 40);
        appendList(sb, "动态加载（ClassLoader / DexClassLoader）", dynload, 40);
        appendList(sb, "命令执行（Runtime / ProcessBuilder）", exec, 40);
        sb.append("\n提示：以上为静态线索，只代表“值得人工看”，不等于漏洞。").append('\n');
        return truncate(sb);
    }

    // ================= 6) 字节码视图（javap） =================

    public static String bytecodeView(File input, String className) throws Exception {
        Project p = Project.open(input, null);
        String rel = resolveClassRel(p, className);
        if (rel == null) return "FAIL: 未找到类 " + className;
        File cls = new File(p.unpackedDir, rel);
        if (!cls.isFile()) return "FAIL: class 文件缺失 " + rel;
        File javap = findJavap();
        if (javap == null) return "FAIL: 未找到 javap（需要 JDK；JRE 运行时无此工具）。可在引擎设置里指定 JDK 的 java。";
        ProcessBuilder pb = new ProcessBuilder(javap.getAbsolutePath(), "-p", "-c",
                "-cp", p.unpackedDir.getAbsolutePath(), rel.substring(0, rel.length() - 6).replace(File.separatorChar, '.'));
        pb.redirectErrorStream(true);
        Process pr = pb.start();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        InputStream in = pr.getInputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        pr.waitFor();
        String out = new String(bo.toByteArray(), StandardCharsets.UTF_8);
        return truncate(new StringBuilder("BYTECODE (javap -p -c) ").append(rel).append('\n').append(out));
    }

    // ================= 7) 条目清单（v3.1.0 AI 对话框/MCP 用） =================

    /** 条目清单：包内全部文件条目（class 优先标注），上限 900 行防撑爆 */
    public static String listEntries(File input) throws Exception {
        Project p = Project.open(input, null);
        StringBuilder sb = new StringBuilder();
        sb.append("ENTRIES: ").append(p.input.getName())
                .append("  (").append(p.classCount()).append(" classes, ")
                .append(p.relFiles().size()).append(" entries)\n");
        int shown = 0;
        for (String rel : p.relFiles()) {
            if (shown++ >= 900) {
                sb.append("  ... 其余条目略（总 ").append(p.relFiles().size()).append("）\n");
                break;
            }
            File f = p.fileInUnpacked(rel);
            long sz = f != null && f.isFile() ? f.length() : -1;
            sb.append(rel).append(sz >= 0 ? "  [" + sz + "B]" : "").append('\n');
        }
        return truncate(sb);
    }

    // ================= 8) 单类源码（v3.1.0） =================

    /** 反编译并返回单类完整源码（超 30KB 截断） */
    public static String readSource(File input, String className) throws Exception {
        Project p = Project.open(input, null);
        String rel = resolveClassRel(p, className);
        if (rel == null) return "FAIL: 未找到类 " + className + "（先 list_entries 查条目）";
        StringBuilder msg = new StringBuilder();
        File srcFile = p.ensureDecompiled(rel, msg);
        if (srcFile == null || !srcFile.isFile()) return "FAIL: 反编译失败 " + rel + " " + msg;
        String src = new String(java.nio.file.Files.readAllBytes(srcFile.toPath()), StandardCharsets.UTF_8);
        String head = "SOURCE " + Descriptors.javaName(rel.substring(0, rel.length() - 6))
                + "  (" + srcFile.getName() + ", " + src.length() + " chars)\n";
        if (src.length() > 30000)
            return head + src.substring(0, 30000) + "\n... [源码截断，完整文件: " + srcFile.getAbsolutePath() + "]";
        return head + src;
    }

    // ================= 9) 全文搜索（v3.1.0） =================

    /** 反编译源码全文搜索（并行引擎），返回 rel:行:文本 列表 */
    public static String searchCode(File input, String keyword, int limit) throws Exception {
        Project p = Project.open(input, null);
        final List<SearchHit> hits = p.search(keyword, true, false, 0, false, false,
                new cn.wxr.decompiler.engine.EngineLog() {
                    public void info(String m) { /* 静默 */ }
                }, new Project.Progress() {
                    public boolean on(String s, int done, int total) { return true; }
                });
        StringBuilder sb = new StringBuilder();
        sb.append("SEARCH \"").append(keyword).append("\" in ").append(p.input.getName())
                .append("  -> ").append(hits.size()).append(" hits")
                .append(hits.size() >= 2000 ? " (capped)" : "").append('\n');
        int shown = 0;
        for (SearchHit h : hits) {
            if (shown++ >= Math.max(1, limit)) break;
            String one = h.text == null ? "" : h.text.trim();
            if (one.length() > 180) one = one.substring(0, 180) + "…";
            sb.append("  ").append(h.javaRel).append(':').append(h.line).append("  ").append(one).append('\n');
        }
        return truncate(sb);
    }

    // ================= 公共助手 =================

    /** 类名/路径 → 解包目录内相对路径（支持 com.foo.Bar / com/foo/Bar.java / com/foo/Bar.class / 简名） */
    static String resolveClassRel(Project p, String className) throws Exception {
        String cn = className.trim().replace('.', '/');
        String[] candidates = {cn + ".class", cn + ".java"};
        for (String c : candidates) {
            if (c.endsWith(".class")) {
                File f = new File(p.unpackedDir, c);
                if (f.isFile()) return c;
            }
        }
        // 全包名匹配 classRels
        for (String rel : p.classRels()) {
            if (rel.equals(cn + ".class")) return rel;
        }
        // 简名匹配（取第一个命中，同名消歧由 --list 完成）
        String simple = cn.substring(cn.lastIndexOf('/') + 1);
        String first = null;
        for (String rel : p.classRels()) {
            String base = rel.substring(rel.lastIndexOf('/') + 1);
            String outer = Project.outerRel(rel);
            String ob = outer.substring(outer.lastIndexOf('/') + 1);
            if (ob.equals(simple + ".class")) return rel;
            if (base.startsWith(simple + "$") && outer.endsWith(simple + ".class") && first == null) first = rel;
        }
        return first;
    }

    static byte[] classBytes(Project p, String rel) {
        try {
            File f = new File(p.unpackedDir, rel);
            if (!f.isFile()) return null;
            FileInputStream in = new FileInputStream(f);
            try {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                return bo.toByteArray();
            } finally {
                in.close();
            }
        } catch (Exception e) {
            return null;
        }
    }

    private static File findJavap() {
        // 优先引擎 java 同目录（JDK 才有 javap），再探常见 JDK bin
        java.io.File java = Config.get().engineJava;
        java.io.File[] cands = new java.io.File[]{
                java == null ? null : new File(java.getParentFile(), "javap.exe"),
                java == null ? null : new File(java.getParentFile(), "javap"),
                new File("C:\\Program Files\\Java", "javap.exe"),
        };
        for (File c : cands) if (c != null && c.isFile()) return c;
        // JAVA_HOME
        String jh = System.getenv("JAVA_HOME");
        if (jh != null) {
            File c = new File(jh, "bin" + File.separator + "javap.exe");
            if (c.isFile()) return c;
            c = new File(jh, "bin" + File.separator + "javap");
            if (c.isFile()) return c;
        }
        return null;
    }

    private static boolean matchesPattern(String ref, String pat) {
        if (pat.isEmpty()) return false;
        int h = ref.indexOf('#');
        String owner = h > 0 ? ref.substring(0, h) : ref;
        String method = h > 0 ? ref.substring(h + 1) : "";
        return owner.contains(pat) || (h > 0 && method.startsWith(pat));
    }

    /** owner#name desc → a.b.C.method(...) */
    private static String prettyCall(String ref) {
        int h = ref.indexOf('#');
        if (h < 0) return ref;
        String owner = ref.substring(0, h);
        String rest = ref.substring(h + 1);
        int sp = rest.indexOf(' ');
        String name = sp > 0 ? rest.substring(0, sp) : rest;
        String desc = sp > 0 ? rest.substring(sp + 1) : "";
        return Descriptors.javaName(owner) + "." + Descriptors.prettyMethod(name, desc);
    }

    /** name desc（字段）→ 可读 */
    private static String prettyField(String f) {
        int sp = f.indexOf(' ');
        if (sp <= 0) return f;
        String name = f.substring(0, sp);
        int[] p = {sp + 1};
        String t = Descriptors.type(f, p);
        return t + " " + name;
    }

    private static String shortNames(Set<String> anns) {
        StringBuilder sb = new StringBuilder();
        int i = 0;
        for (String a : anns) {
            if (i++ > 0) sb.append(", @");
            else sb.append('@');
            int d = a.lastIndexOf('.');
            sb.append(d >= 0 ? a.substring(d + 1) : a);
        }
        return sb.toString();
    }

    private static void appendList(StringBuilder sb, String title, List<String> items, int max) {
        sb.append('\n').append(title).append(" (").append(items.size()).append(")\n");
        if (items.isEmpty()) {
            sb.append("  （无）\n");
            return;
        }
        int i = 0;
        for (String s : items) {
            if (i++ >= max) {
                sb.append("  ... 其余 ").append(items.size() - max).append(" 条略\n");
                break;
            }
            sb.append("  ").append(s).append('\n');
        }
    }

    private static void appendUrlMap(StringBuilder sb, String title, Map<String, List<String>> map, int max) {
        sb.append('\n').append(title).append(" (").append(map.size()).append(")\n");
        if (map.isEmpty()) {
            sb.append("  （无）\n");
            return;
        }
        int i = 0;
        for (Map.Entry<String, List<String>> e : map.entrySet()) {
            if (i++ >= max) {
                sb.append("  ... 其余 ").append(map.size() - max).append(" 条略\n");
                break;
            }
            List<String> who = e.getValue();
            sb.append("  ").append(e.getKey()).append("   <- ").append(who.get(0))
                    .append(who.size() > 1 ? " 等 " + who.size() + " 处" : "").append('\n');
        }
    }

    private static void addMap(Map<String, List<String>> map, String k, String v) {
        List<String> l = map.get(k);
        if (l == null) {
            l = new ArrayList<String>();
            map.put(k, l);
        }
        if (l.size() < 5) l.add(v);
    }

    private static List<String> sorted(Set<String> set) {
        List<String> l = new ArrayList<String>(set);
        Collections.sort(l);
        return l;
    }

    private static String truncate(StringBuilder sb) {
        String s = sb.toString();
        if (s.length() > MAX_OUT) return s.substring(0, MAX_OUT) + "\n... [输出截断，共 " + s.length() + " 字符]";
        return s;
    }
}
