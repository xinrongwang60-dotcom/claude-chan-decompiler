/**
 * OfficeText —— Office / ODF / EPUB 文档纯文本抽取（只读，零第三方依赖）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-08（v3.9.0）
 *
 * 设计目标：让反编译工坊能像 Notepad++ 打开文本一样"打开"办公文档——
 * 不必装 Office/WPS，也不把 docx/xlsx 当 zip 拆成一堆 XML。
 * 全部基于 JDK 自带的 ZipFile + StAX，支持超大文件流式读取并设上限保护。
 */
package cn.wxr.decompiler.core;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamReader;

public final class OfficeText {
    /** 单个 XML 部件最大读取字节数（防压缩包炸弹） */
    private static final long MAX_PART = 64L * 1024 * 1024;
    /** 表格最多行数 / 列数，超出截断 */
    private static final int MAX_ROWS = 50000;
    private static final int MAX_COLS = 256;

    private OfficeText() {
    }

    /** 是否是本类能抽取文本的容器文档 */
    public static boolean isOffice(File f) {
        if (f == null || !f.isFile()) return false;
        String n = f.getName().toLowerCase(Locale.ROOT);
        String e = ext(n);
        return e.equals("docx") || e.equals("docm") || e.equals("dotx") || e.equals("dotm")
                || e.equals("xlsx") || e.equals("xlsm") || e.equals("xltx") || e.equals("xltm")
                || e.equals("pptx") || e.equals("pptm") || e.equals("ppsx") || e.equals("ppsm")
                || e.equals("odt") || e.equals("ods") || e.equals("odp") || e.equals("odg")
                || e.equals("epub");
    }

    /** 抽取为可读文本。未知/损坏格式抛 IOException，调用方给出提示。 */
    public static String extract(File f) throws IOException {
        if (f == null || !f.isFile()) throw new IOException("文件不存在: " + f);
        String e = ext(f.getName().toLowerCase(Locale.ROOT));
        ZipFile zf;
        try {
            zf = new ZipFile(f);
        } catch (IOException ex) {
            throw new IOException("不是有效的 Office/ODF/EPUB 容器（" + ex.getMessage() + "）", ex);
        }
        try {
            if (e.equals("docx") || e.equals("docm") || e.equals("dotx") || e.equals("dotm"))
                return word(zf);
            if (e.equals("xlsx") || e.equals("xlsm") || e.equals("xltx") || e.equals("xltm"))
                return excel(zf);
            if (e.equals("pptx") || e.equals("pptm") || e.equals("ppsx") || e.equals("ppsm"))
                return ppt(zf);
            if (e.equals("odt") || e.equals("ods") || e.equals("odp") || e.equals("odg"))
                return odf(zf);
            if (e.equals("epub")) return epub(zf);
            throw new IOException("不支持的文档格式: ." + e);
        } finally {
            try { zf.close(); } catch (IOException ignored) { }
        }
    }

    // ---------------- Word ----------------

    private static String word(ZipFile zf) throws IOException {
        StringBuilder sb = new StringBuilder();
        appendPartHeader(sb, zf, "word/document.xml", "正文");
        appendPartHeader(sb, zf, "word/footnotes.xml", "脚注");
        appendPartHeader(sb, zf, "word/endnotes.xml", "尾注");
        for (String n : sortedNames(zf, "^word/(header|footer)\\d*\\.xml$")) {
            String title = n.contains("header") ? "页眉" : "页脚";
            String raw = readPart(zf, n);
            if (raw == null) continue;
            sb.append("\n===== ").append(title).append(" (").append(n).append(") =====\n");
            sb.append(wordXml(raw));
        }
        if (sb.length() == 0) throw new IOException("docx 内没有可读取的正文（word/document.xml 缺失）");
        return sb.toString();
    }

    private static void appendPartHeader(StringBuilder sb, ZipFile zf, String name, String title)
            throws IOException {
        String raw = readPart(zf, name);
        if (raw == null) return;
        if (sb.length() > 0) sb.append('\n');
        sb.append("===== ").append(title).append(" =====\n").append(wordXml(raw));
    }

