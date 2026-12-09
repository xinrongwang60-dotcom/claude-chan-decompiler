/**
 * Cli —— 命令行 AI 友好接口
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import cn.wxr.decompiler.engine.CfrEngine;
import cn.wxr.decompiler.engine.Engine;
import cn.wxr.decompiler.engine.EngineLog;
import cn.wxr.decompiler.engine.FernflowerEngine;
import cn.wxr.decompiler.engine.JadxEngine;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 无界面命令行：反编译批处理 / 版本对比 / 依赖分析 / Gradle 导出（可进 CI） */
public final class Cli {
    private Cli() {
    }

    public static boolean handles(String[] args) {
        for (String a : args) {
            if ("--decompile".equals(a) || "--diff".equals(a) || "--deps".equals(a)
                    || "--gradle".equals(a) || "--list".equals(a) || "--search".equals(a)
                    || "--source".equals(a) || "--patch".equals(a) || "--hardening".equals(a)
                    || "--bench".equals(a) || "--office".equals(a) || "--text".equals(a)
                    || "--explain".equals(a) || "--entries".equals(a) || "--usage".equals(a)
                    || "--strings".equals(a) || "--hints".equals(a) || "--bytecode".equals(a)
                    || "--audit".equals(a)
                    || "--archive-list".equals(a) || "--archive-read".equals(a)
                    || "--archive-write".equals(a) || "--archive-export".equals(a)
                    || "--archive-formats".equals(a)
                    || "--help".equals(a) || "-h".equals(a)
                    || "--tools".equals(a) || "--version".equals(a)
                    || "--verbose".equals(a) || "-v".equals(a)
                    || "--quiet".equals(a) || "-q".equals(a)) return true;
        }
        return false;
    }

    /** v3.9.0 wxr：--refresh 强制丢弃反编译缓存重编（默认复用缓存，见 Project.reusableCache） */
    private static boolean refresh = false;

    /**
     * 打开工程，并按 --refresh 决定是否丢弃反编译缓存。
     * 统一入口，避免每个命令各写一遍。
     */
    private static Project openProject(File input, Engine engine) throws Exception {
        Project p = Project.open(input, engine);
        if (refresh) p.invalidateDecompiledCache();
        return p;
    }

