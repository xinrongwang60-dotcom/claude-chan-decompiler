/**
 * Syntax —— 多语言语法模式识别与配色映射
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.ui;

import javax.swing.text.MutableAttributeSet;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import java.awt.Color;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 多语言语法着色：Java/C 系/XML/HTML/JSON/Properties/YML/SQL/JS/CSS/Markdown/Shell 等。
 * v3.4.1（wxr 2026-12-04）：HTML 从 XML 拆出独立模式；新增 sniff() 内容特征兜底识别，
 * 无扩展名/生僻扩展名的文件也能高亮分色。
 */
final class Syntax {
    enum Mode {JAVA, HTML, XML, JSON, PROP, SQL, CLIKE, CSS, MD, SH, PLAIN}

    private static final Set<String> KW_JAVA = new HashSet<String>(Arrays.asList(
            "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const",
            "continue", "default", "do", "double", "else", "enum", "extends", "final", "finally", "float",
            "for", "goto", "if", "implements", "import", "instanceof", "int", "interface", "long", "native",
            "new", "package", "private", "protected", "public", "return", "short", "static", "strictfp",
            "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try", "void",
            "volatile", "while", "true", "false", "null", "var", "record"));

    private static final Set<String> KW_C = new HashSet<String>(Arrays.asList(
            "function", "let", "const", "def", "elif", "lambda", "async", "await", "yield", "struct",
            "enum", "typedef", "namespace", "using", "template", "typename", "public", "private",
            "protected", "virtual", "override", "final", "class", "interface", "import", "from", "export",
            "extends", "implements", "return", "if", "else", "for", "while", "switch", "case", "default",
            "break", "continue", "new", "delete", "try", "catch", "finally", "throw", "typeof", "instanceof",
            "this", "self", "super", "null", "nil", "true", "false", "void", "int", "long", "float",
            "double", "char", "bool", "boolean", "string", "str", "list", "dict", "map", "set", "array",
            "fn", "func", "impl", "trait", "mut", "match", "object", "val", "when", "with", "as", "is",
            "in", "of", "not", "and", "or", "pass", "raise", "global", "nonlocal", "del", "from"));

    private static final Set<String> KW_SQL = new HashSet<String>(Arrays.asList(
            "select", "from", "where", "insert", "into", "values", "update", "set", "delete",
            "create", "table", "alter", "drop", "add", "column", "constraint", "primary", "key",
            "foreign", "references", "index", "view", "join", "inner", "left", "right", "full",
            "outer", "on", "group", "order", "by", "having", "limit", "offset", "union", "all",
            "distinct", "as", "and", "or", "not", "in", "is", "null", "between", "like", "exists",
            "case", "when", "then", "else", "end", "begin", "commit", "rollback", "grant", "revoke",
            "count", "sum", "avg", "min", "max", "desc", "asc", "truncate", "if", "exists", "default",
            "unique", "check", "cascade"));

    private static final Set<String> KW_SH = new HashSet<String>(Arrays.asList(
            "if", "then", "else", "elif", "fi", "for", "while", "until", "do", "done", "case", "esac",
            "function", "return", "export", "local", "set", "unset", "shift", "exit", "echo", "call",
            "goto", "rem", "not", "defined", "exist", "errorlevel"));

    // 颜色序：0 关键字 1 字符串 2 注释 3 数字 4 元(注解/标签/属性名) 5 普通
    private static final Color[] LIGHT = {
            new Color(0x00, 0x33, 0xB3), new Color(0x06, 0x7D, 0x17), new Color(0x8C, 0x8C, 0x8C),
            new Color(0x17, 0x50, 0xEB), new Color(0x9E, 0x88, 0x0D), new Color(0x1B, 0x1B, 0x1B),
    };
    private static final Color[] DARK = {
            new Color(0x56, 0x9C, 0xD6), new Color(0xCE, 0x91, 0x78), new Color(0x6A, 0x99, 0x55),
            new Color(0xB5, 0xCE, 0xA8), new Color(0xDC, 0xDC, 0xAA), new Color(0xD4, 0xD4, 0xD4),
    };

