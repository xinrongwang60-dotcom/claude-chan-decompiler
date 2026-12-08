/**
 * TextFile —— 文本探测与稳健读取（Notepad++ 式打开文件用）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-08（v3.9.0）
 */
package cn.wxr.decompiler.core;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.CharsetDecoder;
import java.nio.ByteBuffer;
import java.util.Locale;

public final class TextFile {
    /** 超过此大小的纯文本不自动打开编辑（避免卡死） */
    public static final long MAX_AUTO_OPEN = 32L * 1024 * 1024;
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final Charset GBK = Charset.forName("GBK");

    private TextFile() {
    }

    /** 常见纯文本扩展名（Notepad++ 能直接编辑的那些） */
    private static final String TEXT_EXTS = "|txt|text|log|ini|conf|cfg|properties|yml|yaml|toml|env|editorconfig|"
            + "npmrc|gitmodules|babelrc|eslintrc|prettierrc|gitignore|gitattributes|dockerignore|"
            + "json|jsonc|json5|xml|xsl|xsd|dtd|wsdl|tld|tag|fxml|mxml|pom|svg|html|htm|xhtml|jsp|vue|svelte|hbs|handlebars|"
            + "css|less|scss|sass|js|jsx|mjs|cjs|mts|cts|ts|tsx|"
            + "java|kt|kts|scala|groovy|gradle|py|pyw|pyi|ipynb|rb|rake|php|phtml|pl|pm|lua|go|rs|swift|"
            + "c|h|cpp|hpp|cc|cxx|cs|vb|vbs|sql|mysql|pgsql|"
            + "sh|bash|zsh|fish|bat|cmd|ps1|psm1|awk|sed|"
            + "mf|mk|make|dockerfile|cmake|"
            + "md|markdown|mdx|rst|tex|csv|tsv|diff|patch|asc|nfo|srt|"
            + "asm|s|v|sv|vhdl|proto|thrift|tcl|lisp|clj|cljs|cljc|edn|d|idl|"
            + "tf|tfvars|hcl|graphql|gql|ex|exs|erl|hrl|hs|lhs|fs|fsx|fsproj|jl|sol|"
            + "coffee|ftl|vm|liquid|pug|twig|nix|m|mm|f|f90|for|sty|el|scm|as|nsi|bbcode|pas|dpr|dfm|zig|nim|";

    /** 按扩展名快速判断是不是可直接打开的文本 */
    public static boolean isTextExt(String name) {
        if (name == null) return false;
        String n = name.toLowerCase(Locale.ROOT);
        int i = n.lastIndexOf('.');
        String e = i < 0 ? "" : n.substring(i + 1);
        if (TEXT_EXTS.contains("|" + e + "|")) return true;
        // 无扩展名的常见文件
        return n.equals("makefile") || n.equals("gnumakefile") || n.equals("cmakelists")
                || n.equals("dockerfile") || n.equals("readme") || n.equals("license")
                || n.equals("changelog") || n.endsWith(".gitignore");
    }

    /** 字节探测：前 8KB 无 NUL 且可解码，视为文本（兜住生僻扩展名） */
    public static boolean looksTextual(File f) {
        if (f == null || !f.isFile()) return false;
        if (f.length() > MAX_AUTO_OPEN) return false;
        try {
            BufferedInputStream in = new BufferedInputStream(new FileInputStream(f));
            try {
                byte[] b = new byte[8192];
                int n = in.read(b);
                if (n <= 0) return true;
                for (int i = 0; i < n; i++) if (b[i] == 0) return false;
                try {
                    UTF8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                            .decode(ByteBuffer.wrap(b, 0, n));
                    return true;
                } catch (Exception e) {
                    try {
                        GBK.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                                .decode(ByteBuffer.wrap(b, 0, n));
                        return true;
                    } catch (Exception e2) { return false; }
                }
            } finally { in.close(); }
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * 读文本：先去 BOM，按 UTF-8 严格解码；失败退回 GBK（中文 Windows 常见）。
     * 不猜错：UTF-8 解码整段失败才回退，不会静默产生乱码。
     */
    public static String read(File f) throws IOException {
        if (f == null || !f.isFile()) throw new IOException("文件不存在: " + f);
        if (f.length() > MAX_AUTO_OPEN)
            throw new IOException("文本文件超过 " + (MAX_AUTO_OPEN / 1024 / 1024) + "MB，拒绝自动打开");
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        BufferedInputStream in = new BufferedInputStream(new FileInputStream(f));
        try {
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) bos.write(b, 0, n);
        } finally { in.close(); }
        byte[] raw = bos.toByteArray();
        int off = 0;
        if (raw.length >= 3 && (raw[0] & 0xFF) == 0xEF && (raw[1] & 0xFF) == 0xBB && (raw[2] & 0xFF) == 0xBF)
            off = 3;
        else if (raw.length >= 2 && (raw[0] & 0xFF) == 0xFF && (raw[1] & 0xFF) == 0xFE)
            return new String(raw, 2, raw.length - 2, "UTF-16LE");
        else if (raw.length >= 2 && (raw[0] & 0xFF) == 0xFE && (raw[1] & 0xFF) == 0xFF)
            return new String(raw, 2, raw.length - 2, "UTF-16BE");
        ByteBuffer bb = ByteBuffer.wrap(raw, off, raw.length - off);
        try {
            CharsetDecoder d = UTF8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            return d.decode(bb).toString();
        } catch (Exception ex) {
            return new String(raw, off, raw.length - off, GBK);
        }
    }
}
