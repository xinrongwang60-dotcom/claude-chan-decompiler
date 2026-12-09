/**
 * AiBridge —— AI 工具桥协议与调用
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import cn.wxr.decompiler.engine.EngineLog;

import java.io.File;
import java.util.List;
import java.util.Map;

/**
 * v3.1.0 AI 对话框工具桥（wxr）：把本工具的分析/操作能力暴露给对话 AI。
 *
 * 权限两档（Config.aiScope，用户可随时切换）：
 *   tool（默认）= 仅本工具的只读分析操作（清单/入口/类解读/源码/搜索/API/字符串/安全/字节码/APK 信息/文件读取）；
 *   full        = 追加写操作：全量反编译、Gradle 工程导出、热修补打补丁（均在 .claude-chan 历史库保护下执行）。
 *
 * 协议：AI 在回复中用一行 <tool>{"name":"...","args":{...}}</tool> 发起一次工具调用，
 * 对话框解析后调用 exec()，把结果以 TOOL_RESULT 消息回喂给 AI（最多自动执行 6 轮防循环）。
 *
 * 输出统一截断 48KB（AiTools 同款），防撑爆上下文。
 */
public final class AiBridge {
    private AiBridge() {
    }

    private static final int MAX_OUT = 48000;

    public static boolean fullScope() {
        return "full".equals(Config.get().aiScope);
    }

    /** 给 system prompt 的工具目录（权限档不同内容不同） */
    public static String catalog() {
        return catalog(fullScope());
    }

    /**
     * v3.8.0 wxr：按指定权限档生成工具目录。
     * Vue 前端每次请求都可能带自己的权限档（不再依赖全局 Config.aiScope）。
     */
    public static String catalog(boolean full) {
        StringBuilder sb = new StringBuilder();
        sb.append("可用工具（调用格式：<tool>{\"name\":\"工具名\",\"args\":{参数}}</tool>，一行一个调用；")
          .append("无需调用时正常回答即可）：\n");
        sb.append("  list_entries {}                          列出包内全部条目\n");
        sb.append("  find_entries {}                          入口分析（main/Spring/Servlet/Android/SPI）\n");
        sb.append("  explain_class {class:com.foo.Bar}        类解读（声明/方法/外部调用/字符串常量/源码）\n");
        sb.append("  read_source {class:com.foo.Bar}          单类反编译完整源码\n");
        sb.append("  search_code {keyword:xxx, limit:30}      反编译源码全文搜索\n");
        sb.append("  api_usage {pattern:com/foo/Bar, limit:20} API 调用点定位（字节码级）\n");
        sb.append("  string_refs {keyword:xxx, limit:20}      字符串常量引用定位\n");
        sb.append("  security_hints {}                        安全线索（硬编码 URL/密钥/反射/命令执行）\n");
        sb.append("  audit {format:md|json}                   一键安全审计（14 类规则 + 证据 + 评分 + 修复建议）\n");
        sb.append("  bytecode_view {class:com.foo.Bar}        javap -p -c 字节码视图\n");
        sb.append("  apk_info {}                              APK 信息（权限/组件/签名摘要）\n");
        sb.append("  read_file {path:D:\\a\\b.txt, maxKB:100}   读本地文本文件\n");
        sb.append("  read_office_document {path:D:\\a\\b.docx}  抽 Office/ODF 文档文本（只读）\n");
        sb.append("  read_text_file {path:D:\\a\\b.txt}         稳健读文本（UTF-8/BOM/GBK）\n");
        sb.append("  list_files {path:D:\\dir}                 列本地目录\n");
        sb.append("  archive_list {path:D:\\a.jar, filter:conf} 列归档内条目（jar/war/apk/aab/jmod/crx…31 种）\n");
        sb.append("  archive_read {path:D:\\a.jar, entry:conf/app.properties} 读归档内文本条目\n");
        sb.append("  archive_export {path:D:\\a.jar, entry:a/b/C.class, dest:D:\\C.class} 导出条目到磁盘\n");
        sb.append("  archive_formats {}                       列出可读/需转换的归档格式清单\n");
        if (full) {
            sb.append("【完全权限】以下写操作可用：\n");
            sb.append("  decompile_all {}                         全量反编译当前包（返回输出目录）\n");
            sb.append("  export_gradle {dir:D:\\out}               导出 Gradle 工程\n");
            sb.append("  patch_jar {src:[com/foo/A.java,...]}     把已编辑源码编译回打进 <原名>_patched.jar\n");
            sb.append("  archive_write {path:D:\\a.jar, entry:conf/app.properties, text:...} 原地回写归档内文本条目\n");
        } else {
            sb.append("【当前权限=仅本工具只读】写操作（全量反编译/导出工程/打补丁/回写包内条目）不可用。\n");
        }
        sb.append("所有 {input} 类参数均作用于当前目标文件，无需传。结果以 TOOL_RESULT 回喂。\n");
        return sb.toString();
    }