    private static final int F_DOTALL = Pattern.DOTALL;
    private static final int F_MULTI = Pattern.MULTILINE;

    private static final Pattern P_C = Pattern.compile(
            "//[^\n]*|/\\*.*?\\*/|\"(?:\\\\.|[^\"\\\\\n])*\"|'(?:\\\\.|[^'\\\\\n])*'|@\\w+"
            + "|\\b\\d[\\w.]*\\b|[A-Za-z_$][\\w$]*", F_DOTALL);
    private static final Pattern P_XML = Pattern.compile(
            "<!--.*?-->|<!\\[CDATA\\[.*?\\]\\]>|\"[^\"]*\"|'[^']*'|</?[\\w:.-]+|/??>|[\\w:.-]+(?==\\s)", F_DOTALL);
    private static final Pattern P_JSON = Pattern.compile(
            "\"(?:\\\\.|[^\"\\\\])*\"|-?\\b\\d[\\d.eE+\\-]*\\b|\\b(?:true|false|null)\\b");
    private static final Pattern P_PROP = Pattern.compile(
            "^[ \\t]*[#;!].*$|^[ \\t]*\\[.*?\\]|^[ \\t]*[^=:#!\\n\\r]+?(?=[ \\t]*[=:])", F_MULTI);
    private static final Pattern P_SQL = Pattern.compile(
            "--[^\n]*|/\\*.*?\\*/|'(?:''|[^'])*'|@\\w+|\\b\\d+(\\.\\d+)?\\b|[A-Za-z_][\\w$]*", F_DOTALL);
    private static final Pattern P_CSS = Pattern.compile(
            "/\\*.*?\\*/|\"[^\"\n]*\"|'[^'\n]*'|#[0-9a-fA-F]{3,8}\\b|\\b\\d[\\w.%]*\\b|[\\w-]+(?=\\s*:)", F_DOTALL);
    private static final Pattern P_MD = Pattern.compile(
            "^#{1,6} .*|```[\\s\\S]*?```|`[^`\n]+`|\\*\\*[^*\n]+\\*\\*|!\\[[^\\]]*\\]\\([^)]*\\)"
            + "|\\[[^\\]]*\\]\\([^)]*\\)|^\\s*[-*+] |^\\s*\\d+\\. ", F_MULTI);
    private static final Pattern P_SH = Pattern.compile(
            "#[^\n]*|\"[^\"\n]*\"|'[^'\n]*'|\\$\\{?\\w+\\}?|\\b\\d+\\b|[A-Za-z_][\\w-]*", 0);

    static Color plain(boolean dark) {
        return (dark ? DARK : LIGHT)[5];
    }

    /** 按文件名选模式（Notepad++ 常见格式全覆盖） */
    static Mode of(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        int i = n.lastIndexOf('.');
        String ext = i < 0 ? "" : n.substring(i + 1);
        if (ext.equals("java")) return Mode.JAVA;
        // v3.4.1：html/htm/xhtml 用 RSTA 专用 HTML 分词器（此前归 XML，标签属性分色不准）
        if (ext.equals("htm") || ext.equals("html") || ext.equals("xhtml")) return Mode.HTML;
        if (ext.equals("xml") || ext.equals("xsl") || ext.equals("xsd") || ext.equals("dtd")
                || ext.equals("jsp") || ext.equals("tld")
                || ext.equals("tag") || ext.equals("fxml") || ext.equals("svg") || ext.equals("pom")
                || n.equals("web.xml") || n.endsWith(".xml") || ext.equals("wsdl"))
            return Mode.XML;
        if (ext.equals("json")) return Mode.JSON;
        if (ext.equals("properties") || ext.equals("ini") || ext.equals("cfg") || ext.equals("conf")
                || ext.equals("yml") || ext.equals("yaml") || ext.equals("env") || ext.equals("gitignore"))
            return Mode.PROP;
        if (ext.equals("sql")) return Mode.SQL;
        if (ext.equals("css")) return Mode.CSS;
        if (ext.equals("md") || ext.equals("markdown")) return Mode.MD;
        if (ext.equals("sh") || ext.equals("bash") || ext.equals("bat") || ext.equals("cmd")
                || ext.equals("ps1") || ext.equals("gradle") || ext.equals("mf"))
            return Mode.SH;
        if (ext.equals("js") || ext.equals("ts") || ext.equals("jsx") || ext.equals("c") || ext.equals("h")
                || ext.equals("cpp") || ext.equals("hpp") || ext.equals("cs") || ext.equals("php")
                || ext.equals("py") || ext.equals("go") || ext.equals("rs") || ext.equals("swift")
                || ext.equals("kt") || ext.equals("scala") || ext.equals("groovy") || ext.equals("rb"))
            return Mode.CLIKE;
        return Mode.PLAIN;
    }

