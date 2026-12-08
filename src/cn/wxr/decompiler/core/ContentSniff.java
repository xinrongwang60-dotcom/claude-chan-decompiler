/**
 * ContentSniff —— 无扩展名 / 生僻扩展名文件的内容识别（v3.10.2）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 *
 * 目标：用户打开「没有任何格式」的文件时，也能按内容判断它是不是文本，
 * 并给出与前端 Monaco 对齐的语言 ID（xml/json/python/java/...），直接高亮。
 *
 * 设计约束：
 * - 只读文件头 64KB，大文件不会卡；
 * - 不依赖扩展名（扩展名只作为调用方快速分流的参考）；
 * - 二进制（NUL / 控制字符过多 / 已知 magic）要明确拒绝，避免把 class/zip 当文本打开。
 */
package cn.wxr.decompiler.core;

import java.io.File;
import java.util.Locale;
import java.util.regex.Pattern;

public final class ContentSniff {
    /** 内容嗅探只扫头部，避免大文件打开时卡顿。 */
    public static final int HEAD_LIMIT = 64 * 1024;

    public static final class Result {
        public final boolean binary;
        /** text | binary | archive | class | dex | pdf */
        public final String kind;
        /** Monaco 语言 ID；无法识别时为 plaintext */
        public final String lang;
        /** 人类可读标签，用于界面提示 */
        public final String label;
        /** 探测到的编码 */
        public final String encoding;
        /** 0-100，越高越可信 */
        public final int confidence;

        Result(boolean binary, String kind, String lang, String label, String encoding, int confidence) {
            this.binary = binary;
            this.kind = kind;
            this.lang = lang;
            this.label = label;
            this.encoding = encoding;
            this.confidence = confidence;
        }

        public boolean isText() {
            return !binary;
        }
    }

    private static final class Lang {
        final String id;
        final String label;
        final int confidence;

        Lang(String id, String label, int confidence) {
            this.id = id;
            this.label = label;
            this.confidence = confidence;
        }
    }

    private static Lang lang(String id, String label, int confidence) {
        return new Lang(id, label, confidence);
    }

    private static final Pattern JAVA_PKG = Pattern.compile("(?m)^\\s*package\\s+[\\w.]+\\s*;");
    private static final Pattern JAVA_CLASS = Pattern.compile("(?m)^\\s*(public\\s+)?(final\\s+|abstract\\s+)?(class|interface|enum)\\s+\\w+");
    private static final Pattern GO = Pattern.compile("(?m)^\\s*(package\\s+\\w+\\s*$|func\\s+\\w+\\s*\\(|import\\s+\\()");
    private static final Pattern RUST = Pattern.compile("(?m)^\\s*(fn\\s+\\w+\\s*\\(|use\\s+std::|let\\s+mut\\s+)");
    private static final Pattern CSHARP = Pattern.compile("(?m)^\\s*(using\\s+[\\w.]+\\s*;|namespace\\s+[\\w.]+\\s*\\{)");
    private static final Pattern CPP_MAIN = Pattern.compile("(?m)^\\s*int\\s+main\\s*\\(");
    private static final Pattern TS_IFACE = Pattern.compile("(?m)^\\s*(export\\s+)?interface\\s+\\w+");
    private static final Pattern TS_TYPE = Pattern.compile("(?m)^\\s*(export\\s+)?type\\s+\\w+\\s*=");
    private static final Pattern PY_DEF = Pattern.compile("(?m)^\\s*(async\\s+)?def\\s+\\w+\\s*\\(");
    private static final Pattern SH = Pattern.compile("(?m)^\\s*(set\\s+-e|export\\s+\\w+=|if\\s+\\[|for\\s+\\w+\\s+in\\s)");
    private static final Pattern SQL = Pattern.compile("(?is)^\\s*(select\\s+.+\\s+from\\s+|insert\\s+into\\s+|update\\s+\\w+\\s+set\\s+|delete\\s+from\\s+|create\\s+(table|view|index)\\s+|alter\\s+table\\s+|drop\\s+(table|view)\\s+)");
    private static final Pattern CSS = Pattern.compile("(?s)^[^{}]+\\{[^{}]*(:|;)[^{}]*\\}");
    private static final Pattern YAML = Pattern.compile("(?m)^\\s*[\\w-][\\w .-]*:\\s*[^=;{}]+$");
    private static final Pattern DOCKER = Pattern.compile("(?m)^\\s*(FROM|RUN|COPY|ADD|WORKDIR|EXPOSE|ENTRYPOINT|CMD)\\s+");
    private static final Pattern MD = Pattern.compile("(?m)^\\s*(#{1,6}\\s+\\S|[-*+]\\s+\\S|\\d+\\.\\s+\\S|```|\\|.*\\|)");
    private static final Pattern PROTO = Pattern.compile("(?m)^\\s*(syntax\\s*=\\s*\"proto[23]\"|message\\s+\\w+\\s*\\{)");
    private static final Pattern GQL = Pattern.compile("(?m)^\\s*(query|mutation|subscription|type|schema)\\s+\\w*\\s*\\{");
    private static final Pattern HCL = Pattern.compile("(?m)^\\s*(resource|variable|provider|module|data)\\s+\"[^\"]+\"\\s*\\{");
    private static final Pattern RUBY_DEF = Pattern.compile("(?m)^\\s*def\\s+\\w+.*$");
    private static final Pattern PROP_LINE = Pattern.compile("^[#!;].*$|^\\[[^\\]]+\\]$|^[\\w.\\-/]+\\s*[=:]\\s*.*$");