    public static int run(String[] args) {
        refresh = false;
        String cmd = null;
        String out = null;
        String engineName = null;
        String entry = "";
        String filter = null;
        String srcSpec = null;
        int depth = 4;
        int limit = 200;
        int typeFilter = 0;
        boolean regex = false;
        boolean ignoreCase = true;
        boolean md = false;
        String failOn = null;
        // v3.19.0：包内回写相关（内容来源二选一：内联或文件）
        String content = null;
        String contentFile = null;
        String encoding = null;
        List<String> pos = new ArrayList<String>();
        try {
            for (int i = 0; i < args.length; i++) {
                String a = args[i];
                if ("--decompile".equals(a) || "--diff".equals(a) || "--deps".equals(a)
                        || "--gradle".equals(a) || "--list".equals(a) || "--search".equals(a)
                        || "--source".equals(a) || "--patch".equals(a) || "--hardening".equals(a)
                        || "--bench".equals(a) || "--office".equals(a) || "--text".equals(a)
                        || "--explain".equals(a) || "--entries".equals(a) || "--usage".equals(a)
                        || "--strings".equals(a) || "--hints".equals(a) || "--bytecode".equals(a)
                        || "--audit".equals(a)
                        || "--archive-list".equals(a) || "--archive-read".equals(a)
                        || "--archive-write".equals(a) || "--archive-export".equals(a)
                        || "--archive-formats".equals(a)) {
                    cmd = a;
                } else if ("--verbose".equals(a) || "-v".equals(a)) {
                    // v3.17.2：打开诊断日志（只写 stderr，不影响 stdout 的 JSON 输出）
                    Log.setLevel(Log.DEBUG);
                } else if ("--quiet".equals(a) || "-q".equals(a)) {
                    Log.setLevel(Log.ERROR);
                } else if ("-o".equals(a) || "--out".equals(a)) {
                    out = need(args, ++i, a);
                } else if ("--engine".equals(a)) {
                    engineName = need(args, ++i, a);
                } else if ("--entry".equals(a)) {
                    entry = need(args, ++i, a);
                } else if ("--depth".equals(a)) {
                    depth = Integer.parseInt(need(args, ++i, a));
                } else if ("--filter".equals(a)) {
                    filter = need(args, ++i, a);
                } else if ("--src".equals(a)) {
                    srcSpec = need(args, ++i, a);
                } else if ("--limit".equals(a)) {
                    limit = Integer.parseInt(need(args, ++i, a));
                } else if ("--type".equals(a)) {
                    typeFilter = Integer.parseInt(need(args, ++i, a));
                } else if ("--regex".equals(a)) {
                    regex = true;
                } else if ("--case".equals(a)) {
                    ignoreCase = false;
                } else if ("--refresh".equals(a)) {
                    refresh = true;
                } else if ("--md".equals(a)) {
                    md = true;
                } else if ("--fail-on".equals(a)) {
                    failOn = need(args, ++i, a);
                } else if ("--content".equals(a)) {
                    content = need(args, ++i, a);
                } else if ("--content-file".equals(a)) {
                    contentFile = need(args, ++i, a);
                } else if ("--encoding".equals(a)) {
                    encoding = need(args, ++i, a);
                } else if ("--help".equals(a) || "-h".equals(a)) {
                    usage();
                    return 0;
                } else if ("--tools".equals(a)) {
                    cmd = a;
                } else if ("--version".equals(a)) {
                    System.out.println(Config.APP_NAME + " v" + Config.VERSION);
                    return 0;
                } else {
                    pos.add(a);
                }
            }
            if (cmd == null) {
                usage();
                return 1;
            }
            if ("--decompile".equals(cmd)) {
                if (pos.size() < 1) return fail("缺少输入文件");
                File input = new File(pos.get(0));
                File outDir = out == null ? new File(input.getAbsolutePath() + "-src") : new File(out);
                return decompile(input, outDir, engineName);
            }
            if ("--diff".equals(cmd)) {
                if (pos.size() < 2) return fail("--diff 需要两个输入文件");
                return diff(new File(pos.get(0)), new File(pos.get(1)), out);
            }
            if ("--deps".equals(cmd)) {
                if (pos.size() < 1) return fail("缺少输入文件");
                return deps(new File(pos.get(0)), out, entry, depth);
            }
            if ("--gradle".equals(cmd)) {
                if (pos.size() < 1) return fail("缺少输入文件");
                File input = new File(pos.get(0));
                File outDir = out == null ? new File(input.getAbsolutePath() + "-gradle") : new File(out);
                return gradle(input, outDir, engineName);
            }
            if ("--tools".equals(cmd)) {
                // wxr 2026-12-04: v3.4.0 AI 工具目录——任何 Agent 一条命令看清本工具全部可调用能力
                System.out.println("AI Tools Catalog (" + Config.APP_NAME + " v" + Config.VERSION + ")");
                System.out.println("CLI: ClaudeChanCLI.bat/sh --tools | MCP: tools/mcp/claude_chan_mcp.py (25 tools)");
                System.out.println(AiBridge.catalog());
                return 0;
            }
            if ("--list".equals(cmd)) {
                if (pos.size() < 1) return fail("缺少输入文件");
                File input = new File(pos.get(0));
                String f = filter != null ? filter : (pos.size() >= 2 ? pos.get(1) : null);
                return list(input, f, limit, out);
            }
            if ("--search".equals(cmd)) {
                if (pos.size() < 2) return fail("--search 需要 <输入文件> <关键字>");
                return search(new File(pos.get(0)), pos.get(1), regex, ignoreCase, typeFilter, limit, out);
            }
            if ("--source".equals(cmd)) {
                if (pos.size() < 2) return fail("--source 需要 <输入文件> <类名/路径>");
                return source(new File(pos.get(0)), pos.get(1), engineName, limit, out);
            }
            if ("--patch".equals(cmd)) {
                if (pos.size() < 1) return fail("缺少输入文件");
                File outJar = out == null ? null : new File(out);
                return patch(new File(pos.get(0)), srcSpec, engineName, outJar);
            }
            if ("--hardening".equals(cmd)) {
                if (pos.size() < 1) return fail("缺少输入文件");
                return hardening(new File(pos.get(0)), out);
            }
            if ("--bench".equals(cmd)) {
                if (pos.size() < 1) return fail("缺少输入文件");
                File input = new File(pos.get(0));
                return bench(input, out);
            }
            if ("--office".equals(cmd)) {
                if (pos.size() < 1) return fail("--office 需要 <docx/xlsx/pptx/odt/...>");
                return office(new File(pos.get(0)), out);
            }
            if ("--text".equals(cmd)) {
                if (pos.size() < 1) return fail("--text 需要 <文本文件>");
                return textFile(new File(pos.get(0)), out);
            }
            // v3.19.0：包内条目读写（CLI / AI 工具 / MCP 共用同一条实现）
            if ("--archive-list".equals(cmd)) {
                if (pos.size() < 1) return fail("--archive-list 需要 <包路径>[!内层...]");
                try { return archiveList(pos.get(0), filter, limit, out); }
                catch (Exception e) { return failQuiet("列目录失败: " + e.getMessage()); }
            }
            if ("--archive-read".equals(cmd)) {
                if (pos.size() < 1) return fail("--archive-read 需要 <包路径>!<条目>");
                try { return archiveRead(pos.get(0), out); }
                catch (Exception e) { return failQuiet("读取失败: " + e.getMessage()); }
            }
            if ("--archive-write".equals(cmd)) {
                if (pos.size() < 1) return fail("--archive-write 需要 <包路径>!<条目>");
                try { return archiveWrite(pos.get(0), content, contentFile, encoding, out); }
                catch (Exception e) { return failQuiet("回写失败: " + e.getMessage()); }
            }
            if ("--archive-export".equals(cmd)) {
                if (pos.size() < 1) return fail("--archive-export 需要 <包路径>!<条目>");
                try { return archiveExport(pos.get(0), out); }
                catch (Exception e) { return failQuiet("导出失败: " + e.getMessage()); }
            }
            if ("--archive-formats".equals(cmd)) {
                try { return archiveFormats(out); }
                catch (Exception e) { return failQuiet("读取格式清单失败: " + e.getMessage()); }
            }
            if ("--explain".equals(cmd)) {
                if (pos.size() < 2) return fail("--explain 需要 <输入文件> <类名>");
                try { return aiOut(AiTools.explainClass(new File(pos.get(0)), pos.get(1)), out); }
                catch (Exception e) { return failQuiet("explain 失败: " + e.getMessage()); }
            }
            if ("--entries".equals(cmd)) {
                if (pos.size() < 1) return fail("缺少输入文件");
                try { return aiOut(AiTools.findEntries(new File(pos.get(0))), out); }
                catch (Exception e) { return failQuiet("entries 失败: " + e.getMessage()); }
            }
            if ("--usage".equals(cmd)) {
                if (pos.size() < 2) return fail("--usage 需要 <输入文件> <类/方法片段>");
                try { return aiOut(AiTools.apiUsage(new File(pos.get(0)), pos.get(1), limit), out); }
                catch (Exception e) { return failQuiet("usage 失败: " + e.getMessage()); }
            }
            if ("--strings".equals(cmd)) {
                if (pos.size() < 2) return fail("--strings 需要 <输入文件> <关键字>");
                try { return aiOut(AiTools.stringRefs(new File(pos.get(0)), pos.get(1), limit), out); }
                catch (Exception e) { return failQuiet("strings 失败: " + e.getMessage()); }
            }
            if ("--hints".equals(cmd)) {
                if (pos.size() < 1) return fail("缺少输入文件");
                try { return aiOut(AiTools.securityHints(new File(pos.get(0))), out); }
                catch (Exception e) { return failQuiet("hints 失败: " + e.getMessage()); }
            }
            if ("--audit".equals(cmd)) {
                if (pos.size() < 1) return fail("--audit 需要 <输入文件>");
                try { return audit(new File(pos.get(0)), out, md, failOn); }
                catch (Exception e) { return failQuiet("audit 失败: " + e.getMessage()); }
            }
            if ("--bytecode".equals(cmd)) {
                if (pos.size() < 2) return fail("--bytecode 需要 <输入文件> <类名>");
                try { return aiOut(AiTools.bytecodeView(new File(pos.get(0)), pos.get(1)), out); }
                catch (Exception e) { return failQuiet("bytecode 失败: " + e.getMessage()); }
            }
        } catch (NumberFormatException e) {
            return fail("--depth/--limit/--type 必须是数字");
        }
        usage();
        return 1;
    }