    /**
     * 内容特征兜底识别（v3.4.1 wxr）：扩展名判不出（PLAIN）时按文件头猜格式，
     * 无扩展名/生僻扩展名的文件也能高亮分色。识别不出仍返回 PLAIN。
     */
    static Mode sniff(String text) {
        if (text == null || text.isEmpty()) return Mode.PLAIN;
        String head = text.substring(0, Math.min(text.length(), 2048));
        String t = head.trim();
        if (t.isEmpty()) return Mode.PLAIN;
        String low = t.toLowerCase(Locale.ROOT);
        // HTML：doctype / html / head / body 标签特征
        if (low.contains("<!doctype html") || low.startsWith("<html")
                || (low.contains("<html") && low.contains("</html>"))
                || low.contains("<head>") || low.contains("<body>"))
            return Mode.HTML;
        // XML：声明头 / svg / 命名空间 / AndroidManifest
        if (low.startsWith("<?xml") || low.startsWith("<svg")
                || low.contains("xmlns:") || low.startsWith("<manifest"))
            return Mode.XML;
        // Java：package 语句 / public class 声明 / @Override
        if ((low.contains("package ") && low.contains(";"))
                || low.matches("(?s)^\\s*(public\\s+)?(final\\s+|abstract\\s+)?(class|interface|enum)\\s+\\w+.*")
                || low.contains("@override"))
            return Mode.JAVA;
        // JSON：以 { / [ 开头且带 "key": 形态
        if ((t.charAt(0) == '{' || t.charAt(0) == '[')
                && (head.contains("\":") || head.contains("\": ")))
            return Mode.JSON;
        // SQL：常见语句关键字开头
        if (low.matches("(?s)^\\s*(select|insert\\s+into|update\\s+\\w+\\s+set|delete\\s+from|create\\s+(table|view|index)|alter\\s+table|drop\\s+(table|view)).*"))
            return Mode.SQL;
        // C 系 / 脚本：预处理指令、import 特征
        if (low.startsWith("#include") || low.startsWith("#define"))
            return Mode.CLIKE;
        if (low.startsWith("import ") || (low.startsWith("from ") && low.contains(" import ")))
            return Mode.CLIKE;
        // Shell：shebang
        if (low.startsWith("#!"))
            return Mode.SH;
        // Properties：所有非空行都是注释 / 节 / key=value 形态
        boolean propLike = true, anyLine = false;
        for (String ln : head.split("\r\n|\n|\r")) {
            String s = ln.trim();
            if (s.isEmpty()) continue;
            anyLine = true;
            if (!(s.startsWith("#") || s.startsWith("!") || s.startsWith("[")
                    || s.matches("[\\w.\\-/]+\\s*[=:].*")))
                { propLike = false; break; }
        }
        if (anyLine && propLike) return Mode.PROP;
        return Mode.PLAIN;
    }

