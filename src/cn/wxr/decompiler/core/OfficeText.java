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

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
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
    /** 结构化预览上限：只把前若干行交给前端渲染，避免 Excel 几十万行把页面拖死 */
    private static final int MAX_STRUCT_ROWS = 5000;
    private static final int MAX_STRUCT_CELLS = 200000;

    private OfficeText() {
    }

    /** 是否是本类能抽取文本的容器文档 */
    public static boolean isOffice(File f) {
        return f != null && f.isFile() && isOfficeExt(f.getName());
    }

    /** v3.10.0：只看扩展名，供压缩包内条目等"尚未落盘"的路径分类。 */
    public static boolean isOfficeExt(String name) {
        if (name == null) return false;
        String e = ext(name.toLowerCase(Locale.ROOT));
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
            try { zf.close(); } catch (IOException ignored) { /* 关闭失败无需处理 */ }
        }
    }

    /**
     * v3.9.0 wxr：结构化解析。Vue 端据此渲染 Word 段落 / Excel 工作表 / PPT 幻灯片，
     * 不再把整份文档塞进 Monaco 当纯文本。
     *
     * 返回值是 Json.write 能直接序列化的 Map/List（kind/text/blocks/sheets/slides/chapters/warnings）。
     * 仍然保留 text 字段，CLI / MCP / AI 工具拿到的结果语义不变。
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> analyze(File f) throws IOException {
        if (f == null || !f.isFile()) throw new IOException("文件不存在: " + f);
        if (isLegacyOle(f))
            throw new IOException("旧版二进制 Office（.doc/.xls/.ppt）暂不支持直接预览，请先另存为 .docx/.xlsx/.pptx");
        String e = ext(f.getName().toLowerCase(Locale.ROOT));
        ZipFile zf;
        try {
            zf = new ZipFile(f);
        } catch (IOException ex) {
            throw new IOException("不是有效的 Office/ODF/EPUB 容器（" + ex.getMessage() + "）", ex);
        }
        try {
            Map<String, Object> r = map("kind", "unknown", "warnings", new ArrayList<String>());
            if (e.equals("docx") || e.equals("docm") || e.equals("dotx") || e.equals("dotm")) {
                r.put("kind", "word");
                analyzeWord(zf, r);
            } else if (e.equals("xlsx") || e.equals("xlsm") || e.equals("xltx") || e.equals("xltm")) {
                r.put("kind", "excel");
                analyzeExcel(zf, r);
            } else if (e.equals("pptx") || e.equals("pptm") || e.equals("ppsx") || e.equals("ppsm")) {
                r.put("kind", "ppt");
                analyzePpt(zf, r);
            } else if (e.equals("odt") || e.equals("ods") || e.equals("odp") || e.equals("odg")) {
                r.put("kind", "odf");
                if (e.equals("ods")) analyzeOds(zf, r);
                else analyzeOdf(zf, r);
            } else if (e.equals("epub")) {
                r.put("kind", "epub");
                analyzeEpub(zf, r);
            } else {
                throw new IOException("不支持的文档格式: ." + e);
            }
            collectAttachments(zf, r);
            StringBuilder sb = new StringBuilder(structureText(r));
            r.put("text", finish(sb));
            return r;
        } finally {
            try { zf.close(); } catch (IOException ignored) { /* 关闭失败无需处理 */ }
        }
    }

    // ---------------- 结构化解析（v3.9.0） ----------------

    @SuppressWarnings("unchecked")
    private static List<String> warnings(Map<String, Object> r) {
        Object o = r.get("warnings");
        if (o instanceof List) return (List<String>) o;
        List<String> w = new ArrayList<String>();
        r.put("warnings", w);
        return w;
    }

    private static boolean isLegacyOle(File f) throws IOException {
        java.io.InputStream in = new java.io.FileInputStream(f);
        try {
            byte[] head = new byte[8];
            int n = 0;
            while (n < head.length) {
                int k = in.read(head, n, head.length - n);
                if (k <= 0) break;
                n += k;
            }
            if (n < 8) return false;
            return (head[0] & 0xFF) == 0xD0 && (head[1] & 0xFF) == 0xCF
                    && (head[2] & 0xFF) == 0x11 && (head[3] & 0xFF) == 0xE0;
        } finally {
            close(in);
        }
    }

    @SuppressWarnings("unchecked")
    private static void analyzeWord(ZipFile zf, Map<String, Object> r) throws IOException {
        List<Map<String, Object>> blocks = new ArrayList<Map<String, Object>>();
        r.put("blocks", blocks);
        Map<String, String> rels = relsOf(zf, "word/_rels/document.xml.rels");
        parseWordStructure(zf, "word/document.xml", blocks, true, r, rels);
        String[] optional = {"word/footnotes.xml", "word/endnotes.xml"};
        String[] labels = {"脚注", "尾注"};
        for (int i = 0; i < optional.length; i++)
            appendWordSection(zf, optional[i], labels[i], blocks, r);
        for (String n : sortedNames(zf, "^word/(header|footer)\\d*\\.xml$")) {
            appendWordSection(zf, n, n.contains("header") ? "页眉" : "页脚", blocks, r);
        }
        if (blocks.isEmpty()) throw new IOException("docx 内没有可读取的正文（word/document.xml 缺失）");
    }

    @SuppressWarnings("unchecked")
    private static void parseWordStructure(ZipFile zf, String name,
                                           List<Map<String, Object>> blocks,
                                           boolean required, Map<String, Object> r,
                                           Map<String, String> rels) throws IOException {
        InputStream in = readPartStream(zf, name);
        if (in == null) {
            if (required) throw new IOException("docx 缺少正文部件: " + name);
            return;
        }
        try {
            parse(in, wordStructureHandler(blocks, zf, rels, "word/", true));
        } catch (IOException e) {
            if (required) throw e;
            warnings(r).add("已跳过损坏的" + name + "：" + oneLine(e.getMessage()));
        } finally {
            close(in);
        }
    }

    /** w:p -> 段落块；w:tbl -> 表格块；a:blip/c:chart -> 图片/图表块（按文档顺序）。 */
    @SuppressWarnings("unchecked")
    private static Handler wordStructureHandler(final List<Map<String, Object>> blocks,
                                                final ZipFile zf,
                                                final Map<String, String> rels,
                                                final String baseDir,
                                                final boolean emitText) {
        final boolean[] inDel = {false}, inTbl = {false}, inTr = {false}, inTc = {false}, inT = {false};
        final StringBuilder para = new StringBuilder();
        final StringBuilder cell = new StringBuilder();
        final StringBuilder style = new StringBuilder();
        // 同一段落里 Choice/Fallback 往往引用同一张图，只在段落内去重；
        // 不同段落 / 表格 / 页眉重复使用同一图片必须都展示。
        final Set<String> paraRich = new HashSet<String>();
        final List<List<String>> rows = new ArrayList<List<String>>();
        final List<String> row = new ArrayList<String>();
        return new Handler() {
            public void start(String name, Map<String, String> attrs) {
                if (name.equals("w:tbl")) { rows.clear(); inTbl[0] = true; }
                else if (name.equals("w:tr")) { row.clear(); inTr[0] = true; }
                else if (name.equals("w:tc")) { cell.setLength(0); inTc[0] = true; }
                else if (name.equals("w:p")) {
                    flushText();
                    para.setLength(0);
                    style.setLength(0);
                    paraRich.clear();
                }
                else if (name.equals("w:pStyle")) {
                    String v = attrs.get("val");
                    if (v == null) v = attrs.get("w:val");
                    if (v != null) style.append(v);
                } else if (name.equals("w:del") || name.equals("w:moveFrom")) inDel[0] = true;
                else if (name.equals("w:t")) inT[0] = true;
                else if (name.equals("w:tab")) target().append('\t');
                else if (name.equals("w:br") || name.equals("w:cr")) target().append('\n');
                else if (local(name).equals("blip") || local(name).equals("imagedata")) {
                    String part = resolveRel(rels, relAttr(attrs), baseDir);
                    if (part != null && isImagePart(part)) {
                        String key = "I|" + part;
                        // 同一段落里如果换了另一张图，再出现前一张图应视为新的排版位置；
                        // 只有 Choice/Fallback 连续引用同一张图才当作重复跳过。
                        if (!paraRich.isEmpty() && !paraRich.contains(key)) paraRich.clear();
                        if (paraRich.add(key)) {
                            flushText();  // 保持「文字 → 图片 → 文字」的原始顺序
                            addImageBlock(blocks, part);
                        }
                    }
                } else if (local(name).equals("chart")) {
                    String part = resolveRel(rels, relAttr(attrs), baseDir);
                    if (part != null && paraRich.add("C|" + part)) {
                        flushText();
                        try {
                            blocks.add(map("type", "chart", "chart", chartData(zf, part), "src", part));
                        } catch (IOException ignored) { /* 图表数据解析失败就跳过该图表，不影响其余内容 */ }
                    }
                }
            }
            /** 把之前累积的文字先落成块，避免图片全部挤到段落前面。 */
            private void flushText() {
                String s = cleanLine(para.toString());
                if (s.isEmpty()) return;
                if (inTc[0]) {
                    if (cell.length() > 0) cell.append('\n');
                    cell.append(s);
                } else if (emitText) {
                    String st = style.toString();
                    String type = st.toLowerCase(Locale.ROOT).contains("heading") || st.startsWith("标题")
                            ? "heading" : "paragraph";
                    Map<String, Object> b = map("type", type, "text", s);
                    if (!st.isEmpty()) b.put("style", st);
                    blocks.add(b);
                }
                para.setLength(0);
            }
            private StringBuilder target() {
                return inTc[0] ? cell : para;
            }
            public void text(String s) {
                if (!inDel[0] && inT[0]) target().append(s);
            }
            public void end(String name) {
                if (name.equals("w:t")) inT[0] = false;
                else if (name.equals("w:del") || name.equals("w:moveFrom")) inDel[0] = false;
                else if (name.equals("w:p")) flushText();
                else if (name.equals("w:tc")) {
                    row.add(cleanLine(cell.toString()));
                    inTc[0] = false;
                    cell.setLength(0);
                } else if (name.equals("w:tr")) {
                    rows.add(new ArrayList<String>(row));
                    inTr[0] = false;
                } else if (name.equals("w:tbl")) {
                    if (!rows.isEmpty() && emitText) blocks.add(map("type", "table", "rows", rows));
                    inTbl[0] = false;
                }
            }
        };
    }

    @SuppressWarnings("unchecked")
    private static void appendWordSection(ZipFile zf, String name, String label,
                                          List<Map<String, Object>> blocks,
                                          Map<String, Object> r) throws IOException {
        InputStream in = readPartStream(zf, name);
        if (in == null) return;
        StringBuilder sb = new StringBuilder();
        try {
            parse(in, wordHandler(sb));
        } catch (IOException e) {
            warnings(r).add("已跳过损坏的" + label + "：" + oneLine(e.getMessage()));
            return;
        } finally {
            close(in);
        }
        String t = collapseBlank(sb.toString()).trim();
        if (!t.isEmpty()) blocks.add(map("type", "section", "label", label, "text", t));
        // v3.10.7：页眉/页脚/脚注里的图片此前完全丢失。用同一套富内容 handler
        // 再读一遍，但 emitText=false，文字仍由上面的 section 块承载，避免重复。
        int slash = name.lastIndexOf('/');
        String dir = slash >= 0 ? name.substring(0, slash + 1) : "";
        Map<String, String> rels = relsOf(zf, dir + "_rels/" + baseName(name) + ".rels");
        InputStream rich = readPartStream(zf, name);
        if (rich == null) return;
        try {
            parse(rich, wordStructureHandler(blocks, zf, rels, dir, false));
        } catch (IOException e) {
            warnings(r).add("已跳过" + label + "富内容：" + oneLine(e.getMessage()));
        } finally {
            close(rich);
        }
    }

    @SuppressWarnings("unchecked")
    private static void analyzeExcel(ZipFile zf, Map<String, Object> r) throws IOException {
        SharedStrings shared = readShared(zf);
        if (shared.cut) warnings(r).add("共享字符串表过大，已截断；部分文本单元格可能为空");
        List<Map<String, String>> sheetAttrs = sheetAttrs(zf);
        List<String> parts = sortedNames(zf, "^xl/worksheets/sheet\\d+\\.xml$");
        if (parts.isEmpty()) throw new IOException("xlsx 内没有工作表（xl/worksheets/ 为空）");
        List<Map<String, Object>> sheets = new ArrayList<Map<String, Object>>();
        r.put("sheets", sheets);
        int formulaTotal = 0;
        for (int i = 0; i < parts.size(); i++) {
            Map<String, String> attr = i < sheetAttrs.size() ? sheetAttrs.get(i) : null;
            String name = attr != null && attr.get("name") != null
                    ? attr.get("name") : parts.get(i);
            Map<String, Object> sheet = map(
                    "name", name,
                    "state", attr != null && attr.get("state") != null ? attr.get("state") : "visible",
                    "rows", new ArrayList<List<String>>(),
                    "cells", new ArrayList<List<Map<String, Object>>>(),
                    "merged", new ArrayList<Map<String, Object>>());
            sheets.add(sheet);
            InputStream in = readPartStream(zf, parts.get(i));
            if (in == null) {
                sheet.put("error", "工作表部件缺失: " + parts.get(i));
                warnings(r).add(String.valueOf(sheet.get("error")));
                continue;
            }
            try {
                parse(in, excelStructureHandler(shared.values, sheet, warnings(r)));
            } catch (IOException e) {
                sheet.put("error", oneLine(e.getMessage()));
                warnings(r).add("工作表 " + name + " 读取失败：" + oneLine(e.getMessage()));
            } finally {
                close(in);
            }
            Object fc = sheet.get("formulaCount");
            if (!(fc instanceof Integer)) {
                int n = 0;
                Object cs = sheet.get("cells");
                if (cs instanceof List) {
                    for (Object rowObj : (List<?>) cs) {
                        if (!(rowObj instanceof List)) continue;
                        for (Object cellObj : (List<?>) rowObj) {
                            if (cellObj instanceof Map && ((Map<?, ?>) cellObj).get("f") != null) n++;
                        }
                    }
                }
                sheet.put("formulaCount", n);
                fc = n;
            }
            if (fc instanceof Integer) formulaTotal += (Integer) fc;
        }
        r.put("formulaCount", formulaTotal);
        appendExcelImages(zf, parts, sheets, r);
    }

    /**
     * v3.10.7：Excel 插图识别。旧版只抽单元格，工作表里嵌入的图片全部丢失。
     * 通过 sheet rels 找到 drawing，再由 drawing rels 映射到真实图片部件。
     */
    @SuppressWarnings("unchecked")
    private static void appendExcelImages(ZipFile zf, List<String> sheetParts,
                                          List<Map<String, Object>> sheets,
                                          Map<String, Object> r) throws IOException {
        boolean any = false;
        Pattern blip = Pattern.compile("<(?:[A-Za-z0-9]+:)?blip\\b([^>]*)>", Pattern.DOTALL);
        for (int i = 0; i < sheetParts.size() && i < sheets.size(); i++) {
            String part = sheetParts.get(i);
            int slash = part.lastIndexOf('/');
            String dir = slash >= 0 ? part.substring(0, slash + 1) : "";
            Map<String, String> rels = relsOf(zf, dir + "_rels/" + baseName(part) + ".rels");
            String drawing = null;
            for (Map.Entry<String, String> e : rels.entrySet()) {
                String t = e.getValue();
                if (t.contains("drawing") && t.endsWith(".xml")) {
                    drawing = resolveRel(rels, e.getKey(), dir);
                    break;
                }
            }
            List<String> images = new ArrayList<String>();
            if (drawing != null) {
                int ds = drawing.lastIndexOf('/');
                String ddir = ds >= 0 ? drawing.substring(0, ds + 1) : "";
                Map<String, String> dRels = relsOf(zf, ddir + "_rels/" + baseName(drawing) + ".rels");
                String xml = smallText(zf, drawing, 8L * 1024 * 1024);
                if (xml != null) {
                    Matcher m = blip.matcher(xml);
                    while (m.find() && images.size() < 64) {
                        String p = resolveRel(dRels, attrOf(m.group(1), "embed", "link", "id"), ddir);
                        if (p != null && isImagePart(p)) images.add(p);
                    }
                }
            }
            sheets.get(i).put("images", images);
            if (!images.isEmpty()) any = true;
        }
        // 有些老文件只有 media 部件、drawing 关系缺失；作为兜底展示，不让图片凭空消失。
        if (!any) {
            List<String> media = new ArrayList<String>();
            for (String n : sortedNames(zf, "^xl/media/.+")) if (isImagePart(n)) media.add(n);
            if (!media.isEmpty()) r.put("images", media);
        }
    }

    /**
     * Excel 结构化处理器（v3.10.0）：
     *  - <f> 公式文本（含 shared / array 公式还原）、<v> 缓存值、t 单元格类型、s 样式序号；
     *  - <mergeCells> 合并区域、<dimension> 使用范围；
     *  - rows 继续保留纯字符串，老前端 / structureText / 测试语义不变；
     *  - cells 是并行的富单元格矩阵，前端据此显示公式栏与 fx 标记。
     */
    @SuppressWarnings("unchecked")
    private static Handler excelStructureHandler(final List<String> shared,
                                                 final Map<String, Object> sheet,
                                                 final List<String> warnings) {
        final List<List<String>> rows = (List<List<String>>) sheet.get("rows");
        final List<List<Map<String, Object>>> cellRows =
                (List<List<Map<String, Object>>>) sheet.get("cells");
        final List<Map<String, Object>> merged = (List<Map<String, Object>>) sheet.get("merged");
        final List<String> cur = new ArrayList<String>();
        final List<Map<String, Object>> curCells = new ArrayList<Map<String, Object>>();
        final Map<String, String> sharedFormulas = new LinkedHashMap<String, String>();
        final boolean[] truncated = {false};
        final int[] cells = {0};
        final int[] formulas = {0};
        final String[] type = {""}, ref = {null}, style = {null};
        final String[] formula = {null}, fType = {null}, fSi = {null};
        final StringBuilder val = new StringBuilder();
        final StringBuilder fText = new StringBuilder();
        final boolean[] inV = {false}, inInline = {false}, inF = {false};
        return new Handler() {
            public void start(String name, Map<String, String> attrs) {
                if (name.equals("row")) {
                    cur.clear();
                    curCells.clear();
                } else if (name.equals("c")) {
                    ref[0] = attrs.get("r");
                    type[0] = attrs.get("t") == null ? "" : attrs.get("t");
                    style[0] = attrs.get("s");
                    val.setLength(0);
                    fText.setLength(0);
                    formula[0] = null;
                    fType[0] = null;
                    fSi[0] = null;
                    inV[0] = false;
                    inInline[0] = false;
                    inF[0] = false;
                } else if (name.equals("v")) inV[0] = true;
                else if (name.equals("is")) inInline[0] = true;
                else if (name.equals("f")) {
                    inF[0] = true;
                    fText.setLength(0);
                    fType[0] = attrs.get("t");
                    fSi[0] = attrs.get("si");
                } else if (name.equals("dimension") && sheet.get("dimension") == null) {
                    sheet.put("dimension", attrs.get("ref"));
                } else if (name.equals("mergeCell") && attrs.get("ref") != null) {
                    Map<String, Object> range = cellRange(attrs.get("ref"));
                    if (range != null && merged.size() < MAX_STRUCT_CELLS) merged.add(range);
                }
            }
            public void text(String s) {
                if (inF[0]) fText.append(s);
                else if (inV[0] || inInline[0]) val.append(s);
            }
            public void end(String name) {
                if (name.equals("f")) {
                    inF[0] = false;
                    String raw = fText.toString();
                    String si = fSi[0];
                    // shared 公式只有主单元格写正文，跟随者只带 si；按 si 还原，避免公式丢失
                    if (si != null && !si.isEmpty() && raw.isEmpty()) {
                        raw = sharedFormulas.get(si);
                    } else if (si != null && !si.isEmpty() && !sharedFormulas.containsKey(si)) {
                        sharedFormulas.put(si, raw);
                    }
                    if (!raw.isEmpty()) formula[0] = raw;
                } else if (name.equals("v") || name.equals("is")) {
                    inV[0] = false;
                    inInline[0] = false;
                } else if (name.equals("c")) {
                    String v = val.toString();
                    String t = type[0];
                    if ("s".equals(t)) {
                        try { v = shared.get(Integer.parseInt(v.trim())); } catch (Exception ignored) { /* 非法数字按缺省值处理 */ }
                    } else if ("b".equals(t)) v = "1".equals(v) ? "TRUE" : "FALSE";
                    String shown = v.replace('\t', ' ').replace('\n', ' ');
                    int col = colOf(ref[0], cur.size());
                    if (col >= MAX_COLS) { truncated[0] = true; return; }
                    while (cur.size() <= col) cur.add("");
                    while (curCells.size() <= col) curCells.add(null);
                    cur.set(col, shown);
                    Map<String, Object> cell = map("ref", ref[0] == null ? "" : ref[0],
                            "v", shown, "t", t);
                    if (formula[0] != null) {
                        cell.put("f", formula[0]);
                        formulas[0]++;
                    }
                    if (style[0] != null) cell.put("s", style[0]);
                    curCells.set(col, cell);
                    if (++cells[0] > MAX_STRUCT_CELLS) truncated[0] = true;
                } else if (name.equals("row")) {
                    if (truncated[0] || rows.size() >= MAX_STRUCT_ROWS) {
                        truncated[0] = true;
                        return;
                    }
                    rows.add(new ArrayList<String>(cur));
                    cellRows.add(new ArrayList<Map<String, Object>>(curCells));
                } else if (name.equals("worksheet")) {
                    sheet.put("formulaCount", formulas[0]);
                    sheet.put("truncated", truncated[0]);
                    if (truncated[0]) warnings.add("工作表 " + str(sheet.get("name"))
                            + " 超过预览上限，已截断");
                }
            }
        };
    }

    /** 解析 "A1:B2" 为可序列化的合并区域描述。 */
    private static Map<String, Object> cellRange(String ref) {
        int colon = ref.indexOf(':');
        String a = colon > 0 ? ref.substring(0, colon) : ref;
        String b = colon > 0 ? ref.substring(colon + 1) : ref;
        int r1 = rowOf(a), r2 = rowOf(b);
        int c1 = colOf(a, -1), c2 = colOf(b, -1);
        if (c1 < 0 || c2 < 0 || r1 < 1 || r2 < 1) return null;
        return map("ref", ref, "r1", r1, "c1", c1, "r2", r2, "c2", c2);
    }

    private static int rowOf(String ref) {
        int n = 0;
        boolean any = false;
        for (int i = 0; i < ref.length(); i++) {
            char c = ref.charAt(i);
            if (c >= '0' && c <= '9') {
                any = true;
                n = n * 10 + (c - '0');
            } else if (any) break;
        }
        return any ? n : 0;
    }

    @SuppressWarnings("unchecked")
    private static void analyzePpt(ZipFile zf, Map<String, Object> r) throws IOException {
        List<String> parts = sortedNames(zf, "^ppt/slides/slide\\d+\\.xml$");
        if (parts.isEmpty()) throw new IOException("pptx 内没有幻灯片（ppt/slides/ 为空）");
        List<Map<String, Object>> slides = new ArrayList<Map<String, Object>>();
        r.put("slides", slides);
        for (int i = 0; i < parts.size(); i++) {
            Map<String, Object> slide = map("index", i + 1, "lines", new ArrayList<String>());
            slides.add(slide);
            InputStream in = readPartStream(zf, parts.get(i));
            if (in == null) {
                slide.put("error", "部件缺失");
                continue;
            }
            StringBuilder sb = new StringBuilder();
            try {
                parse(in, pptHandler(sb));
            } catch (IOException e) {
                slide.put("error", oneLine(e.getMessage()));
                warnings(r).add("幻灯片 " + (i + 1) + " 读取失败：" + oneLine(e.getMessage()));
            } finally {
                close(in);
            }
            slide.put("lines", linesOf(collapseBlank(sb.toString())));
            appendSlideRich(zf, parts.get(i), slide);
        }
        List<String> notes = sortedNames(zf, "^ppt/notesSlides/notesSlide\\d+\\.xml$");
        for (int i = 0; i < notes.size() && i < slides.size(); i++) {
            InputStream in = readPartStream(zf, notes.get(i));
            if (in == null) continue;
            StringBuilder sb = new StringBuilder();
            try {
                parse(in, pptHandler(sb));
            } catch (Exception ignored) {
                continue;
            } finally {
                close(in);
            }
            List<String> lines = linesOf(collapseBlank(sb.toString()).trim());
            if (!lines.isEmpty()) ((Map<String, Object>) slides.get(i)).put("notes", lines);
        }
    }

    @SuppressWarnings("unchecked")
    private static void analyzeOdf(ZipFile zf, Map<String, Object> r) throws IOException {
        InputStream in = readPartStream(zf, "content.xml");
        if (in == null) throw new IOException("ODF 文档缺少 content.xml");
        StringBuilder sb = new StringBuilder();
        try {
            parse(in, new Handler() {
                public void start(String name, Map<String, String> attrs) {
                    if (name.equals("text:h")) sb.append("\n## ");
                    else if (name.equals("table:table-cell")) sb.append('\t');
                }
                public void text(String s) { sb.append(s); }
                public void end(String name) {
                    if (name.equals("text:p") || name.equals("text:h") || name.equals("table:table-row"))
                        sb.append('\n');
                }
            });
        } finally {
            close(in);
        }
        List<Map<String, Object>> chapters = new ArrayList<Map<String, Object>>();
        chapters.add(map("title", "正文", "lines", linesOf(collapseBlank(sb.toString()))));
        r.put("chapters", chapters);
    }

    /** PPT 单页的图片 / 图表：从 slide rels 映射真实部件。 */
    @SuppressWarnings("unchecked")
    private static void appendSlideRich(ZipFile zf, String part, Map<String, Object> slide) {
        try {
            String dir = part.contains("/") ? part.substring(0, part.lastIndexOf('/') + 1) : "";
            String relPart = dir + "_rels/" + baseName(part) + ".rels";
            Map<String, String> rels = relsOf(zf, relPart);
            String xml = smallText(zf, part, 8L * 1024 * 1024);
            if (xml == null) return;
            List<String> images = new ArrayList<String>();
            Matcher mb = Pattern.compile("<(?:[A-Za-z0-9]+:)?blip\\b([^>]*)>", Pattern.DOTALL).matcher(xml);
            while (mb.find()) {
                String p = resolveRel(rels, attrOf(mb.group(1), "embed", "link", "id"), dir);
                // v3.10.7：同一张图片在同一页 repeated 使用也是有效内容，不再全局去重。
                if (p != null && isImagePart(p) && images.size() < 64) images.add(p);
            }
            if (!images.isEmpty()) slide.put("images", images);
            List<Map<String, Object>> charts = new ArrayList<Map<String, Object>>();
            Matcher mc = Pattern.compile("<(?:[A-Za-z0-9]+:)?chart\\b([^>]*)>", Pattern.DOTALL).matcher(xml);
            while (mc.find()) {
                String p = resolveRel(rels, attrOf(mc.group(1), "id", "embed"), dir);
                if (p == null) continue;
                try {
                    charts.add(map("src", p, "chart", chartData(zf, p)));
                } catch (IOException ignored) { /* 图表数据解析失败就跳过该图表，不影响其余内容 */ }
                if (charts.size() >= 32) break;
            }
            if (!charts.isEmpty()) slide.put("charts", charts);
        } catch (IOException ignored) {
            // 单页富内容失败不影响正文
        }
    }

    private static String attrOf(String tagAttrs, String... names) {
        for (String n : names) {
            Matcher m = Pattern.compile("(?:[A-Za-z0-9]+:)?\\Q" + n + "\\E\\s*=\\s*\"([^\"]*)\""
                    + "|" + "(?:[A-Za-z0-9]+:)?\\Q" + n + "\\E\\s*=\\s*'([^']*)'").matcher(tagAttrs);
            if (m.find()) return m.group(1) != null ? m.group(1) : m.group(2);
        }
        return null;
    }

    /** ODS 多工作表结构化解析（v3.10.0）：与 xlsx 共用 sheets/cells 渲染路径。 */
    @SuppressWarnings("unchecked")
    private static void analyzeOds(ZipFile zf, Map<String, Object> r) throws IOException {
        InputStream in = readPartStream(zf, "content.xml");
        if (in == null) throw new IOException("ODS 文档缺少 content.xml");
        final List<Map<String, Object>> sheets = new ArrayList<Map<String, Object>>();
        final int[] cells = {0};
        try {
            parse(in, new Handler() {
                List<List<String>> rows = new ArrayList<List<String>>();
                List<List<Map<String, Object>>> cellRows = new ArrayList<List<Map<String, Object>>>();
                List<String> row = new ArrayList<String>();
                List<Map<String, Object>> cellRow = new ArrayList<Map<String, Object>>();
                StringBuilder cell = new StringBuilder();
                String sheetName = "";
                int colRepeat = 1, rowRepeat = 1;
                boolean inTable = false;

                public void start(String name, Map<String, String> attrs) {
                    String n = local(name);
                    if (n.equals("table")) {
                        sheetName = attr(attrs, "name");
                        if (sheetName == null || sheetName.isEmpty()) sheetName = "Sheet " + (sheets.size() + 1);
                        rows = new ArrayList<List<String>>();
                        cellRows = new ArrayList<List<Map<String, Object>>>();
                        inTable = true;
                    } else if (n.equals("table-row") && inTable) {
                        row = new ArrayList<String>();
                        cellRow = new ArrayList<Map<String, Object>>();
                        rowRepeat = repeat(attr(attrs, "number-rows-repeated"));
                    } else if ((n.equals("table-cell") || n.equals("covered-table-cell")) && inTable) {
                        cell.setLength(0);
                        colRepeat = repeat(attr(attrs, "number-columns-repeated"));
                    }
                }

                public void text(String s) { cell.append(s); }

                public void end(String name) {
                    String n = local(name);
                    if (n.equals("p")) cell.append('\n');
                    else if ((n.equals("table-cell") || n.equals("covered-table-cell")) && inTable) {
                        String v = collapseBlank(cell.toString()).trim();
                        for (int i = 0; i < colRepeat && i < MAX_COLS; i++) {
                            row.add(v);
                            cellRow.add(map("ref", colName(cells[0]) + (rows.size() + 1), "v", v, "t", ""));
                            cells[0]++;
                        }
                    } else if (n.equals("table-row") && inTable) {
                        for (int i = 0; i < rowRepeat && rows.size() < MAX_STRUCT_ROWS; i++) {
                            rows.add(new ArrayList<String>(row));
                            cellRows.add(new ArrayList<Map<String, Object>>(cellRow));
                        }
                        if (cells[0] > MAX_STRUCT_CELLS) cells[0] = MAX_STRUCT_CELLS;
                    } else if (n.equals("table") && inTable) {
                        Map<String, Object> s = map("name", sheetName, "state", "visible",
                                "rows", rows, "cells", cellRows,
                                "merged", new ArrayList<Map<String, Object>>(), "formulaCount", 0);
                        sheets.add(s);
                        inTable = false;
                    }
                }
            });
        } finally {
            close(in);
        }
        if (sheets.isEmpty()) throw new IOException("ODS 内没有工作表");
        r.put("sheets", sheets);
    }

    private static String local(String name) {
        if (name == null) return "";
        int c = name.indexOf(':');
        return c >= 0 ? name.substring(c + 1) : name;
    }

    private static String attr(Map<String, String> attrs, String name) {
        String v = attrs.get(name);
        if (v != null) return v;
        for (Map.Entry<String, String> e : attrs.entrySet()) {
            if (local(e.getKey()).equals(name)) return e.getValue();
        }
        return null;
    }

    private static int repeat(String s) {
        if (s == null) return 1;
        try {
            int n = Integer.parseInt(s.trim());
            return n < 1 ? 1 : Math.min(n, 4096);
        } catch (Exception e) {
            return 1;
        }
    }

    private static String colName(int i) {
        StringBuilder sb = new StringBuilder();
        int n = i + 1;
        while (n > 0) {
            int m = (n - 1) % 26;
            sb.insert(0, (char) ('A' + m));
            n = (n - 1) / 26;
        }
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private static void analyzeEpub(ZipFile zf, Map<String, Object> r) throws IOException {
        List<String> parts = sortedNames(zf, ".*\\.(x?html|htm|ncx)$");
        if (parts.isEmpty()) throw new IOException("EPUB 内没有 HTML 章节");
        List<Map<String, Object>> chapters = new ArrayList<Map<String, Object>>();
        r.put("chapters", chapters);
        for (String p : parts) {
            InputStream in = readPartStream(zf, p);
            if (in == null) continue;
            StringBuilder sb = new StringBuilder();
            try {
                parse(in, htmlHandler(sb));
            } catch (IOException e) {
                warnings(r).add("章节 " + p + " 读取失败：" + oneLine(e.getMessage()));
                continue;
            } finally {
                close(in);
            }
            String t = collapseBlank(sb.toString()).trim();
            if (!t.isEmpty()) chapters.add(map("title", p, "lines", linesOf(t)));
            if (sb.length() > MAX_OUTPUT) break;
        }
        if (chapters.isEmpty()) throw new IOException("EPUB 章节均为空");
    }

    /** 结构化结果回退成纯文本，保证既有 text 消费方继续工作。 */
    @SuppressWarnings("unchecked")
    private static String structureText(Map<String, Object> r) {
        StringBuilder sb = new StringBuilder();
        Object blocks = r.get("blocks");
        if (blocks instanceof List) {
            for (Object o : (List<Object>) blocks) {
                if (!(o instanceof Map)) continue;
                Map<String, Object> b = (Map<String, Object>) o;
                String type = str(b.get("type"));
                if ("table".equals(type)) {
                    Object rows = b.get("rows");
                    if (rows instanceof List) {
                        for (Object rowObj : (List<Object>) rows) {
                            if (rowObj instanceof List) sb.append(join((List<String>) rowObj, '\t')).append('\n');
                        }
                    }
                } else {
                    String label = str(b.get("label"));
                    if (!label.isEmpty()) sb.append("===== ").append(label).append(" =====\n");
                    String text = str(b.get("text"));
                    if (!text.isEmpty()) sb.append(text).append('\n');
                }
            }
        }
        Object sheets = r.get("sheets");
        if (sheets instanceof List) {
            for (Object o : (List<Object>) sheets) {
                if (!(o instanceof Map)) continue;
                Map<String, Object> s = (Map<String, Object>) o;
                sb.append("===== 工作表: ").append(str(s.get("name"))).append(" =====\n");
                Object rows = s.get("rows");
                if (rows instanceof List) {
                    for (Object rowObj : (List<Object>) rows) {
                        if (rowObj instanceof List) sb.append(join((List<String>) rowObj, '\t')).append('\n');
                    }
                }
            }
        }
        Object slides = r.get("slides");
        if (slides instanceof List) {
            for (Object o : (List<Object>) slides) {
                if (!(o instanceof Map)) continue;
                Map<String, Object> s = (Map<String, Object>) o;
                sb.append("===== 幻灯片 ").append(o == null ? "?" : str(s.get("index"))).append(" =====\n");
                appendLines(sb, s.get("lines"));
                Object notes = s.get("notes");
                if (notes instanceof List && !((List<?>) notes).isEmpty()) {
                    sb.append("===== 备注 ").append(str(s.get("index"))).append(" =====\n");
                    appendLines(sb, notes);
                }
            }
        }
        Object chapters = r.get("chapters");
        if (chapters instanceof List) {
            for (Object o : (List<Object>) chapters) {
                if (!(o instanceof Map)) continue;
                Map<String, Object> c = (Map<String, Object>) o;
                sb.append("===== ").append(str(c.get("title"))).append(" =====\n");
                appendLines(sb, c.get("lines"));
            }
        }
        return sb.toString();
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
        SharedStrings shared = readShared(zf);
        List<String> sheetNames = sheetNames(zf);
        List<String> sheets = sortedNames(zf, "^xl/worksheets/sheet\\d+\\.xml$");
        if (sheets.isEmpty()) throw new IOException("xlsx 内没有工作表（xl/worksheets/ 为空）");
        StringBuilder sb = new StringBuilder();
        for (int si = 0; si < sheets.size(); si++) {
            String name = si < sheetNames.size() ? sheetNames.get(si) : sheets.get(si);
            sb.append("===== 工作表: ").append(name).append(" =====\n");
            ExcelHandler eh = new ExcelHandler(shared.values, sb);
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
        if (shared.cut) sb.insert(0, "[共享字符串表过大，已截断；部分文本单元格可能为空]\n");
        return finish(sb);
    }

    /** 共享字符串表：纯文本抽取与结构化解析共用一次解析结果。 */
    private static final class SharedStrings {
        final List<String> values = new ArrayList<String>();
        boolean cut = false;
    }

    private static SharedStrings readShared(ZipFile zf) throws IOException {
        SharedStrings out = new SharedStrings();
        final long[] chars = {0};
        InputStream ss = readPartStream(zf, "xl/sharedStrings.xml");
        if (ss == null) return out;
        try {
            parse(ss, new Handler() {
                final StringBuilder cur = new StringBuilder();
                boolean inSi = false;
                public void start(String name, Map<String, String> attrs) {
                    if (name.equals("si")) { cur.setLength(0); inSi = true; }
                }
                public void text(String s) {
                    if (!inSi) return;
                    chars[0] += s.length();
                    if (chars[0] <= MAX_SHARED_CHARS) cur.append(s);
                    else out.cut = true;
                }
                public void end(String name) {
                    if (name.equals("si")) {
                        if (out.values.size() < MAX_SHARED) out.values.add(cur.toString());
                        else out.cut = true;
                        inSi = false;
                    }
                }
            });
        } catch (IOException e) {
            // 共享字符串表坏了：仍尽量输出数字单元格，不让整个表打不开
            out.cut = true;
        } finally {
            close(ss);
        }
        return out;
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
                    try { v = shared.get(Integer.parseInt(v.trim())); } catch (Exception ignored) { /* 非法数字按缺省值处理 */ }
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
        for (Map<String, String> a : sheetAttrs(zf)) {
            if (a.get("name") != null) out.add(a.get("name"));
        }
        return out;
    }

    /** 工作表元信息：名称 / 可见状态 / sheetId，供结构化预览识别隐藏 sheet。 */
    private static List<Map<String, String>> sheetAttrs(ZipFile zf) throws IOException {
        final List<Map<String, String>> out = new ArrayList<Map<String, String>>();
        InputStream in = readPartStream(zf, "xl/workbook.xml");
        if (in == null) return out;
        try {
            parse(in, new Handler() {
                public void start(String name, Map<String, String> attrs) {
                    if (name.equals("sheet") && attrs.get("name") != null) {
                        Map<String, String> a = new LinkedHashMap<String, String>();
                        a.put("name", xmlUnescape(attrs.get("name")));
                        String state = attrs.get("state");
                        a.put("state", state == null ? "visible" : state);
                        if (attrs.get("sheetId") != null) a.put("sheetId", attrs.get("sheetId"));
                        out.add(a);
                    }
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

    // ---------------- 内嵌图片 / 图表 / 附件（v3.10.1） ----------------

    /** 读取 *_rels/*.rels，返回 rId -> 部件相对路径。 */
    @SuppressWarnings("unchecked")
    private static Map<String, String> relsOf(ZipFile zf, String part) throws IOException {
        Map<String, String> out = new LinkedHashMap<String, String>();
        InputStream in = readPartStream(zf, part);
        if (in == null) return out;
        try {
            parse(in, new Handler() {
                public void start(String name, Map<String, String> attrs) {
                    if (!local(name).equals("Relationship")) return;
                    String id = attrs.get("Id");
                    String target = attrs.get("Target");
                    if (id != null && target != null) out.put(id, target.replace('\\', '/'));
                }
                public void text(String s) { }
                public void end(String name) { }
            });
        } catch (IOException ignored) {
            // 关系表坏了就当没有内嵌资源，正文仍可读
        } finally {
            close(in);
        }
        return out;
    }

    private static String relAttr(Map<String, String> attrs) {
        String v = attrs.get("embed");
        if (v == null) v = attrs.get("r:embed");
        if (v == null) v = attrs.get("id");
        if (v == null) v = attrs.get("r:id");
        if (v == null) v = attrs.get("link");
        if (v == null) v = attrs.get("r:link");
        return v;
    }

    private static String resolveRel(Map<String, String> rels, String id, String baseDir) {
        if (id == null || rels == null) return null;
        String target = rels.get(id);
        if (target == null) return null;
        int frag = target.indexOf('#');
        if (frag >= 0) target = target.substring(0, frag);
        // v3.10.7：以 / 开头是包内绝对路径，不能再拼 baseDir，
        // 否则 /word/media/x.png 会错拼成 word/word/media/x.png，图片就“凭空消失”。
        if (target.startsWith("/")) return target.substring(1);
        if (target.startsWith("../")) {
            String b = baseDir;
            while (target.startsWith("../") && b.endsWith("/")) {
                b = b.substring(0, b.length() - 1);
                int slash = b.lastIndexOf('/');
                b = slash >= 0 ? b.substring(0, slash + 1) : "";
                target = target.substring(3);
            }
            return b + target;
        }
        return baseDir + target;
    }

    private static boolean isImagePart(String part) {
        String n = part.toLowerCase(Locale.ROOT);
        return n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg")
                || n.endsWith(".gif") || n.endsWith(".bmp") || n.endsWith(".webp")
                || n.endsWith(".svg") || n.endsWith(".emf") || n.endsWith(".wmf")
                || n.endsWith(".tiff");
    }

    @SuppressWarnings("unchecked")
    private static void addImageBlock(List<Map<String, Object>> blocks, String part) {
        // 段落内去重由 paraRich 负责；这里只做总量上限，避免异常文档刷屏。
        int images = 0;
        for (Object o : blocks) {
            if (o instanceof Map && "image".equals(((Map<?, ?>) o).get("type"))) images++;
        }
        if (images >= 128) return;
        blocks.add(map("type", "image", "src", part, "name", baseName(part)));
    }

    /** 从 chart XML 抽取标题与 series（名称 / 分类 / 数值），用有界读取防超大图表。 */
    private static Map<String, Object> chartData(ZipFile zf, String part) throws IOException {
        String xml = smallText(zf, part, 8L * 1024 * 1024);
        if (xml == null) throw new IOException("图表部件缺失: " + part);
        List<Map<String, Object>> series = new ArrayList<Map<String, Object>>();
        Matcher ms = Pattern.compile(tagRegex("ser"), Pattern.DOTALL).matcher(xml);
        while (ms.find()) {
            String body = ms.group(2);
            String name = firstTagValue(body, "v");
            List<String> cat = allTagValues(firstTagBody(body, "cat"), "v");
            List<String> val = allTagValues(firstTagBody(body, "val"), "v");
            Map<String, Object> s = map("name", name == null ? "" : name,
                    "categories", cat, "values", val);
            series.add(s);
            if (series.size() >= 64) break;
        }
        String title = join(allTagValues(firstTagBody(xml, "title"), "t"), " ");
        return map("title", title, "series", series);
    }

    /** 收集 OLE / 附件部件，前端可下载后用原软件打开。 */
    @SuppressWarnings("unchecked")
    private static void collectAttachments(ZipFile zf, Map<String, Object> r) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        Enumeration<? extends ZipEntry> en = zf.entries();
        while (en.hasMoreElements()) {
            ZipEntry e = en.nextElement();
            String p = e.getName();
            String n = p.toLowerCase(Locale.ROOT);
            if (n.contains("/embeddings/") || n.contains("/attachments/")) {
                Map<String, Object> a = map("path", p, "name", baseName(p),
                        "size", Math.max(0L, e.getSize()));
                a.put("kind", isImagePart(p) ? "image"
                        : (n.endsWith(".xlsx") || n.endsWith(".xls") ? "excel"
                        : (n.endsWith(".docx") || n.endsWith(".doc") ? "word"
                        : (n.endsWith(".pptx") || n.endsWith(".ppt") ? "ppt" : "binary"))));
                out.add(a);
                if (out.size() >= 256) break;
            }
        }
        r.put("attachments", out);
    }

    private static String smallText(ZipFile zf, String part, long max) throws IOException {
        ZipEntry e = zf.getEntry(part);
        if (e == null) return null;
        if (e.getSize() > max) throw new IOException("部件过大，已跳过: " + part);
        InputStream in = zf.getInputStream(e);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try {
            byte[] buf = new byte[8192];
            int n;
            long got = 0;
            while ((n = in.read(buf)) > 0) {
                got += n;
                if (got > max) throw new IOException("部件过大，已跳过: " + part);
                bos.write(buf, 0, n);
            }
        } finally {
            close(in);
        }
        return new String(bos.toByteArray(), java.nio.charset.Charset.forName("UTF-8"));
    }

    private static String tagRegex(String tag) {
        return "<(?:(?:[A-Za-z0-9]+):)?" + tag + "\\b([^>]*)>(.*?)</(?:(?:[A-Za-z0-9]+):)?" + tag + ">";
    }

    private static String firstTagBody(String xml, String tag) {
        Matcher m = Pattern.compile(tagRegex(tag), Pattern.DOTALL).matcher(xml);
        return m.find() ? m.group(2) : "";
    }

    private static String firstTagValue(String xml, String tag) {
        List<String> v = allTagValues(xml, tag);
        return v.isEmpty() ? null : v.get(0);
    }

    private static List<String> allTagValues(String xml, String tag) {
        List<String> out = new ArrayList<String>();
        Matcher m = Pattern.compile("<(?:(?:[A-Za-z0-9]+):)?" + tag + "\\b[^>]*>(.*?)</(?:(?:[A-Za-z0-9]+):)?" + tag + ">",
                Pattern.DOTALL).matcher(xml);
        while (m.find()) {
            String v = xmlUnescape(m.group(1).trim());
            if (!v.isEmpty()) out.add(v);
        }
        return out;
    }

    private static String join(List<String> list, String sep) {
        StringBuilder sb = new StringBuilder();
        for (String s : list) {
            if (sb.length() > 0) sb.append(sep);
            sb.append(s);
        }
        return sb.toString();
    }

    private static String baseName(String p) {
        String n = String.valueOf(p == null ? "" : p).replace('\\', '/');
        int i = n.lastIndexOf('/');
        return i >= 0 ? n.substring(i + 1) : n;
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
        } catch (IllegalArgumentException ignored) { /* 属性不支持时保持默认值 */ }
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
            try { r.close(); } catch (Exception ignored) { /* 关闭失败无需处理 */ }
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
        try { in.close(); } catch (IOException ignored) { /* 关闭失败无需处理 */ }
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

    /** 构造 Json.write 可直接序列化的 Map（kv 必须成对）。 */
    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put(String.valueOf(kv[i]), kv[i + 1]);
        return m;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static String cleanLine(String s) {
        if (s == null) return "";
        return s.replace("\r\n", "\n").replace('\r', '\n').trim();
    }

    private static List<String> linesOf(String s) {
        List<String> out = new ArrayList<String>();
        if (s == null || s.isEmpty()) return out;
        String[] parts = s.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        for (String p : parts) {
            String line = p.trim();
            if (!line.isEmpty()) out.add(line);
        }
        return out;
    }

    private static void appendLines(StringBuilder sb, Object lines) {
        if (!(lines instanceof List)) return;
        for (Object o : (List<?>) lines) sb.append(str(o)).append('\n');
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