    /**
     * 执行一次工具调用。失败/越权返回 "FAIL: ..."，AI 可读。
     *
     * @param input 当前目标文件（GUI 里用户选择的 jar/apk/文件）
     * @param name  工具名
     * @param args  参数表（MiniJson.parse 出来的 Map）
     */
    public static String exec(File input, String name, Map<String, Object> args) {
        return exec(input, name, args, fullScope());
    }

    /**
     * v3.8.0 wxr：按指定权限档执行一次工具调用。
     * Vue 前端每次请求自带权限档时走这个重载，不污染全局 Config.aiScope。
     */
    public static String exec(File input, String name, Map<String, Object> args, boolean full) {
        long t0 = System.currentTimeMillis();
        try {
            String out = doExec(input, name, args, full);
            String tail = "  [" + (System.currentTimeMillis() - t0) + "ms]";
            if (out == null) out = "OK（无输出）";
            return truncate(out + tail);
        } catch (Exception e) {
            return truncate("FAIL " + name + ": " + e.getMessage());
        }
    }

    private static String doExec(File input, String name, Map<String, Object> args, boolean full) throws Exception {
        if (name == null) return "FAIL: 工具名为空";
        name = name.trim();
        String cls = argStr(args, "class");
        String kw = argStr(args, "keyword");
        int limit = argInt(args, "limit", 20);
        // 只读工具（tool 档即可用）
        if ("list_entries".equals(name))    return AiTools.listEntries(input);
        if ("find_entries".equals(name))    return AiTools.findEntries(input);
        if ("explain_class".equals(name))   return AiTools.explainClass(input, cls);
        if ("read_source".equals(name))     return AiTools.readSource(input, cls);
        if ("search_code".equals(name))     return AiTools.searchCode(input, kw, limit);
        if ("api_usage".equals(name))       return AiTools.apiUsage(input, argStr(args, "pattern"), limit);
        if ("string_refs".equals(name))     return AiTools.stringRefs(input, kw, limit);
        if ("security_hints".equals(name))  return AiTools.securityHints(input);
        if ("audit".equals(name)) {
            SecurityAudit.Report rep = SecurityAudit.run(input);
            String fmt = argStr(args, "format");
            return "json".equalsIgnoreCase(fmt) ? Json.write(rep.toMap()) : rep.toMarkdown();
        }
        if ("bytecode_view".equals(name))   return AiTools.bytecodeView(input, cls);
        if ("apk_info".equals(name))        return ApkInfo.parse(input).brief();
        if ("read_file".equals(name))       return readFile(new File(argStr(args, "path")), argInt(args, "maxKB", 100));
        if ("read_office_document".equals(name))
            return OfficeText.extract(new File(argStr(args, "path")));
        if ("read_text_file".equals(name))
            return TextFile.read(new File(argStr(args, "path")));
        if ("list_files".equals(name))      return listFiles(new File(argStr(args, "path")));
        // v3.19.0：包内条目（归档覆盖 31 种格式，含 jmod / crx 私有头）
        if ("archive_list".equals(name))
            return archiveListText(archiveTarget(input, args), argStrList(args, "chain"),
                    argStr(args, "filter"), argInt(args, "limit", 200));
        if ("archive_read".equals(name))
            return archiveReadText(archiveTarget(input, args), argStrList(args, "chain"),
                    argStr(args, "entry"));
        if ("archive_export".equals(name))
            return archiveExportFile(archiveTarget(input, args), argStrList(args, "chain"),
                    argStr(args, "entry"), argStr(args, "dest"));
        if ("archive_formats".equals(name)) return archiveFormatsText();
        // 写操作（仅 full 档）
        if (full) {
            if ("decompile_all".equals(name)) {
                Project p = Project.open(input, null);
                StringBuilder msg = new StringBuilder();
                p.ensureFullDecompiled(newLog(msg));
                return "DECOMPILED_OK\n输出目录: " + p.decompiledDir.getAbsolutePath()
                        + "\n源码数: " + countJava(p.decompiledDir) + "\n" + msg;
            }
            if ("export_gradle".equals(name)) {
                Project p = Project.open(input, null);
                StringBuilder msg = new StringBuilder();
                p.ensureFullDecompiled(newLog(msg));
                File target = new File(argStr(args, "dir"));
                GradleExporter.Result r = GradleExporter.export(p, target, newLog(msg));
                return "GRADLE_OK\n工程目录: " + target.getAbsolutePath()
                        + "\n推断依赖: " + r.deps + "\n文件数: " + countJava(target);
            }
            if ("archive_write".equals(name))
                return archiveWriteText(archiveTarget(input, args), argStrList(args, "chain"),
                        argStr(args, "entry"), argStr(args, "text"), argStr(args, "encoding"));
            if ("patch_jar".equals(name)) {
                Project p = Project.open(input, null);
                List<String> srcs = argStrList(args, "src");
                List<String> edited = p.editedRels();
                if (srcs != null && !srcs.isEmpty()) edited = srcs;
                if (edited.isEmpty()) return "FAIL: 没有已编辑的源码（也没有显式传 src 列表）";
                File out = new File(input.getParentFile(),
                        input.getName().replaceFirst("\\.[^.]+$", "") + "_patched.jar");
                StringBuilder msg = new StringBuilder();
                Recompiler.Result r = Recompiler.patchJar(p, edited, out, msg);
                return r.ok() ? "PATCH_OK\n补丁: " + out.getAbsolutePath()
                        + "\n替换: " + r.replaced + "\n" + msg
                        : "FAIL: 补丁失败\n编译错误:\n" + join(r.errors) + "\n" + msg;
            }
        }
        return "FAIL: 未知工具或权限不足: " + name + (full ? "" : "（当前为只读权限档）");
    }