    static void colorize(StyledDocument doc, String text, boolean dark, Mode mode) {
        if (mode == null) mode = Mode.PLAIN;
        Color[] c = dark ? DARK : LIGHT;
        try {
            doc.remove(0, doc.getLength());
            MutableAttributeSet plain = attr(c[5]);
            Pattern p = patternOf(mode);
            if (p == null) {
                doc.insertString(0, text, plain);
                return;
            }
            Matcher m = p.matcher(text);
            int last = 0;
            while (m.find()) {
                if (m.start() > last)
                    doc.insertString(doc.getLength(), text.substring(last, m.start()), plain);
                String tok = m.group();
                doc.insertString(doc.getLength(), tok, attr(pick(m, tok, text, mode, c)));
                last = m.end();
            }
            if (last < text.length())
                doc.insertString(doc.getLength(), text.substring(last), plain);
        } catch (Exception ignored) {
        }
    }

    private static Pattern patternOf(Mode m) {
        switch (m) {
            case JAVA:
            case CLIKE: return P_C;
            case XML:
            case HTML: return P_XML;
            case JSON: return P_JSON;
            case PROP: return P_PROP;
            case SQL: return P_SQL;
            case CSS: return P_CSS;
            case MD: return P_MD;
            case SH: return P_SH;
            default: return null;
        }
    }

    private static Color pick(Matcher m, String tok, String text, Mode mode, Color[] c) {
        char ch = tok.charAt(0);
        switch (mode) {
            case XML:
                if (tok.startsWith("<!--") || tok.startsWith("<![CDATA")) return c[2];
                if (ch == '"' || ch == '\'') return c[1];
                if (ch == '<' || tok.equals(">") || tok.startsWith("/?>")) return c[0];
                return c[4];
            case JSON:
                if (ch == '"') {
                    for (int i = m.end(); i < text.length(); i++) {
                        char x = text.charAt(i);
                        if (x == ':') return c[0];
                        if (x != ' ' && x != '\t') break;
                    }
                    return c[1];
                }
                if (Character.isDigit(ch)) return c[3];
                return c[0];
            case PROP:
                if (tok.startsWith("#") || tok.startsWith(";") || tok.startsWith("!")) return c[2];
                if (tok.trim().startsWith("[")) return c[0];
                return c[4];
            case SQL:
                if (tok.startsWith("--") || tok.startsWith("/*")) return c[2];
                if (ch == '\'') return c[1];
                if (ch == '@') return c[4];
                if (Character.isDigit(ch)) return c[3];
                return KW_SQL.contains(tok.toLowerCase(Locale.ROOT)) ? c[0] : c[5];
            case CSS:
                if (tok.startsWith("/*")) return c[2];
                if (ch == '"' || ch == '\'') return c[1];
                if (ch == '#') return c[3];
                if (Character.isDigit(ch)) return c[3];
                return c[4];
            case MD:
                if (ch == '#' || ch == '`') return c[4];
                if (tok.startsWith("**") || tok.startsWith("[") || tok.startsWith("![")) return c[0];
                return c[3];
            case SH:
                if (ch == '#') return c[2];
                if (ch == '"' || ch == '\'') return c[1];
                if (ch == '$') return c[4];
                if (Character.isDigit(ch)) return c[3];
                return KW_SH.contains(tok) ? c[0] : c[5];
            default: // JAVA / CLIKE
                if (ch == '/' && tok.length() > 1) return c[2];
                if (ch == '"' || ch == '\'') return c[1];
                if (ch == '@') return c[4];
                if (Character.isDigit(ch)) return c[3];
                Set<String> kw = mode == Mode.JAVA ? KW_JAVA : KW_C;
                return kw.contains(tok) ? c[0] : c[5];
        }
    }

    private static MutableAttributeSet attr(Color fg) {
        MutableAttributeSet a = new SimpleAttributeSet();
        StyleConstants.setForeground(a, fg);
        return a;
    }
}