    private ContentSniff() {
    }

    /** 按文件内容识别；不传扩展名也能用。 */
    public static Result sniff(File f) {
        if (f == null || !f.isFile()) {
            return new Result(true, "binary", "plaintext", "文件不存在", "UTF-8", 0);
        }

        // 已知二进制容器先挡住，别把 class/zip/pdf 当文本读
        FormatDetect.Info fmt = FormatDetect.detect(f);
        if (fmt.kind == FormatDetect.Kind.CLASS)
            return new Result(true, "class", "plaintext", "Java class 字节码", "binary", 100);
        if (fmt.kind == FormatDetect.Kind.DEX)
            return new Result(true, "dex", "plaintext", "Android dex", "binary", 100);
        if (fmt.archive)
            return new Result(true, "archive", "plaintext", fmt.label, "binary", 100);
        if (fmt.kind == FormatDetect.Kind.SEVENZ || fmt.kind == FormatDetect.Kind.RAR)
            return new Result(true, "archive", "plaintext", fmt.label, "binary", 100);

        byte[] head = TextLoader.head(f, HEAD_LIMIT);
        if (head.length == 0)
            return new Result(false, "text", "plaintext", "空文件", "UTF-8", 50);

        if (isPdfHead(head))
            return new Result(true, "pdf", "plaintext", "PDF 文档", "binary", 100);

        byte[] probe = head.length > 8192 ? java.util.Arrays.copyOf(head, 8192) : head;
        int bad = 0;
        for (byte value : probe) {
            int c = value & 0xFF;
            if (c == 0)
                return new Result(true, "binary", "plaintext", "二进制文件", "binary", 100);
            if (c < 0x09 || (c > 0x0D && c < 0x20) || c == 0x7F) bad++;
        }
        if (bad * 100 > probe.length * 5)
            return new Result(true, "binary", "plaintext", "二进制文件", "binary", 95);

        String enc = TextLoader.detectEncoding(head);
        String text = TextLoader.decode(head, enc);
        Lang detected = detectLang(text);
        return new Result(false, "text", detected.id, detected.label, enc, detected.confidence);
    }

    /** 纯文本内容识别，供压缩包内条目与前端镜像逻辑对齐使用。 */
    public static Result sniffText(String text) {
        Lang detected = detectLang(text);
        return new Result(false, "text", detected.id, detected.label, "UTF-8", detected.confidence);
    }

    private static boolean isPdfHead(byte[] b) {
        return b.length >= 5 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F' && b[4] == '-';
    }