    // ---------- 参数助手 ----------

    /** 静默日志：内容同时进 msg 供回喂 AI */
    static EngineLog newLog(final StringBuilder msg) {
        return new EngineLog() {
            public void info(String m) {
                if (m != null && !m.isEmpty() && msg.length() < 4000) msg.append(m).append('\n');
            }
        };
    }

    static String argStr(Map<String, Object> args, String key) {
        if (args == null) return "";
        Object v = args.get(key);
        return v == null ? "" : String.valueOf(v);
    }

    static int argInt(Map<String, Object> args, String key, int def) {
        if (args == null) return def;
        Object v = args.get(key);
        if (v instanceof Number) return ((Number) v).intValue();
        try {
            return Integer.parseInt(String.valueOf(v).trim());
        } catch (Exception e) {
            return def;
        }
    }

    @SuppressWarnings("unchecked")
    static List<String> argStrList(Map<String, Object> args, String key) {
        if (args == null) return null;
        Object v = args.get(key);
        if (v instanceof List) return (List<String>) v;
        if (v instanceof String && !((String) v).trim().isEmpty()) {
            return java.util.Arrays.asList(((String) v).split("[;,\\s]+"));
        }
        return null;
    }

    /* ==================== v3.19.0：包内条目（CLI / AI / MCP 同一套语义） ==================== */

    /** 归档工具的目标文件：优先 args.path，缺省用当前工程文件。 */
    private static File archiveTarget(File input, Map<String, Object> args) {
        String p = argStr(args, "path");
        return (p == null || p.trim().isEmpty()) ? input : new File(p.trim());
    }

    /** 统一前置校验；返回 null 表示可继续。 */
    private static String archiveBad(File f) {
        if (f == null) return "FAIL 没有可操作的文件";
        if (!f.exists()) return "FAIL 输入不存在: " + f.getAbsolutePath();
        if (ArchiveBrowser.canOpen(f)) return null;
        String why = ArchiveBrowser.unsupportedReason(f.getName());
        return "FAIL " + (why != null ? why : "不是可读的归档: " + f.getName());
    }

    private static String archiveListText(File f, List<String> chain, String filter, int limit)
            throws Exception {
        String bad = archiveBad(f);
        if (bad != null) return bad;
        Map<String, Object> r = ArchiveBrowser.list(f, chain);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> entries = (List<Map<String, Object>>) r.get("entries");
        String kw = filter == null ? "" : filter.toLowerCase();
        StringBuilder sb = new StringBuilder();
        int total = 0;
        int shown = 0;
        for (Map<String, Object> e : entries) {
            String path = String.valueOf(e.get("path"));
            if (!kw.isEmpty() && !path.toLowerCase().contains(kw)) continue;
            total++;
            if (shown >= limit) continue;
            sb.append(Boolean.TRUE.equals(e.get("dir")) ? "d " : "- ")
              .append(path).append('\t').append(e.get("size")).append('\n');
            shown++;
        }
        return "ARCHIVE_LIST_OK input=" + f.getName() + " entries=" + total
                + " truncated=" + (total > shown)
                + (chain == null || chain.isEmpty() ? "" : " chain=" + chain) + "\n" + sb;
    }