    /** AI 工具输出：-o 写文件（UTF-8），否则打印 stdout */
    /** v3.9.0 wxr：Office/ODF/EPUB 文档抽文本（GUI 与 CLI/MCP 共用同一实现） */
    public static int office(File input, String outPath) {
        if (!input.exists()) return failQuiet("输入不存在: " + input.getAbsolutePath());
        try {
            String text = OfficeText.extract(input);
            if (outPath != null) {
                write(new File(outPath), text);
                System.out.println("OFFICE_OK -> " + outPath + " (" + text.length() + " chars)");
            } else {
                System.out.println(text);
            }
            return 0;
        } catch (Exception e) {
            return failQuiet("office 失败: " + e.getMessage());
        }
    }

    /** v3.9.0 wxr：读文本（UTF-8/BOM/GBK 自动识别，AI 工具可直接调用） */
    public static int textFile(File input, String outPath) {
        if (!input.exists()) return failQuiet("输入不存在: " + input.getAbsolutePath());
        try {
            String text = TextFile.read(input);
            if (outPath != null) {
                write(new File(outPath), text);
                System.out.println("TEXT_OK -> " + outPath + " (" + text.length() + " chars)");
            } else {
                System.out.println(text);
            }
            return 0;
        } catch (Exception e) {
            return failQuiet("text 失败: " + e.getMessage());
        }
    }

    private static int aiOut(String text, String outPath) throws Exception {
        if (outPath != null) {
            write(new File(outPath), text);
            System.out.println("AI_OK -> " + outPath + " (" + text.length() + " chars)");
        } else {
            System.out.println(text);
        }
        return 0;
    }

    /**
     * v3.17.0：一键安全审计。
     * 默认输出 JSON（AI / 脚本友好），--md 输出 Markdown 报告。
     * --fail-on <critical|high|medium|low> 用于 CI：命中该级别及以上时返回 3，便于卡住发版。
     */
    private static int audit(File input, String outPath, boolean md, String failOn) throws Exception {
        SecurityAudit.Report r = SecurityAudit.run(input);
        String text = md ? r.toMarkdown() : Json.write(r.toMap());
        if (outPath != null) {
            write(new File(outPath), text);
            System.out.println("AUDIT_OK -> " + outPath
                    + "  score=" + r.score + " grade=" + r.grade
                    + "  critical=" + nz(r.summary.get("critical"))
                    + " high=" + nz(r.summary.get("high"))
                    + " medium=" + nz(r.summary.get("medium")));
        } else {
            System.out.println(text);
        }
        if (failOn != null) {
            String lv = failOn.toLowerCase();
            int n = 0;
            if ("critical".equals(lv)) n = nz(r.summary.get("critical"));
            else if ("high".equals(lv)) n = nz(r.summary.get("critical")) + nz(r.summary.get("high"));
            else if ("medium".equals(lv)) n = nz(r.summary.get("critical")) + nz(r.summary.get("high")) + nz(r.summary.get("medium"));
            else n = nz(r.summary.get("critical")) + nz(r.summary.get("high")) + nz(r.summary.get("medium")) + nz(r.summary.get("low"));
            if (n > 0) {
                System.err.println("AUDIT_GATE: 命中 " + n + " 处 " + lv + " 及以上问题");
                return 3;
            }
        }
        return 0;
    }

    private static int nz(Integer v) {
        return v == null ? 0 : v.intValue();
    }

    private static String need(String[] args, int i, String opt) {
        if (i >= args.length) throw new IllegalArgumentException("参数 " + opt + " 缺少值");
        return args[i];
    }

    private static int fail(String msg) {
        System.err.println("FAIL: " + msg);
        usage();
        return 2;
    }

    /**
     * 运行期失败（文件不存在 / 引擎不可用 / 找不到类 / 处理异常）—— wxr 2026-12-07 / v3.9.0
     *
     * 与 fail() 的唯一区别：不再顺手打印 40 行用法。用法是「参数写错了」才需要的东西，
     * 而输入文件不存在、某个类找不到属于运行期错误，把整屏帮助刷进 stderr 只会淹掉
     * 真正的错误行——AI Agent 和脚本读 stderr 时尤其致命。
     */
    private static int failQuiet(String msg) {
        System.err.println("FAIL: " + msg);
        return 2;
    }

