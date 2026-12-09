/**
 * OfficeEdit —— 轻量 OOXML 写回（v3.10.0）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 *
 * 目标：给"基础办公编辑"一个真正可用、又不会毁文件的实现：
 *  - 只改 xlsx 的一个 sheet XML（以及 workbook.xml 的重算标记），其余部件原样流拷贝；
 *  - 单元格写入支持普通值 / 公式；文本用 inlineStr，不碰 sharedStrings，避免索引错位；
 *  - 写完先落临时文件，成功后再原子替换，失败不破坏原文件；
 *  - 单部件 64MB 上限，超大 sheet 直接拒绝，不会把堆吃满。
 *
 * 明确不支持：doc/ppt 富文本写回、xlsb 二进制格式、宏与签名保持。
 */
package cn.wxr.decompiler.core;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

public final class OfficeEdit {
    private static final long MAX_PART = 64L * 1024 * 1024;
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final Pattern CELL = Pattern.compile(
            "(<c\\b[^>]*\\br\\s*=\\s*['\"]" + "(REF)" + "['\"][^>]*)(/>|>(.*?)</c>)", Pattern.DOTALL);
    private static final Pattern T_ATTR = Pattern.compile("\\s+t\\s*=\\s*['\"][^'\"]*['\"]");
    private static final Pattern NUMERIC = Pattern.compile("^-?\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?$");
    private static final Pattern ROW_TAG = Pattern.compile("<row\\b[^>]*\\br\\s*=\\s*['\"](\\d+)['\"][^>]*>");

    private OfficeEdit() {
    }

    /** 是否允许写回：目前只开放 xlsx / xlsm / xltx / xltm。 */
    public static boolean isEditable(File f) {
        if (f == null || !f.isFile()) return false;
        String n = f.getName().toLowerCase(Locale.ROOT);
        return n.endsWith(".xlsx") || n.endsWith(".xlsm")
                || n.endsWith(".xltx") || n.endsWith(".xltm");
    }

    /**
     * 写一个单元格。sheet 用工作表名称（与 /api/document/analyze 返回的一致）。
     * formula=true 时 value 作为公式正文写入，并让 Excel 打开时重算。
     */
    public static File editCell(File file, String sheetName, String ref,
                                String value, boolean formula) throws IOException {
        if (file == null || !file.isFile()) throw new IOException("文件不存在: " + file);
        if (!isEditable(file)) throw new IOException("仅支持 .xlsx/.xlsm/.xltx/.xltm 单元格编辑");
        if (sheetName == null || sheetName.trim().isEmpty()) throw new IOException("缺少 sheet");
        if (!validRef(ref)) throw new IOException("单元格引用不合法: " + ref);
        if (value == null) value = "";

        // v3.10.4：原文件先过结构校验。已经损坏的文件不碰，避免越改越坏。
        List<String> before = OfficeValidator.validate(file);
        if (!before.isEmpty())
            throw new IOException("原文件结构异常，拒绝编辑：" + before.get(0));

        // 写回前留一份可回滚的备份，文件名带时间戳，不覆盖用户其它备份。
        File backup = backupOf(file);
        Files.copy(file.toPath(), backup.toPath());

        ZipFile zf = new ZipFile(file);
        String target;
        try {
            target = sheetPart(zf, sheetName.trim());
            if (target == null) throw new IOException("找不到工作表: " + sheetName);
        } finally {
            zf.close();
        }

        File tmp = File.createTempFile("cc-xlsx-", ".tmp", file.getAbsoluteFile().getParentFile());
        boolean done = false;
        try {
            ZipFile in = new ZipFile(file);
            ZipOutputStream out = new ZipOutputStream(new FileOutputStream(tmp));
            try {
                Enumeration<? extends ZipEntry> en = in.entries();
                while (en.hasMoreElements()) {
                    ZipEntry e = en.nextElement();
                    String name = e.getName();
                    ZipEntry ne = new ZipEntry(name);
                    ne.setTime(e.getTime());
                    out.putNextEntry(ne);
                    if (name.equals(target)) {
                        String xml = readText(in, e);
                        out.write(patchSheet(xml, ref, value, formula).getBytes(UTF8));
                    } else if (name.equals("xl/workbook.xml")) {
                        String xml = readText(in, e);
                        out.write(markRecalc(xml).getBytes(UTF8));
                    } else {
                        copy(in.getInputStream(e), out);
                    }
                    out.closeEntry();
                }
            } finally {
                try { out.close(); } catch (IOException ignored) { /* 关闭失败无需处理 */ }
                try { in.close(); } catch (IOException ignored) { /* 关闭失败无需处理 */ }
            }
            // 关键：先用同一套校验器检查产物，通过后才允许覆盖原文件。
            // 这样即使 patch 逻辑有漏，也不会把用户文件改坏。
            List<String> problems = OfficeValidator.validate(tmp);
            if (!problems.isEmpty())
                throw new IOException("写回后结构校验失败，原文件未改动：" + problems.get(0));
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            done = true;
            return backup;
        } finally {
            if (!done && tmp.exists() && !tmp.delete()) tmp.deleteOnExit();
        }
    }