    private static String archiveReadText(File f, List<String> chain, String entry) throws Exception {
        String bad = archiveBad(f);
        if (bad != null) return bad;
        if (entry == null || entry.trim().isEmpty()) return "FAIL 缺少 entry（包内条目路径）";
        Map<String, Object> r = ArchiveBrowser.readText(f, chain, entry.trim());
        return "ARCHIVE_READ_OK entry=" + entry + " encoding=" + r.get("encoding")
                + " size=" + r.get("size") + "\n" + r.get("text");
    }

    private static String archiveWriteText(File f, List<String> chain, String entry,
                                           String text, String encoding) throws Exception {
        String bad = archiveBad(f);
        if (bad != null) return bad;
        if (entry == null || entry.trim().isEmpty()) return "FAIL 缺少 entry（包内条目路径）";
        if (text == null) return "FAIL 缺少 text（要写入的文本内容）";
        if (chain != null && !chain.isEmpty())
            return "FAIL 嵌套压缩包暂不支持回写（chain=" + chain + "），请先 archive_export 导出内层包单独修改";
        Map<String, Object> r = ArchiveBrowser.writeText(f, chain, entry.trim(), text, encoding);
        return "ARCHIVE_WRITE_OK entry=" + entry + " size=" + r.get("size")
                + " encoding=" + r.get("encoding") + " totalEntries=" + r.get("totalEntries")
                + "\n注意：改动后该包的签名会失效（格式决定，任何工具都一样）";
    }

    private static String archiveExportFile(File f, List<String> chain, String entry, String dest)
            throws Exception {
        String bad = archiveBad(f);
        if (bad != null) return bad;
        if (entry == null || entry.trim().isEmpty()) return "FAIL 缺少 entry（包内条目路径）";
        File target = (dest == null || dest.trim().isEmpty())
                ? new File(new File(entry).getName())
                : new File(dest.trim());
        File out = ArchiveBrowser.exportEntry(f, chain, entry.trim(), target);
        return "ARCHIVE_EXPORT_OK " + out.getAbsolutePath() + " size=" + out.length();
    }

    private static String archiveFormatsText() {
        return "ARCHIVE_FORMATS_OK zip=" + FormatDetect.ZIP_EXTS.length
                + " tar=" + FormatDetect.TAR_EXTS.length
                + " unsupported=" + FormatDetect.unsupportedExts().length
                + "\n可读归档: " + String.join(", ", FormatDetect.ZIP_EXTS)
                + "\ntar 家族: " + String.join(", ", FormatDetect.TAR_EXTS)
                + "\n需先转换: " + String.join(", ", FormatDetect.unsupportedExts());
    }

    private static String readFile(File f, int maxKB) throws Exception {
        if (!f.isFile()) return "FAIL: 文件不存在 " + f.getAbsolutePath();
        String t = TextLoader.readText(f, maxKB * 1024L, null);
        if (t == null) return "FAIL: 二进制文件或读取失败 " + f.getAbsolutePath();
        return "FILE " + f.getAbsolutePath() + " (" + t.length() + " chars)\n" + t;
    }

    private static String listFiles(File d) {
        if (!d.isDirectory()) return "FAIL: 目录不存在 " + d.getAbsolutePath();
        File[] kids = d.listFiles();
        if (kids == null) return "FAIL: 无法读取目录";
        StringBuilder sb = new StringBuilder("DIR ").append(d.getAbsolutePath()).append(" (").append(kids.length).append(")\n");
        int shown = 0;
        for (File f : kids) {
            if (shown++ >= 500) {
                sb.append("  ... 其余略\n");
                break;
            }
            sb.append(f.isDirectory() ? "[D] " : "[F] ").append(f.getName())
                    .append(f.isFile() ? "  " + f.length() + "B" : "").append('\n');
        }
        return sb.toString();
    }

    private static int countJava(File dir) {
        int n = 0;
        List<File> stack = new java.util.ArrayList<File>();
        stack.add(dir);
        while (!stack.isEmpty()) {
            File d = stack.remove(stack.size() - 1);
            File[] kids = d.listFiles();
            if (kids == null) continue;
            for (File f : kids) {
                if (f.isDirectory()) stack.add(f);
                else if (f.getName().endsWith(".java")) n++;
            }
        }
        return n;
    }

    private static String join(List<String> l) {
        if (l == null || l.isEmpty()) return "（无）";
        StringBuilder sb = new StringBuilder();
        for (String s : l) sb.append("  ").append(s).append('\n');
        return sb.toString();
    }

    private static String truncate(String s) {
        if (s.length() > MAX_OUT) return s.substring(0, MAX_OUT) + "\n... [输出截断，共 " + s.length() + " 字符]";
        return s;
    }
}