    public static int decompile(File input, File outDir, String engineName) {
        if (!input.exists()) return failQuiet("输入不存在: " + input.getAbsolutePath());
        Engine engine = pick(engineName);
        if (!engine.available()) return failQuiet(engine.unavailableReason());
        try {
            System.out.println("反编译: " + input.getAbsolutePath());
            System.out.println("引擎: " + engine.name());
            Project p = openProject(input, engine);
            if (p.singleFile || p.classCount() == 0)
                return failQuiet("输入中没有 class（支持 class/jar/war/zip/apk/dex/目录）");
            p.ensureFullDecompiled(log());
            int n = IoUtil.copyJavaFiltered(p.decompiledDir, outDir, "");
            System.out.println("DECOMPILE_OK files=" + n + " classes=" + p.classCount()
                    + " engine=" + engine.name() + " -> " + outDir.getAbsolutePath());
            return 0;
        } catch (Exception e) {
            System.err.println("DECOMPILE_FAIL " + e.getMessage());
            return 2;
        }
    }

    public static int diff(File a, File b, String outPath) {
        try {
            System.out.println("对比 A: " + a.getAbsolutePath());
            System.out.println("对比 B: " + b.getAbsolutePath());
            VersionDiff.Result r = VersionDiff.compare(a, b);
            String report = r.report();
            if (outPath != null) {
                write(new File(outPath), report);
                System.out.println("DIFF_OK " + r.summary() + " -> " + outPath);
            } else {
                System.out.print(report);
                System.out.println("\nDIFF_OK " + r.summary());
            }
            return 0;
        } catch (Exception e) {
            System.err.println("DIFF_FAIL " + e.getMessage());
            return 2;
        }
    }

    public static int deps(File input, String outPath, String entry, int depth) {
        if (!input.exists()) return failQuiet("输入不存在: " + input.getAbsolutePath());
        try {
            Project p = Project.open(input, null);
            DependencyAnalyzer da = DependencyAnalyzer.scanProject(p);
            String text;
            if (entry != null && !entry.isEmpty()) text = da.callTree(entry, depth);
            else text = da.report();
            if (outPath != null) {
                write(new File(outPath), text);
                System.out.println("DEPS_OK classes=" + da.classes.size()
                        + " packages=" + da.packages().size() + " -> " + outPath);
            } else {
                System.out.print(text);
                System.out.println("\nDEPS_OK classes=" + da.classes.size()
                        + " packages=" + da.packages().size());
            }
            return 0;
        } catch (Exception e) {
            System.err.println("DEPS_FAIL " + e.getMessage());
            return 2;
        }
    }

    public static int gradle(File input, File outDir, String engineName) {
        if (!input.exists()) return failQuiet("输入不存在: " + input.getAbsolutePath());
        Engine engine = pick(engineName);
        if (!engine.available()) return failQuiet(engine.unavailableReason());
        try {
            Project p = openProject(input, engine);
            GradleExporter.Result r = GradleExporter.export(p, outDir, log());
            System.out.println("GRADLE_OK type=" + (r.android ? "android" : "java")
                    + " java=" + r.javaFiles + " res=" + r.resFiles
                    + " deps=" + r.deps.size() + " -> " + r.root.getAbsolutePath());
            return 0;
        } catch (Exception e) {
            System.err.println("GRADLE_FAIL " + e.getMessage());
            return 2;
        }
    }

    /** 列出包内条目：--list <输入> [--filter 子串] [--limit n] [-o 文件] */
    /* ==================== v3.19.0：包内条目读写（CLI / AI / MCP 共用） ==================== */

    /**
     * 解析定位串：`demo.jar!META-INF/MANIFEST.MF` → 容器 + 空 chain + 条目；
     * `outer.zip!inner.jar!a.txt` → 容器 + [inner.jar] + a.txt。
     * wantEntry=false（列目录）时最后一段也算 chain。
     */
    static Object[] splitArchiveSpec(String spec, boolean wantEntry) {
        String[] parts = spec.split("!");
        File container = new File(parts[0]);
        List<String> chain = new ArrayList<String>();
        String entry = null;
        int end = parts.length;
        if (wantEntry && parts.length > 1) {
            entry = parts[parts.length - 1];
            end = parts.length - 1;
        }
        for (int i = 1; i < end; i++) chain.add(parts[i]);
        return new Object[]{container, chain, entry};
    }

    /** 打开前的统一校验：不存在 / 格式不支持时给出可执行提示。 */
    private static String archivePrecheck(File container) {
        if (!container.exists()) return "输入不存在: " + container.getAbsolutePath();
        if (ArchiveBrowser.canOpen(container)) return null;
        String why = ArchiveBrowser.unsupportedReason(container.getName());
        return why != null ? why : "不是可读的归档: " + container.getName();
    }