    /** 生成带时间戳的备份路径；同名则追加序号，绝不覆盖已有备份。 */
    private static File backupOf(File file) {
        String base = file.getName();
        int dot = base.lastIndexOf('.');
        String stem = dot > 0 ? base.substring(0, dot) : base;
        String ext = dot > 0 ? base.substring(dot) : "";
        String ts = new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date());
        File dir = file.getAbsoluteFile().getParentFile();
        File candidate = new File(dir, stem + ".cc-backup-" + ts + ext);
        int i = 1;
        while (candidate.exists())
            candidate = new File(dir, stem + ".cc-backup-" + ts + "-" + (i++) + ext);
        return candidate;
    }

    /** 按 workbook.xml 的 r:id → rels Target 定位工作表部件，失败时用序号兜底。 */
    private static String sheetPart(ZipFile zf, String sheetName) throws IOException {
        String workbook = readTextOrNull(zf, "xl/workbook.xml");
        if (workbook == null) return null;
        Map<String, String> rels = readRels(zf);
        List<String[]> sheets = new ArrayList<String[]>();
        Matcher m = Pattern.compile("<sheet\\b([^>]*)>?").matcher(workbook);
        while (m.find()) {
            String attrs = m.group(1);
            String name = attr(attrs, "name");
            if (name == null) continue;
            name = xmlUnescape(name);
            sheets.add(new String[]{name, attr(attrs, "r:id"), attr(attrs, "id")});
        }
        for (int i = 0; i < sheets.size(); i++) {
            String[] s = sheets.get(i);
            if (!sheetName.equals(s[0])) continue;
            String id = s[1] != null ? s[1] : s[2];
            String rel = id == null ? null : rels.get(id);
            if (rel != null) return normalizePart(rel);
            String fallback = "xl/worksheets/sheet" + (i + 1) + ".xml";
            return zf.getEntry(fallback) != null ? fallback : null;
        }
        return null;
    }

    private static Map<String, String> readRels(ZipFile zf) throws IOException {
        Map<String, String> out = new LinkedHashMap<String, String>();
        String xml = readTextOrNull(zf, "xl/_rels/workbook.xml.rels");
        if (xml == null) return out;
        Matcher m = Pattern.compile("<Relationship\\b([^>]*)/?>").matcher(xml);
        while (m.find()) {
            String id = attr(m.group(1), "Id");
            String target = attr(m.group(1), "Target");
            if (id != null && target != null) out.put(id, target);
        }
        return out;
    }

    private static String normalizePart(String rel) {
        String p = rel.replace('\\', '/');
        while (p.startsWith("/")) p = p.substring(1);
        if (p.startsWith("xl/")) return p;
        return "xl/" + p;
    }

    private static String attr(String attrs, String name) {
        Matcher m = Pattern.compile("\\b" + Pattern.quote(name)
                + "\\s*=\\s*(['\"])(.*?)\\1").matcher(attrs);
        return m.find() ? m.group(2) : null;
    }

    /** 生成替换后的整段 sheet XML。 */
    private static String patchSheet(String xml, String ref, String value, boolean formula) {
        String cellXml = buildCell(ref, value, formula);
        Pattern p = Pattern.compile(CELL.pattern().replace("(REF)", Pattern.quote(ref)), Pattern.DOTALL);
        Matcher m = p.matcher(xml);
        if (m.find()) {
            String open = T_ATTR.matcher(m.group(1)).replaceAll("");
            if (!formula && !NUMERIC.matcher(value).matches()) open += " t=\"inlineStr\"";
            if (formula) open += " t=\"str\"";
            return xml.substring(0, m.start())
                    + open + ">" + cellXml + "</c>"
                    + xml.substring(m.end());
        }
        return insertCell(xml, ref, cellXml);
    }

    private static String buildCell(String ref, String value, boolean formula) {
        if (formula) return "<f>" + esc(value) + "</f><v></v>";
        if (NUMERIC.matcher(value).matches()) return "<v>" + esc(value) + "</v>";
        return "<is><t xml:space=\"preserve\">" + esc(value) + "</t></is>";
    }

    private static String insertCell(String xml, String ref, String cellXml) {
        int row = rowOf(ref);
        if (row > 0) {
            Matcher rows = ROW_TAG.matcher(xml);
            while (rows.find()) {
                if (Integer.parseInt(rows.group(1)) != row) continue;
                String open = T_ATTR.matcher(rows.group()).replaceAll("");
                String cell = "<c r=\"" + ref + "\""
                        + (cellXml.startsWith("<is>") ? " t=\"inlineStr\"" : "")
                        + (cellXml.startsWith("<f>") ? " t=\"str\"" : "")
                        + ">" + cellXml + "</c>";
                return xml.substring(0, rows.end()) + cell + xml.substring(rows.end());
            }
        }
        String cell = "<c r=\"" + ref + "\""
                + (cellXml.startsWith("<is>") ? " t=\"inlineStr\"" : "")
                + (cellXml.startsWith("<f>") ? " t=\"str\"" : "")
                + ">" + cellXml + "</c>";
        String rowXml = "<row r=\"" + (row > 0 ? row : 1) + "\">" + cell + "</row>";
        int pos = xml.indexOf("</sheetData>");
        if (pos >= 0) return xml.substring(0, pos) + rowXml + xml.substring(pos);
        int close = xml.lastIndexOf("</worksheet>");
        if (close >= 0) return xml.substring(0, close) + "<sheetData>" + rowXml + "</sheetData>" + xml.substring(close);
        return xml;
    }

    /** 让 Excel / WPS 打开时重算公式缓存。 */
    private static String markRecalc(String xml) {
        Matcher m = Pattern.compile("<calcPr\\b([^>]*)/?>").matcher(xml);
        if (m.find()) {
            String attrs = m.group(1);
            if (attrs.contains("fullCalcOnLoad")) return xml;
            String open = m.group().endsWith("/>")
                    ? "<calcPr" + attrs + " fullCalcOnLoad=\"1\"/>"
                    : "<calcPr" + attrs + " fullCalcOnLoad=\"1\">";
            return xml.substring(0, m.start()) + open + xml.substring(m.end());
        }
        int pos = xml.lastIndexOf("</workbook>");
        if (pos < 0) return xml;
        return xml.substring(0, pos) + "<calcPr calcId=\"0\" fullCalcOnLoad=\"1\"/>" + xml.substring(pos);
    }

    private static boolean validRef(String ref) {
        return ref != null && Pattern.matches("[A-Za-z]{1,3}[1-9][0-9]{0,6}", ref.trim());
    }

    private static int rowOf(String ref) {
        int n = 0;
        for (int i = 0; i < ref.length(); i++) {
            char c = ref.charAt(i);
            if (c >= '0' && c <= '9') n = n * 10 + (c - '0');
        }
        return n;
    }

    private static String readText(ZipFile zf, ZipEntry e) throws IOException {
        if (e.getSize() > MAX_PART) throw new IOException("工作表过大，拒绝编辑（>" + (MAX_PART / 1048576) + "MB）");
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        InputStream in = zf.getInputStream(e);
        try {
            byte[] buf = new byte[65536];
            int n;
            long total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_PART) throw new IOException("工作表过大，拒绝编辑");
                bos.write(buf, 0, n);
            }
        } finally {
            in.close();
        }
        return new String(bos.toByteArray(), UTF8);
    }

    private static String readTextOrNull(ZipFile zf, String name) throws IOException {
        ZipEntry e = zf.getEntry(name);
        return e == null ? null : readText(zf, e);
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[65536];
        int n;
        try {
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } finally {
            in.close();
        }
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }

    private static String xmlUnescape(String s) {
        if (s == null) return "";
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&apos;", "'").replace("&amp;", "&");
    }
}
