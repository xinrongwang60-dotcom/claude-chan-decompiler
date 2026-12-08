/**
 * OfficeText —— Office / ODF / EPUB 文档纯文本抽取（只读，零第三方依赖）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-08（v3.9.0）
 *
 * 设计目标：让反编译工坊能像 Notepad++ 打开文本一样"打开"办公文档——
 * 不必装 Office/WPS，也不把 docx/xlsx 当 zip 拆成一堆 XML。
 *
 * v3.9.0 性能改造（用户明确要求"性能要好、不能卡死"）：
 *  - 全程流式：ZipFile.getInputStream() 直接喂 StAX，不再把 64MB XML 整段读进 String；
 *  - 有界流：单部件硬上限，防压缩包炸弹；
 *  - 容错：页眉/脚注/备注等可选部件坏了就跳过，不让整个文档打不开；
 *  - 共享字符串表设条目/字符双上限，防超大 xlsx 吃满堆。
 */
package cn.wxr.decompiler.core;

import java.io.File;
import java.io.FilterInputStream;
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
    /** 共享字符串表上限：防一个 xlsx 把堆吃满 */
    private static final int MAX_SHARED = 200000;
    private static final long MAX_SHARED_CHARS = 32L * 1024 * 1024;
    /** 输出总上限：超过就截断，避免 UI 一次性塞几百 MB 文本卡死 */
    private static final long MAX_OUTPUT = 48L * 1024 * 1024;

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
        // 正文是必需的：坏了就报错，别给用户一份空文档
        appendWordPart(zf, "word/document.xml", "正文", sb, true);
        appendWordPart(zf, "word/footnotes.xml", "脚注", sb, false);
        appendWordPart(zf, "word/endnotes.xml", "尾注", sb, false);
        for (String n : sortedNames(zf, "^word/(header|footer)\\d*\\.xml$")) {
            String title = n.contains("header") ? "页眉" : "页脚";
            appendWordPart(zf, n, title + " (" + n + ")", sb, false);
        }
        if (sb.length() == 0) throw new IOException("docx 内没有可读取的正文（word/document.xml 缺失）");
        return finish(sb);
    }

    private static void appendWordPart(ZipFile zf, String name, String title,
                                       StringBuilder sb, boolean required) throws IOException {
        InputStream in = readPartStream(zf, name);
        if (in == null) {
            if (required) throw new IOException("docx 缺少正文部件: " + name);
            return;
        }
        StringBuilder part = new StringBuilder();
        try {
            parse(in, wordHandler(part));
        } catch (IOException e) {
            if (required) throw e;
            sb.append("\n[已跳过损坏的").append(title).append("] ").append(oneLine(e.getMessage())).append('\n');
            return;
        } finally {
            close(in);
        }
        if (part.length() > 0) {
            if (sb.length() > 0) sb.append('\n');
            sb.append("===== ").append(title).append(" =====\n").append(collapseBlank(part.toString()));
        }
    }

    /** w:p 一段一行；w:tab / w:br / w:cr 转成制表符与换行 */
    private static Handler wordHandler(final StringBuilder out) {
        final boolean[] inDel = {false};
        return new Handler() {
            public void start(String name, Map<String, String> attrs) {
                if (name.equals("w:del") || name.equals("w:moveFrom")) inDel[0] = true;
                else if (name.equals("w:tab")) out.append('\t');
                else if (name.equals("w:br") || name.equals("w:cr")) out.append('\n');
                else if (name.equals("w:hyperlink") && out.length() > 0 && !endsNl(out)) out.append(' ');
            }
            public void text(String s) { if (!inDel[0]) out.append(s); }
            public void end(String name) {
                if (name.equals("w:p") || name.equals("w:tr")) out.append('\n');
                else if (name.equals("w:del") || name.equals("w:moveFrom")) inDel[0] = false;
            }
        };
    }

    // ---------------- Excel ----------------

    private static String excel(ZipFile zf) throws IOException {
        List<String> shared = new ArrayList<String>();
        final long[] sharedChars = {0};
        final boolean[] sharedCut = {false};
        InputStream ss = readPartStream(zf, "xl/sharedStrings.xml");
        if (ss != null) {
            try {
                parse(ss, new Handler() {
                    final StringBuilder cur = new StringBuilder();
                    boolean inSi = false;
                    public void start(String name, Map<String, String> attrs) {
                        if (name.equals("si")) { cur.setLength(0); inSi = true; }
                    }
                    public void text(String s) {
                        if (!inSi) return;
                        sharedChars[0] += s.length();
                        if (sharedChars[0] <= MAX_SHARED_CHARS) cur.append(s);
                        else sharedCut[0] = true;
                    }
                    public void end(String name) {
                        if (name.equals("si")) {
                            if (shared.size() < MAX_SHARED) shared.add(cur.toString());
                            else sharedCut[0] = true;
                            inSi = false;
                        }
                    }
                });
            } catch (IOException e) {
                // 共享字符串表坏了：仍尽量输出数字单元格，不让整个表打不开
                sharedCut[0] = true;
            } finally {
                close(ss);
            }
        }

        List<String> sheetNames = sheetNames(zf);
        List<String> sheets = sortedNames(zf, "^xl/worksheets/sheet\\d+\\.xml$");
        if (sheets.isEmpty()) throw new IOException("xlsx 内没有工作表（xl/worksheets/ 为空）");
        StringBuilder sb = new StringBuilder();
        for (int si = 0; si < sheets.size(); si++) {
            String name = si < sheetNames.size() ? sheetNames.get(si) : sheets.get(si);
            sb.append("===== 工作表: ").append(name).append(" =====\n");
            ExcelHandler eh = new ExcelHandler(shared, sb);
            InputStream in = readPartStream(zf, sheets.get(si));
            if (in == null) {
                sb.append("[工作表部件缺失: ").append(sheets.get(si)).append("]\n");
                continue;
            }
            try {
                parse(in, eh);
            } catch (IOException e) {
                sb.append("[工作表读取失败: ").append(oneLine(e.getMessage())).append("]\n");
            } finally {
                close(in);
            }
            if (eh.truncated) sb.append("… 已达到行数/列数上限，后续内容省略\n");
            if (sb.length() == 0 || sb.charAt(sb.length() - 1) != '\n') sb.append('\n');
            if (sb.length() > MAX_OUTPUT) { sb.append("\n[输出已达上限，后续工作表省略]\n"); break; }
        }
        if (sharedCut[0]) sb.insert(0, "[共享字符串表过大，已截断；部分文本单元格可能为空]\n");
        return finish(sb);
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
        InputStream in = readPartStream(zf, "xl/workbook.xml");
        if (in == null) return out;
        try {
            parse(in, new Handler() {
                public void start(String name, Map<String, String> attrs) {
                    if (name.equals("sheet") && attrs.get("name") != null)
                        out.add(xmlUnescape(attrs.get("name")));
                }
                public void text(String s) { }
                public void end(String name) { }
            });
        } catch (IOException e) {
            // 工作表名只是标题，坏了用文件名兜底
        } finally {
            close(in);
        }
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
            InputStream in = readPartStream(zf, slides.get(i));
            if (in == null) { sb.append("[部件缺失]\n"); continue; }
            StringBuilder one = new StringBuilder();
            try {
                parse(in, pptHandler(one));
            } catch (IOException e) {
                sb.append("[幻灯片读取失败: ").append(oneLine(e.getMessage())).append("]\n");
            } finally {
                close(in);
            }
            sb.append(collapseBlank(one.toString()));
            if (sb.length() > MAX_OUTPUT) { sb.append("\n[输出已达上限，后续幻灯片省略]\n"); break; }
        }
        List<String> notes = sortedNames(zf, "^ppt/notesSlides/notesSlide\\d+\\.xml$");
        for (int i = 0; i < notes.size(); i++) {
            InputStream in = readPartStream(zf, notes.get(i));
            if (in == null) continue;
            StringBuilder one = new StringBuilder();
            try {
                parse(in, pptHandler(one));
            } catch (Exception ignored) {
                continue;
            } finally {
                close(in);
            }
            String t = collapseBlank(one.toString()).trim();
            if (t.isEmpty()) continue;
            sb.append("\n===== 备注 ").append(i + 1).append(" =====\n").append(t).append('\n');
            if (sb.length() > MAX_OUTPUT) break;
        }
        return finish(sb);
    }

    private static Handler pptHandler(final StringBuilder out) {
        return new Handler() {
            public void start(String name, Map<String, String> attrs) {
                if (name.equals("a:br")) out.append('\n');
                else if (name.equals("a:tab")) out.append('\t');
            }
            public void text(String s) { out.append(s); }
            public void end(String name) { if (name.equals("a:p")) out.append('\n'); }
        };
    }

    // ---------------- ODF / EPUB ----------------

    private static String odf(ZipFile zf) throws IOException {
        InputStream in = readPartStream(zf, "content.xml");
        if (in == null) throw new IOException("ODF 文档缺少 content.xml");
        final StringBuilder out = new StringBuilder();
        try {
            parse(in, new Handler() {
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
        } finally {
            close(in);
        }
        return finish(out);
    }

    private static String epub(ZipFile zf) throws IOException {
        List<String> parts = sortedNames(zf, ".*\\.(x?html|htm|ncx)$");
        if (parts.isEmpty()) throw new IOException("EPUB 内没有 HTML 章节");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            InputStream in = readPartStream(zf, p);
            if (in == null) continue;
            StringBuilder one = new StringBuilder();
            try {
                parse(in, htmlHandler(one));
            } catch (IOException e) {
                continue; // 个别章节坏了跳过
            } finally {
                close(in);
            }
            String t = collapseBlank(one.toString()).trim();
            if (t.isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append("===== ").append(p).append(" =====\n").append(t).append('\n');
            if (sb.length() > MAX_OUTPUT) break;
        }
        return finish(sb);
    }

    private static Handler htmlHandler(final StringBuilder out) {
        return new Handler() {
            public void start(String name, Map<String, String> attrs) {
                if (name.equals("br") || name.equals("p") || name.equals("div") || name.equals("h1")
                        || name.equals("h2") || name.equals("h3") || name.equals("li")) out.append('\n');
            }
            public void text(String s) { out.append(s); }
            public void end(String name) { }
        };
    }

    // ---------------- 通用工具 ----------------

    private interface Handler {
        void start(String name, Map<String, String> attrs);
        void text(String s);
        void end(String name);
    }

    /** 保留 String 入口，兼容可能的直接调用；内部仍走流式 StAX */
    private static void parse(String xml, Handler h) throws IOException {
        if (xml == null || xml.isEmpty()) return;
        parse(new java.io.ByteArrayInputStream(xml.getBytes(java.nio.charset.Charset.forName("UTF-8"))), h);
    }

    /** 流式解析：InputStream 直接喂 StAX，零整段缓存 */
    private static void parse(InputStream in, Handler h) throws IOException {
        XMLInputFactory f = XMLInputFactory.newInstance();
        try {
            f.setProperty(XMLInputFactory.IS_NAMESPACE_AWARE, Boolean.FALSE);
            f.setProperty(XMLInputFactory.SUPPORT_DTD, Boolean.FALSE);
            f.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, Boolean.FALSE);
        } catch (IllegalArgumentException ignored) { }
        XMLStreamReader r;
        try {
            r = f.createXMLStreamReader(in);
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

    /** 有界输入流：读超 MAX_PART 直接抛 IOException，防压缩包炸弹 */
    private static final class BoundedInput extends FilterInputStream {
        private long left;
        BoundedInput(InputStream in, long max) { super(in); left = max; }
        public int read() throws IOException {
            int b = super.read();
            if (b >= 0) { if (--left < 0) throw new IOException("XML 部件超过大小上限"); }
            return b;
        }
        public int read(byte[] b, int off, int len) throws IOException {
            if (len <= 0) return 0;
            if (len > left) len = (int) left;
            int n = super.read(b, off, len);
            if (n > 0) left -= n;
            else if (left <= 0) throw new IOException("XML 部件超过大小上限");
            return n;
        }
    }

    private static InputStream readPartStream(ZipFile zf, String name) throws IOException {
        ZipEntry e = zf.getEntry(name);
        if (e == null) return null;
        if (e.getSize() > MAX_PART) throw new IOException("XML 部件过大，已跳过: " + name);
        return new BoundedInput(zf.getInputStream(e), MAX_PART);
    }

    private static void close(InputStream in) {
        if (in == null) return;
        try { in.close(); } catch (IOException ignored) { }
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

    /** 统一收尾：超长输出截断，避免 GUI 一次塞几百 MB */
    private static String finish(StringBuilder sb) {
        if (sb.length() > MAX_OUTPUT)
            sb.setLength((int) MAX_OUTPUT);
        if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') sb.append('\n');
        return sb.toString();
    }

    private static String oneLine(String s) {
        if (s == null) return "未知错误";
        int i = s.indexOf('\n');
        return i < 0 ? s : s.substring(0, i);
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