    @SuppressWarnings("unchecked")
    public static int archiveList(String spec, String filter, int limit, String outPath) throws Exception {
        Object[] loc = splitArchiveSpec(spec, false);
        File container = (File) loc[0];
        List<String> chain = (List<String>) loc[1];
        String bad = archivePrecheck(container);
        if (bad != null) return failQuiet(bad);
        Map<String, Object> r = ArchiveBrowser.list(container, chain);
        List<Map<String, Object>> entries = (List<Map<String, Object>>) r.get("entries");
        String f = filter == null ? "" : filter.toLowerCase();
        List<Map<String, Object>> shown = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> e : entries) {
            if (!f.isEmpty() && !String.valueOf(e.get("path")).toLowerCase().contains(f)) continue;
            shown.add(e);
        }
        int total = shown.size();
        int n = Math.min(total, limit);
        StringBuilder sb = new StringBuilder();
        sb.append("ARCHIVE_LIST_OK input=").append(container.getName())
          .append(" entries=").append(total)
          .append(" truncated=").append(total > limit);
        if (!chain.isEmpty()) sb.append(" chain=").append(chain);
        sb.append('\n');
        for (int i = 0; i < n; i++) {
            Map<String, Object> e = shown.get(i);
            sb.append(Boolean.TRUE.equals(e.get("dir")) ? "d " : "- ")
              .append(e.get("path")).append('\t').append(e.get("size")).append('\n');
        }
        return aiOut(sb.toString(), outPath);
    }

    @SuppressWarnings("unchecked")
    public static int archiveRead(String spec, String outPath) throws Exception {
        Object[] loc = splitArchiveSpec(spec, true);
        File container = (File) loc[0];
        List<String> chain = (List<String>) loc[1];
        String entry = (String) loc[2];
        if (entry == null) return fail("--archive-read 需要 <包路径>!<条目>");
        String bad = archivePrecheck(container);
        if (bad != null) return failQuiet(bad);
        Map<String, Object> r = ArchiveBrowser.readText(container, chain, entry);
        String head = "ARCHIVE_READ_OK entry=" + entry + " encoding=" + r.get("encoding")
                + " size=" + r.get("size");
        return aiOut(head + "\n" + r.get("text"), outPath);
    }

    @SuppressWarnings("unchecked")
    public static int archiveWrite(String spec, String content, String contentFile,
                                   String encoding, String outPath) throws Exception {
        Object[] loc = splitArchiveSpec(spec, true);
        File container = (File) loc[0];
        List<String> chain = (List<String>) loc[1];
        String entry = (String) loc[2];
        if (entry == null) return fail("--archive-write 需要 <包路径>!<条目>");
        if (content == null && contentFile == null)
            return fail("--archive-write 需要 --content \"文本\" 或 --content-file <文件>");
        String bad = archivePrecheck(container);
        if (bad != null) return failQuiet(bad);
        // 嵌套包不写：内层包要先解出来单独处理，半吊子写入只会把包弄坏
        if (!chain.isEmpty())
            return failQuiet("嵌套压缩包暂不支持回写（chain=" + chain + "），请先 --archive-export 导出内层包再单独修改");
        String text = content;
        if (text == null) {
            File cf = new File(contentFile);
            if (!cf.isFile()) return failQuiet("内容文件不存在: " + cf.getAbsolutePath());
            text = TextFile.read(cf);
        }
        Map<String, Object> r = ArchiveBrowser.writeText(container, chain, entry, text, encoding);
        String msg = "ARCHIVE_WRITE_OK entry=" + entry + " size=" + r.get("size")
                + " encoding=" + r.get("encoding") + " totalEntries=" + r.get("totalEntries")
                + "\n注意：改动后该包的签名会失效（格式决定，任何工具都一样）";
        return aiOut(msg, outPath);
    }

    @SuppressWarnings("unchecked")
    public static int archiveExport(String spec, String destPath) throws Exception {
        Object[] loc = splitArchiveSpec(spec, true);
        File container = (File) loc[0];
        List<String> chain = (List<String>) loc[1];
        String entry = (String) loc[2];
        if (entry == null) return fail("--archive-export 需要 <包路径>!<条目>");
        String bad = archivePrecheck(container);
        if (bad != null) return failQuiet(bad);
        File dest = destPath == null
                ? new File(new File(entry).getName())
                : new File(destPath);
        File outFile = ArchiveBrowser.exportEntry(container, chain, entry, dest);
        System.out.println("ARCHIVE_EXPORT_OK " + outFile.getAbsolutePath() + " size=" + outFile.length());
        return 0;
    }

    public static int archiveFormats(String outPath) throws Exception {
        StringBuilder sb = new StringBuilder();
        sb.append("ARCHIVE_FORMATS_OK zip=").append(FormatDetect.ZIP_EXTS.length)
          .append(" tar=").append(FormatDetect.TAR_EXTS.length)
          .append(" unsupported=").append(FormatDetect.unsupportedExts().length).append('\n');
        sb.append("可读归档: ").append(joinExts(FormatDetect.ZIP_EXTS)).append('\n');
        sb.append("tar 家族: ").append(joinExts(FormatDetect.TAR_EXTS)).append('\n');
        sb.append("需先转换: ").append(joinExts(FormatDetect.unsupportedExts())).append('\n');
        return aiOut(sb.toString(), outPath);
    }

    private static String joinExts(String[] exts) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < exts.length; i++) {
            if (i > 0) sb.append(", ");
            sb.append(exts[i]);
        }
        return sb.toString();
    }

    public static int list(File input, String filter, int limit, String outPath) {
        if (!input.exists() && !input.isDirectory())
            return failQuiet("输入不存在: " + input.getAbsolutePath());
        try {
            Project p = Project.open(input, null);
            List<String> all = p.relFiles();
            List<String> shown = new ArrayList<String>();
            String f = filter == null ? "" : filter.toLowerCase();
            int ftype = 0;
            for (String rel : all) {
                String low = rel.toLowerCase();
                if (low.endsWith(".class")) ftype++;
                if (!f.isEmpty() && !low.contains(f)) continue;
                shown.add(rel);
            }
            int total = shown.size();
            boolean truncated = total > limit;
            StringBuilder sb = new StringBuilder();
            sb.append("LIST_OK input=").append(input.getName())
              .append(" entries=").append(total)
              .append(" classes=").append(ftype);
            if (p.singleFile) sb.append(" mode=plain-file");
            if (truncated) sb.append(" (已截断，显示前 ").append(limit).append(" 条，可加大 --limit)");
            sb.append('\n');
            int n = Math.min(total, limit);
            for (int i = 0; i < n; i++)
                sb.append(shown.get(i)).append('\n');
            emit(sb.toString(), outPath, "LIST_FAIL");
            return 0;
        } catch (Exception e) {
            System.err.println("LIST_FAIL " + e.getMessage());
            return 2;
        }
    }

    /** 全文搜索反编译源码：--search <输入> <关键字> [--regex] [--case] [--type 0-5] [--limit n] [-o 文件] */
    public static int search(File input, String keyword, boolean regex, boolean ignoreCase,
                             int typeFilter, int limit, String outPath) {
        if (!input.exists() && !input.isDirectory())
            return failQuiet("输入不存在: " + input.getAbsolutePath());
        Engine engine = pick(null);
        if (!engine.available()) return failQuiet(engine.unavailableReason());
        try {
            Project p = openProject(input, engine);
            List<SearchHit> hits = p.search(keyword, ignoreCase, regex, typeFilter, log(), null);
            int total = hits.size();
            int n = Math.min(total, Math.max(1, limit));
            StringBuilder sb = new StringBuilder();
            sb.append("SEARCH_OK keyword=").append(keyword)
              .append(" hits=").append(total);
            if (total > n) sb.append(" (已截断，显示前 ").append(n).append(" 条，可加大 --limit)");
            sb.append('\n');
            for (int i = 0; i < n; i++) {
                SearchHit h = hits.get(i);
                sb.append(h.javaRel).append(':').append(h.line);
                if (h.tag != null && !h.tag.isEmpty()) sb.append(" [").append(h.tag).append(']');
                sb.append(": ").append(h.text).append('\n');
            }
            emit(sb.toString(), outPath, "SEARCH_FAIL");
            return 0;
        } catch (Exception e) {
            System.err.println("SEARCH_FAIL " + e.getMessage());
            return 2;
        }
    }

    /** 输出单个类反编译源码：--source <输入> <类> [--engine x] [--limit 行数] [-o 文件] */
    public static int source(File input, String cls, String engineName, int maxLines, String outPath) {
        if (!input.exists() && !input.isDirectory())
            return failQuiet("输入不存在: " + input.getAbsolutePath());
        Engine engine = pick(engineName);
        if (!engine.available()) return failQuiet(engine.unavailableReason());
        try {
            Project p = openProject(input, engine);
            if (p.singleFile)
                return printPlainFile(input, maxLines, outPath);
            String rel = resolveClass(p, cls);
            if (rel == null)
                return failQuiet("找不到类: " + cls + "（可用 --search 或 --filter 先确认）");
            StringBuilder msg = new StringBuilder();
            File java = p.ensureDecompiled(rel, msg);
            if (java == null) return failQuiet(msg.toString());
            return printFile(java, maxLines, outPath,
                    "SOURCE_OK class=" + rel.substring(0, rel.length() - 6).replace('/', '.')
                            + " engine=" + engine.name());
        } catch (Exception e) {
            System.err.println("SOURCE_FAIL " + e.getMessage());
            return 2;
        }
    }

    /** 类名解析：支持 com/foo/Bar.class、com.foo.Bar、Bar（简单名兜底），含内部类归并 */
    private static String resolveClass(Project p, String cls) {
        String c = cls.trim().replace('.', '/').replace('\\', '/');
        if (!c.endsWith(".class")) c = c + ".class";
        for (String rel : p.classRels())
            if (rel.equalsIgnoreCase(c)) return rel;
        for (String rel : p.classRels())
            if (rel.toLowerCase().endsWith("/" + c.toLowerCase())) return rel;
        // 简单名兜底（精确），再前缀匹配
        String simple = c.substring(c.lastIndexOf('/') + 1);
        List<String> exact = new ArrayList<String>();
        List<String> prefix = new ArrayList<String>();
        for (String rel : p.classRels()) {
            String s = rel.substring(rel.lastIndexOf('/') + 1);
            if (s.equalsIgnoreCase(simple)) exact.add(rel);
            else if (s.toLowerCase().startsWith(simple.toLowerCase() + "$")) prefix.add(rel);
        }
        if (exact.size() == 1) return exact.get(0);
        if (exact.isEmpty() && prefix.size() == 1) return prefix.get(0);
        if (exact.size() > 1) {
            System.err.println("FAIL: 存在 " + exact.size() + " 个同名类，请用完整包路径:");
            for (String r : exact) System.err.println("  " + r);
        }
        return null;
    }

    private static int printPlainFile(File f, int maxLines, String outPath) throws Exception {
        return printFile(f, maxLines, outPath, "SOURCE_OK plain=" + f.getName());
    }

    private static int printFile(File f, int maxLines, String outPath, String header)
            throws Exception {
        StringBuilder sb = new StringBuilder();
        sb.append(header).append(" file=").append(f.getAbsolutePath()).append('\n');
        InputStream in = new FileInputStream(f);
        java.util.Scanner sc = new java.util.Scanner(in, "UTF-8");
        int shown = 0;
        try {
            while (sc.hasNextLine()) {
                if (shown >= maxLines) {
                    sb.append("… (输出已截断到 ").append(maxLines).append(" 行，可加大 --limit)\n");
                    break;
                }
                sb.append(sc.nextLine()).append('\n');
                shown++;
            }
        } finally {
            sc.close();
        }
        emit(sb.toString(), outPath, "SOURCE_FAIL");
        return 0;
    }

    /** 输出到文件（-o）或 stdout；stdout 侧超长时给出 -o 提示 */
    private static void emit(String text, String outPath, String failTag) {
        if (outPath != null) {
            try {
                write(new File(outPath), text);
                System.out.println(failTag.replace("FAIL", "OK") + " -> " + outPath);
            } catch (Exception e) {
                System.err.println(failTag + " 写文件失败: " + e.getMessage());
            }
        } else {
            System.out.print(text);
        }
    }

    /** 热修补：--patch <输入jar> [--src rel1.java,rel2.java] [-o out.jar]；不传 --src 用 GUI 编辑过的文件 */
    public static int patch(File input, String srcSpec, String engineName, File outJar) {
        if (!input.exists()) return failQuiet("输入不存在: " + input.getAbsolutePath());
        Engine engine = pick(engineName);
        if (!engine.available()) return failQuiet(engine.unavailableReason());
        try {
            Project p = openProject(input, engine);
            List<String> rels = new ArrayList<String>();
            if (srcSpec != null && !srcSpec.trim().isEmpty()) {
                for (String s : srcSpec.split(",")) {
                    s = s.trim().replace('\\', '/');
                    if (s.isEmpty()) continue;
                    if (s.endsWith(".class")) s = s.substring(0, s.length() - 6) + ".java";
                    rels.add(s);
                }
            } else {
                rels = p.editedRels();
            }
            if (rels.isEmpty())
                return failQuiet("没有要编译的源码：用 --src 指定 rel 路径（如 com/foo/Bar.java），或先在 GUI 编辑保存");
            // 先登记已编辑再反编译：全量反编译会快照这些文件、重编译后写回，手工改动不被覆盖
            for (String rel : rels) p.markEdited(rel);
            p.ensureFullDecompiled(log());
            System.out.println("热修补: " + rels.size() + " 个源码文件");
            StringBuilder msg = new StringBuilder();
            File out = outJar != null ? outJar : new File(input.getAbsolutePath());
            Recompiler.Result r = Recompiler.patchJar(p, rels, out, msg);
            if (msg.length() > 0) System.out.println("  " + msg.toString().trim());
            if (!r.ok()) {
                for (String e : r.errors) System.err.println("  " + e);
                System.err.println("PATCH_FAIL compiled=0");
                return 2;
            }
            System.out.println("PATCH_OK replaced=" + r.replaced.size()
                    + " ms=" + r.ms + " -> " + r.outJar.getAbsolutePath());
            for (String s : r.replaced) System.out.println("  " + s);
            return 0;
        } catch (Exception e) {
            System.err.println("PATCH_FAIL " + e.getMessage());
            return 2;
        }
    }

    /** 加固识别：--hardening <apk/jar> [-o 报告] */
    public static int hardening(File input, String outPath) {
        if (!input.exists()) return failQuiet("输入不存在: " + input.getAbsolutePath());
        try {
            Project p = Project.open(input, null);
            HardeningDetect.Report rep = HardeningDetect.detect(p);
            StringBuilder sb = new StringBuilder();
            sb.append("HARDENING_OK vendor=").append(rep.vendor.isEmpty() ? "未识别" : rep.vendor)
              .append(" indicators=").append(rep.indicators.size()).append('\n');
            for (String s : rep.indicators) sb.append("  特征: ").append(s).append('\n');
            sb.append("  建议: ").append(rep.advice).append('\n');
            emit(sb.toString(), outPath, "HARDENING_FAIL");
            return 0;
        } catch (Exception e) {
            System.err.println("HARDENING_FAIL " + e.getMessage());
            return 2;
        }
    }

    /** 引擎质量对拍：--bench <输入> [-o 报告] */
    public static int bench(File input, String outPath) {
        if (!input.exists()) return failQuiet("输入不存在: " + input.getAbsolutePath());
        System.out.println("对拍开始（三引擎 反编译→回编译 统计可编译率）…");
        try {
            QualityBench.Report rep = QualityBench.run(input, log());
            String text = rep.report();
            if (outPath != null) {
                write(new File(outPath), text);
            } else {
                System.out.print(text);
            }
            // v3.9.0 wxr：对拍必须能分辨“真的跑起来了”和“三个引擎全哑火”。
            // 旧逻辑无论结果如何都打 BENCH_OK 返回 0——输入是个空 zip / 损坏包时，
            // 三行全是「反编译未产出 .java」，脚本和 AI 却会当成成功。
            if (!rep.anyProduced()) {
                System.err.println("BENCH_FAIL 三个引擎均未产出 .java（输入可能不是有效包，或引擎环境不可用）");
                if (outPath != null) System.err.println("  报告已写入: " + outPath);
                return 2;
            }
            System.out.println(outPath != null ? "BENCH_OK -> " + outPath : "BENCH_OK");
            return 0;
        } catch (Exception e) {
            System.err.println("BENCH_FAIL " + e.getMessage());
            return 2;
        }
    }

    private static Engine pick(String name) {
        if ("cfr".equalsIgnoreCase(name)) return new CfrEngine();
        if ("jadx".equalsIgnoreCase(name)) return new JadxEngine();
        if ("fernflower".equalsIgnoreCase(name)) return new FernflowerEngine();
        Engine f = new FernflowerEngine();
        if (f.available()) return f;
        Engine c = new CfrEngine();
        if (c.available()) return c;
        Engine j = new JadxEngine();
        if (j.available()) return j;
        return f;
    }

    private static EngineLog log() {
        return new EngineLog() {
            public void info(String m) {
                if (m != null && !m.isEmpty()) System.out.println("  [engine] " + m);
            }
        };
    }

    private static void write(File f, String text) throws Exception {
        File parent = f.getAbsoluteFile().getParentFile();
        if (parent != null) parent.mkdirs();
        Writer w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8);
        try {
            w.write(text);
        } finally {
            w.close();
        }
    }

    public static void usage() {
        System.out.println(Config.APP_NAME + " v" + Config.VERSION + " 命令行");
        System.out.println("用法:");
        System.out.println("  --decompile <输入> -o <输出目录> [--engine fernflower|cfr|jadx]");
        System.out.println("      整包反编译（jar/war/ear/zip/apk/dex/class/目录），按包结构输出 .java");
        System.out.println("  --diff <A> <B> [-o 报告.txt]");
        System.out.println("      对比两个 jar/apk/class/目录：新增/删除类、方法/字段签名、字符串差异");
        System.out.println("  --deps <输入> [-o 报告.txt] [--entry <类#方法 描述符>] [--depth 4]");
        System.out.println("      依赖分析：包依赖、类引用、入口方法调用链");
        System.out.println("  --gradle <输入> -o <输出目录> [--engine fernflower|cfr|jadx]");
        System.out.println("      导出 Gradle 工程骨架（普通 Java / Android，自动推断常见依赖）");
        System.out.println("  --list <输入> [--filter 子串] [--limit n] [-o 文件]");
        System.out.println("      列出包内条目（文件树），可按子串过滤——AI 探路用");
        System.out.println("  --search <输入> <关键字> [--regex] [--case] [--type 0全部|1类|2方法|3字段|4字符串|5注释] [--limit n] [-o 文件]");
        System.out.println("      反编译源码全文搜索（首次搜索会先全量反编译）");
        System.out.println("  --source <输入> <类名/路径> [--engine fernflower|cfr|jadx] [--limit 行数] [-o 文件]");
        System.out.println("      单类反编译直接输出源码（支持 com.foo.Bar / com/foo/Bar.class / 简单名）");
        System.out.println("  --patch <输入jar> [--src rel1.java,rel2.java] [-o out.jar]");
        System.out.println("      热修补：把修改过的 .java 编译回 .class 重打进 jar 生成补丁包（不传 --src 用 GUI 编辑过的）");
        System.out.println("  --hardening <apk/jar> [-o 报告]");
        System.out.println("      加固厂商识别（360/腾讯乐固/梆梆/爱加密/百度/阿里等）+ 处理建议");
        System.out.println("  --bench <输入> [-o 报告]");
        System.out.println("      三引擎质量对拍：反编译→回编译，统计可编译率与耗时");
        System.out.println("  --office <docx/xlsx/pptx/odt/ods/odp/epub> [-o 文本]");
        System.out.println("      办公文档纯文本抽取：正文/表格/幻灯片/备注按可读格式输出（只读，不解压）");
        System.out.println("  --text <文本文件> [-o 文本]");
        System.out.println("      稳健读文本：UTF-8/BOM/GBK 自动识别，超大文件拒绝");
        System.out.println("  ---- v3.19.0 包内条目读写（31 种归档，含 jmod/crx 私有头）----");
        System.out.println("  --archive-list <包>[!内层...] [--filter 子串] [--limit N]");
        System.out.println("      列归档内条目（jar/war/ear/apk/aab/aar/jmod/crx/nupkg/whl/tar…）");
        System.out.println("  --archive-read <包>!<条目>");
        System.out.println("      读包内文本条目（编码自动识别）");
        System.out.println("  --archive-write <包>!<条目> --content \"文本\" | --content-file <文件> [--encoding 编码]");
        System.out.println("      原地回写：只重写目标条目，tmp + 原子替换；二进制条目会被拒绝");
        System.out.println("  --archive-export <包>!<条目> [-o 目标路径]");
        System.out.println("      导出包内任意条目到磁盘（二进制改外部工具用）");
        System.out.println("  --archive-formats");
        System.out.println("      归档格式能力清单（可读 31 种 / tar 家族 / 需先转换的格式）");
        System.out.println("  ---- v3.0.0 AI 专用任务工具（输出结构化文本，-o 可写文件）----");
        System.out.println("  --explain <输入> <类名> [-o 文件]");
        System.out.println("      类解读：声明/注解/字段/方法/外部调用/字符串常量 + 反编译源码");
        System.out.println("  --entries <输入> [-o 文件]");
        System.out.println("      入口分析：main / Spring Bean / Servlet / Android 组件 / SPI");
        System.out.println("  --usage <输入> <类/方法片段> [--limit n] [-o 文件]");
        System.out.println("      API 用法：某类/方法在包内被哪些类调用（字节码级，快）");
        System.out.println("  --strings <输入> <关键字> [--limit n] [-o 文件]");
        System.out.println("      字符串引用：关键字出现在哪些类的字符串常量里");
        System.out.println("  --hints <输入> [-o 文件]");
        System.out.println("      安全线索：硬编码 URL/口令字面量/加密 API/反射/动态加载/命令执行");
        System.out.println("  --audit <输入> [--md] [-o 文件] [--fail-on critical|high|medium|low]");
        System.out.println("  --verbose | -v        打开诊断日志（写 stderr，不污染 stdout 的 JSON 输出）");
        System.out.println("  --quiet   | -q        只输出错误日志");
        System.out.println("      一键安全审计：14 类规则 + 证据（脱敏）+ 修复建议 + 0~100 评分；");
        System.out.println("      默认输出 JSON，--md 输出 Markdown 报告；--fail-on 命中即退出码 3（CI 卡门禁用）");
        System.out.println("  --bytecode <输入> <类名> [-o 文件]");
        System.out.println("      字节码视图（javap -p -c，需要 JDK 环境）");
        System.out.println("  ---- 通用 ----");
        System.out.println("  --refresh   丢弃反编译缓存强制重编（默认复用上次产物，重复搜索/读源码秒开）");
        System.out.println("  --version / --help");
    }
}