    /** w:p 一段一行；w:tab / w:br / w:cr 转成制表符与换行 */
    private static String wordXml(String xml) throws IOException {
        final StringBuilder out = new StringBuilder();
        final boolean[] inDel = {false};
        parse(xml, new Handler() {
            public void start(String name, Map<String, String> attrs) {
                if (name.equals("w:del") || name.equals("w:moveFrom")) inDel[0] = true;
                else if (name.equals("w:tab")) out.append('\t');
                else if (name.equals("w:br") || name.equals("w:cr")) out.append('\n');
                else if (name.equals("w:hyperlink") && out.length() > 0 && !endsNl(out)) out.append(' ');
            }

            public void text(String s) {
                if (!inDel[0]) out.append(s);
            }

            public void end(String name) {
                if (name.equals("w:p") || name.equals("w:tr")) out.append('\n');
                else if (name.equals("w:del") || name.equals("w:moveFrom")) inDel[0] = false;
            }
        });
        return collapseBlank(out.toString());
    }

    // ---------------- Excel ----------------

    private static String excel(ZipFile zf) throws IOException {
        List<String> shared = new ArrayList<String>();
        String ss = readPart(zf, "xl/sharedStrings.xml");
        if (ss != null) {
            parse(ss, new Handler() {
                final StringBuilder cur = new StringBuilder();
                boolean inSi = false;
                public void start(String name, Map<String, String> attrs) {
                    if (name.equals("si")) { cur.setLength(0); inSi = true; }
                }
                public void text(String s) { if (inSi) cur.append(s); }
                public void end(String name) {
                    if (name.equals("si")) { shared.add(cur.toString()); inSi = false; }
                }
            });
        }

        List<String> sheetNames = sheetNames(zf);
        List<String> sheets = sortedNames(zf, "^xl/worksheets/sheet\\d+\\.xml$");
        if (sheets.isEmpty()) throw new IOException("xlsx 内没有工作表（xl/worksheets/ 为空）");
        StringBuilder sb = new StringBuilder();
        for (int si = 0; si < sheets.size(); si++) {
            String name = si < sheetNames.size() ? sheetNames.get(si) : sheets.get(si);
            sb.append("===== 工作表: ").append(name).append(" =====\n");
            ExcelHandler eh = new ExcelHandler(shared, sb);
            parse(readPart(zf, sheets.get(si)), eh);
            if (eh.truncated) sb.append("… 已达到行数/列数上限，后续内容省略\n");
            if (sb.length() == 0 || sb.charAt(sb.length() - 1) != '\n') sb.append('\n');
        }
        return sb.toString();
    }

    /** 内部用：带 type 记录的 Excel 行处理器 */
    private static final class ExcelHandler implements Handler {
        final List<String> shared;
        final StringBuilder out;
        List<String> cells = new ArrayList<String>();
        String type = "";
        String ref;
        final StringBuilder val = new StringBuilder();
        boolean inV = false, inInline = false;
        boolean truncated = false;
        int rows = 0;

        ExcelHandler(List<String> shared, StringBuilder out) {
            this.shared = shared;
            this.out = out;
        }

        public void start(String name, Map<String, String> attrs) {
            if (name.equals("row")) cells = new ArrayList<String>();
            else if (name.equals("c")) {
                ref = attrs.get("r");
                type = attrs.get("t") == null ? "" : attrs.get("t");
                val.setLength(0);
                inInline = false;
            } else if (name.equals("v")) inV = true;
            else if (name.equals("is")) inInline = true;
        }
        public void text(String s) { if (inV || inInline) val.append(s); }
        public void end(String name) {
            if (name.equals("v") || name.equals("is")) inV = false;
            else if (name.equals("c")) {
                String v = val.toString();
                if ("s".equals(type)) {
                    try { v = shared.get(Integer.parseInt(v.trim())); } catch (Exception ignored) { }
                } else if ("b".equals(type)) v = "1".equals(v) ? "TRUE" : "FALSE";
                int col = colOf(ref, cells.size());
                if (col >= MAX_COLS) { truncated = true; return; }
                while (cells.size() <= col) cells.add("");
                cells.set(col, v.replace('\t', ' ').replace('\n', ' '));
            } else if (name.equals("row")) {
                rows++;
                if (rows > MAX_ROWS) { truncated = true; return; }
                out.append(join(cells, '\t')).append('\n');
            }
        }
    }