    private static Lang detectLang(String raw) {
        String t = raw == null ? "" : raw;
        String head = t.length() > HEAD_LIMIT ? t.substring(0, HEAD_LIMIT) : t;
        String s = head.trim();
        if (s.isEmpty()) return lang("plaintext", "纯文本", 40);
        String low = s.toLowerCase(Locale.ROOT);

        // Shebang 是最强信号：无扩展名脚本几乎不会认错
        if (low.startsWith("#!")) {
            String first = low.split("\\r?\\n", 2)[0];
            if (first.contains("python")) return lang("python", "Python", 98);
            if (first.contains("node") || first.contains("/js") || first.contains("deno")) return lang("javascript", "JavaScript", 98);
            if (first.contains("ruby")) return lang("ruby", "Ruby", 98);
            if (first.contains("perl")) return lang("perl", "Perl", 98);
            if (first.contains("php")) return lang("php", "PHP", 98);
            if (first.contains("lua")) return lang("lua", "Lua", 98);
            if (first.contains("pwsh") || first.contains("powershell")) return lang("powershell", "PowerShell", 98);
            return lang("shell", "Shell", 92);
        }

        // 标记语言：HTML 必须在 XML 前面（HTML 里也会有 xmlns）
        if (low.contains("<!doctype html") || low.startsWith("<html")
                || (low.contains("<html") && low.contains("</html>"))
                || low.contains("<head>") || low.contains("<body>"))
            return lang("html", "HTML", 92);
        if (low.startsWith("<?xml") || low.startsWith("<svg") || low.contains("xmlns:")
                || low.startsWith("<manifest") || low.startsWith("<project")
                || low.startsWith("<configuration") || low.startsWith("<beans"))
            return lang("xml", "XML", 94);

        if (low.contains("<?php")) return lang("php", "PHP", 98);
        if ((s.charAt(0) == '{' || s.charAt(0) == '[')
                && (head.contains("\":") || head.contains("':"))
                && (s.endsWith("}") || s.endsWith("]")))
            return lang("json", "JSON", 92);

        if (GO.matcher(head).find()) return lang("go", "Go", 85);
        if (RUST.matcher(head).find()) return lang("rust", "Rust", 85);
        if (CSHARP.matcher(head).find()) return lang("csharp", "C#", 84);
        if (low.startsWith("#include") || low.startsWith("#define") || CPP_MAIN.matcher(head).find())
            return lang("cpp", "C/C++", 88);

        if (JAVA_PKG.matcher(head).find() || JAVA_CLASS.matcher(head).find()
                || low.contains("@override") || low.contains("import java."))
            return lang("java", "Java", 90);

        if (TS_IFACE.matcher(head).find() || TS_TYPE.matcher(head).find()
                || low.contains("import type") || low.contains(": string"))
            return lang("typescript", "TypeScript", 76);
        if (low.contains("const ") || low.contains("let ") || low.contains("=>")
                || low.contains("function(") || low.contains("require(")
                || low.contains("export default"))
            return lang("javascript", "JavaScript", 72);

        if (PY_DEF.matcher(head).find() || low.startsWith("import ")
                || (low.startsWith("from ") && low.contains(" import "))
                || low.contains("if __name__"))
            return lang("python", "Python", 88);

        if (SH.matcher(head).find()) return lang("shell", "Shell", 75);
        // v3.10.3：不能只凭开头的 $ 就判 PowerShell——SCSS 的 $var: red; 会被误判。
        // 必须出现 PowerShell 专有语法才算数。
        if (low.contains("write-host") || low.contains("param(")
                || low.contains("$_") || low.contains("$env:") || low.contains("get-")
                || low.contains("set-") || low.contains("new-object"))
            return lang("powershell", "PowerShell", 78);
        if (SQL.matcher(head).find()) return lang("sql", "SQL", 90);
        // SCSS/LESS 变量语法要在通用 CSS 之前判，否则会被当成普通 CSS（或上面的 PowerShell）
        if (low.startsWith("$") && low.contains(":") && CSS.matcher(head).find())
            return lang("scss", "SCSS", 80);
        if (low.startsWith("@") && low.contains(":") && CSS.matcher(head).find())
            return lang("less", "LESS", 78);
        if (CSS.matcher(head).find()) return lang("css", "CSS", 78);

        if (PROTO.matcher(head).find()) return lang("protobuf", "Protocol Buffers", 92);
        if (GQL.matcher(head).find()) return lang("graphql", "GraphQL", 88);
        if (HCL.matcher(head).find()) return lang("hcl", "HCL / Terraform", 90);
        if (DOCKER.matcher(head).find()) return lang("dockerfile", "Dockerfile", 92);

        if (low.startsWith("---") || YAML.matcher(head).find()) return lang("yaml", "YAML", 74);
        if (looksProperties(head)) return lang("ini", "INI / Properties", 72);
        if (MD.matcher(head).find()) return lang("markdown", "Markdown", 68);
        if (low.startsWith("require '") || low.startsWith("puts ") || RUBY_DEF.matcher(head).find())
            return lang("ruby", "Ruby", 70);
        if (low.startsWith("use strict;") || low.contains("my $")) return lang("perl", "Perl", 74);
        if (low.startsWith("local ") || (low.contains("function ") && low.contains("end")))
            return lang("lua", "Lua", 70);

        return lang("plaintext", "纯文本", 35);
    }

    /** 所有有效行都像注释 / 节名 / key=value 时，才判成 INI/Properties。 */
    private static boolean looksProperties(String head) {
        boolean any = false;
        int lines = 0;
        for (String line : head.split("\\r?\\n", 41)) {
            String s = line.trim();
            if (s.isEmpty()) continue;
            if (++lines > 40) break;
            any = true;
            if (!PROP_LINE.matcher(s).matches()) return false;
        }
        return any;
    }
}