    private static List<String> sheetNames(ZipFile zf) throws IOException {
        List<String> out = new ArrayList<String>();
        String xml = readPart(zf, "xl/workbook.xml");
        if (xml == null) return out;
        parse(xml, new Handler() {
            public void start(String name, Map<String, String> attrs) {
                if (name.equals("sheet") && attrs.get("name") != null) out.add(xmlUnescape(attrs.get("name")));
            }
            public void text(String s) { }
            public void end(String name) { }
        });
        return out;
    }

    /** 由 A1 形式的单元格引用算列号（0 起），失败时用兜底序号 */
    private static int colOf(String ref, int fallback) {
        if (ref == null || ref.isEmpty()) return fallback;
        int n = 0;
        for (int i = 0; i < ref.length(); i++) {
            char c = ref.charAt(i);
            if (c < 'A' || c > 'Z') break;
            n = n * 26 + (c - 'A' + 1);
        }
        return n <= 0 ? fallback : n - 1;
    }

    // ---------------- PowerPoint ----------------

    private static String ppt(ZipFile zf) throws IOException {
        List<String> slides = sortedNames(zf, "^ppt/slides/slide\\d+\\.xml$");
        if (slides.isEmpty()) throw new IOException("pptx 内没有幻灯片（ppt/slides/ 为空）");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < slides.size(); i++) {
            if (sb.length() > 0) sb.append('\n');
            sb.append("===== 幻灯片 ").append(i + 1).append(" =====\n");
            sb.append(pptXml(readPart(zf, slides.get(i))));
        }
        List<String> notes = sortedNames(zf, "^ppt/notesSlides/notesSlide\\d+\\.xml$");
        for (int i = 0; i < notes.size(); i++) {
            String t = collapseBlank(pptXml(readPart(zf, notes.get(i)))).trim();
            if (t.isEmpty()) continue;
            sb.append("\n===== 备注 ").append(i + 1).append(" =====\n").append(t).append('\n');
        }
        return sb.toString();
    }

    private static String pptXml(String xml) throws IOException {
        final StringBuilder out = new StringBuilder();
        parse(xml, new Handler() {
            public void start(String name, Map<String, String> attrs) {
                if (name.equals("a:br")) out.append('\n');
                else if (name.equals("a:tab")) out.append('\t');
            }
            public void text(String s) { out.append(s); }
            public void end(String name) { if (name.equals("a:p")) out.append('\n'); }
        });
        return collapseBlank(out.toString());
    }

    // ---------------- ODF / EPUB ----------------

    private static String odf(ZipFile zf) throws IOException {
        String xml = readPart(zf, "content.xml");
        if (xml == null) throw new IOException("ODF 文档缺少 content.xml");
        final StringBuilder out = new StringBuilder();
        parse(xml, new Handler() {
            public void start(String name, Map<String, String> attrs) {
                if (name.equals("text:h")) out.append("\n## ");
                else if (name.equals("table:table-cell")) out.append('\t');
            }
            public void text(String s) { out.append(s); }
            public void end(String name) {
                if (name.equals("text:p") || name.equals("text:h") || name.equals("table:table-row"))
                    out.append('\n');
            }
        });
        return collapseBlank(out.toString());
    }

    private static String epub(ZipFile zf) throws IOException {
        List<String> parts = sortedNames(zf, ".*\\.(x?html|htm|ncx)$");
        if (parts.isEmpty()) throw new IOException("EPUB 内没有 HTML 章节");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            String t = collapseBlank(htmlText(readPart(zf, p))).trim();
            if (t.isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append("===== ").append(p).append(" =====\n").append(t).append('\n');
        }
        return sb.toString();
    }

    private static String htmlText(String xml) throws IOException {
        final StringBuilder out = new StringBuilder();
        parse(xml, new Handler() {
            public void start(String name, Map<String, String> attrs) {
                if (name.equals("br") || name.equals("p") || name.equals("div") || name.equals("h1")
                        || name.equals("h2") || name.equals("h3") || name.equals("li")) out.append('\n');
            }
            public void text(String s) { out.append(s); }
            public void end(String name) { }
        });
        return out.toString();
    }

    // ---------------- 通用工具 ----------------

    private interface Handler {
        void start(String name, Map<String, String> attrs);
        void text(String s);
        void end(String name);
    }

    private static void parse(String xml, Handler h) throws IOException {
        if (xml == null || xml.isEmpty()) return;
        XMLInputFactory f = XMLInputFactory.newInstance();
        try {
            f.setProperty(XMLInputFactory.IS_NAMESPACE_AWARE, Boolean.FALSE);
            f.setProperty(XMLInputFactory.SUPPORT_DTD, Boolean.FALSE);
            f.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, Boolean.FALSE);
        } catch (IllegalArgumentException ignored) { }
        XMLStreamReader r;
        try {
            r = f.createXMLStreamReader(new java.io.StringReader(xml));
        } catch (Exception e) {
            throw new IOException("XML 解析失败: " + e.getMessage(), e);
        }
        try {
            while (r.hasNext()) {
                int ev = r.next();
                if (ev == XMLStreamConstants.START_ELEMENT) {
                    Map<String, String> attrs = new LinkedHashMap<String, String>();
                    for (int i = 0; i < r.getAttributeCount(); i++)
                        attrs.put(r.getAttributeLocalName(i), r.getAttributeValue(i));
                    h.start(r.getLocalName(), attrs);
                } else if (ev == XMLStreamConstants.CHARACTERS || ev == XMLStreamConstants.CDATA
                        || ev == XMLStreamConstants.SPACE || ev == XMLStreamConstants.ENTITY_REFERENCE) {
                    h.text(r.getText());
                } else if (ev == XMLStreamConstants.END_ELEMENT) {
                    h.end(r.getLocalName());
                }
            }
        } catch (Exception e) {
            throw new IOException("XML 解析失败: " + e.getMessage(), e);
        } finally {
            try { r.close(); } catch (Exception ignored) { }
        }
    }

    private static String readPart(ZipFile zf, String name) throws IOException {
        ZipEntry e = zf.getEntry(name);
        if (e == null) return null;
        if (e.getSize() > MAX_PART) throw new IOException("XML 部件过大，已跳过: " + name);
        InputStream in = zf.getInputStream(e);
        try {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n, total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_PART) throw new IOException("XML 部件过大，已跳过: " + name);
                bos.write(buf, 0, n);
            }
            return new String(bos.toByteArray(), "UTF-8");
        } finally {
            try { in.close(); } catch (IOException ignored) { }
        }
    }

    private static List<String> sortedNames(ZipFile zf, String regex) {
        Pattern p = Pattern.compile(regex, Pattern.CASE_INSENSITIVE);
        List<String> out = new ArrayList<String>();
        Enumeration<? extends ZipEntry> en = zf.entries();
        while (en.hasMoreElements()) {
            ZipEntry e = en.nextElement();
            if (!e.isDirectory() && p.matcher(e.getName()).matches()) out.add(e.getName());
        }
        Collections.sort(out, new Comparator<String>() {
            public int compare(String a, String b) { return natural(a).compareTo(natural(b)); }
        });
        return out;
    }

    /** 让 sheet2.xml 排在 sheet10.xml 前面 */
    private static String natural(String s) {
        StringBuilder out = new StringBuilder();
        Matcher m = Pattern.compile("\\d+").matcher(s);
        int last = 0;
        while (m.find()) {
            out.append(s.substring(last, m.start()));
            out.append(String.format(Locale.ROOT, "%08d", Integer.parseInt(m.group())));
            last = m.end();
        }
        out.append(s.substring(last));
        return out.toString();
    }

    private static String join(List<String> cells, char sep) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) b.append(sep);
            b.append(cells.get(i));
        }
        return b.toString();
    }

    private static boolean endsNl(StringBuilder b) {
        return b.length() > 0 && (b.charAt(b.length() - 1) == '\n' || b.charAt(b.length() - 1) == '\r');
    }

    /** 连续三个以上空行压成一个，去掉行尾空白 */
    private static String collapseBlank(String s) {
        String t = s.replace("\r\n", "\n").replace('\r', '\n');
        t = t.replaceAll("[ \\t]+\\n", "\n");
        return t.replaceAll("\\n{3,}", "\n\n");
    }

    private static String xmlUnescape(String s) {
        if (s == null) return "";
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&apos;", "'").replace("&amp;", "&");
    }

    private static String ext(String n) {
        int i = n.lastIndexOf('.');
        return i < 0 ? "" : n.substring(i + 1);
    }
}
