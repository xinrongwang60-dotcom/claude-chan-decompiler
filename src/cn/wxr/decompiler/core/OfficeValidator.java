/**
 * OfficeValidator —— 办公文档写回前后的结构安全校验（v3.10.4）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 *
 * 目标：任何写回操作都必须保证产物仍能被 Word / Excel / WPS 正常打开。
 * 校验项：
 * - ZIP 容器完整、条目名无路径穿越；
 * - OOXML 必需部件齐全（[Content_Types].xml / _rels/.rels / 主文档部件）；
 * - 所有 XML / rels 部件用 StAX 流式解析，确保 well-formed；
 * - xlsx：workbook 引用的每个 sheet 部件都存在、sheet XML 结构完整、单元格引用不重复；
 * - 总解压量与条目数上限，防压缩包炸弹。
 */
package cn.wxr.decompiler.core;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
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
import javax.xml.stream.XMLStreamReader;

public final class OfficeValidator {
    private static final int MAX_ENTRIES = 20000;
    private static final long MAX_TOTAL = 512L * 1024 * 1024;
    private static final long MAX_SHEET_TEXT = 64L * 1024 * 1024;

    private static final Pattern SHEET_TAG = Pattern.compile("<sheet\\b([^>]*)>?");
    private static final Pattern CELL_REF = Pattern.compile("<c\\b[^>]*\\br\\s*=\\s*['\"]([^'\"]+)['\"]");

    private OfficeValidator() {
    }

    /** 返回问题描述；空列表表示通过。 */
    public static List<String> validate(File f) {
        List<String> problems = new ArrayList<String>();
        if (f == null || !f.isFile()) {
            problems.add("文件不存在");
            return problems;
        }
        String name = f.getName().toLowerCase(Locale.ROOT);
        boolean xlsx = name.endsWith(".xlsx") || name.endsWith(".xlsm")
                || name.endsWith(".xltx") || name.endsWith(".xltm");
        boolean docx = name.endsWith(".docx") || name.endsWith(".docm")
                || name.endsWith(".dotx") || name.endsWith(".dotm");
        boolean pptx = name.endsWith(".pptx") || name.endsWith(".pptm")
                || name.endsWith(".ppsx") || name.endsWith(".ppsm");

        ZipFile zf = null;
        try {
            zf = new ZipFile(f);
        } catch (Exception e) {
            problems.add("ZIP 容器无法打开: " + safeMessage(e));
            return problems;
        }
        try {
            Enumeration<? extends ZipEntry> en = zf.entries();
            int count = 0;
            long total = 0;
            Set<String> names = new HashSet<String>();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                count++;
                if (count > MAX_ENTRIES) {
                    problems.add("ZIP 条目超过 " + MAX_ENTRIES + " 个，拒绝处理");
                    break;
                }
                String n = e.getName();
                if (n.startsWith("/") || n.startsWith("\\") || n.contains("..") || n.contains("\\")) {
                    problems.add("不安全条目名: " + n);
                    continue;
                }
                if (!names.add(n)) {
                    problems.add("重复条目: " + n);
                    continue;
                }
                long size = e.getSize();
                if (size > 0) {
                    total += size;
                    if (total > MAX_TOTAL) {
                        problems.add("ZIP 解压总量超过 " + (MAX_TOTAL / 1048576) + "MB，拒绝处理");
                        break;
                    }
                }
                if (n.endsWith(".xml") || n.endsWith(".rels")) {
                    checkXml(zf, e, problems);
                }
            }

            if (zf.getEntry("[Content_Types].xml") == null)
                problems.add("缺少 [Content_Types].xml");
            if (zf.getEntry("_rels/.rels") == null)
                problems.add("缺少 _rels/.rels");

            if (xlsx) checkXlsx(zf, problems);
            else if (docx) require(zf, "word/document.xml", "Word 主文档", problems);
            else if (pptx) require(zf, "ppt/presentation.xml", "PPT 主文档", problems);
        } finally {
            try { zf.close(); } catch (IOException ignored) { /* 关闭失败无需处理 */ }
        }
        return problems;
    }

    public static boolean isValid(File f) {
        return validate(f).isEmpty();
    }

    private static void require(ZipFile zf, String part, String label, List<String> problems) {
        if (zf.getEntry(part) == null) problems.add("缺少" + label + ": " + part);
    }

    private static void checkXml(ZipFile zf, ZipEntry e, List<String> problems) {
        InputStream in = null;
        try {
            XMLInputFactory f = XMLInputFactory.newInstance();
            // 只校验 well-formed，不强制命名空间声明：精简夹具/部分工具生成的 OOXML
            // 会带未声明的 r: 前缀，Excel 仍可打开，不能因此误判为损坏。
            try { f.setProperty(XMLInputFactory.IS_NAMESPACE_AWARE, Boolean.FALSE); } catch (Exception ignored) { /* 属性不支持时保持默认值 */ }
            try { f.setProperty(XMLInputFactory.SUPPORT_DTD, Boolean.FALSE); } catch (Exception ignored) { /* 属性不支持时保持默认值 */ }
            try { f.setProperty("javax.xml.stream.isSupportingExternalEntities", Boolean.FALSE); } catch (Exception ignored) { /* 属性不支持时保持默认值 */ }
            in = zf.getInputStream(e);
            XMLStreamReader r = f.createXMLStreamReader(in, "UTF-8");
            try {
                while (r.hasNext()) r.next();
            } finally {
                r.close();
            }
        } catch (Exception ex) {
            problems.add("XML 解析失败 " + e.getName() + ": " + safeMessage(ex));
        } finally {
            if (in != null) try { in.close(); } catch (IOException ignored) { /* 关闭失败无需处理 */ }
        }
    }

    private static void checkXlsx(ZipFile zf, List<String> problems) {
        String workbook = readTextOrNull(zf, "xl/workbook.xml");
        if (workbook == null) {
            problems.add("缺少 xl/workbook.xml");
            return;
        }
        if (!workbook.contains("<workbook") || !workbook.contains("</workbook>"))
            problems.add("workbook.xml 结构不完整");

        Map<String, String> rels = readRels(zf);
        Matcher m = SHEET_TAG.matcher(workbook);
        int sheetCount = 0;
        while (m.find()) {
            String attrs = m.group(1);
            if (attr(attrs, "name") == null) continue;
            sheetCount++;
            String id = attr(attrs, "r:id");
            if (id == null) id = attr(attrs, "id");
            String target = id == null ? null : rels.get(id);
            if (target == null) {
                problems.add("工作表缺少关系映射: " + attr(attrs, "name"));
                continue;
            }
            String part = normalizePart(target);
            ZipEntry entry = zf.getEntry(part);
            if (entry == null) {
                problems.add("工作表部件不存在: " + part);
                continue;
            }
            checkSheet(zf, entry, part, problems);
        }
        if (sheetCount == 0) problems.add("workbook 中没有工作表");
    }

    private static void checkSheet(ZipFile zf, ZipEntry e, String part, List<String> problems) {
        if (e.getSize() > MAX_SHEET_TEXT) {
            problems.add("工作表过大，跳过深度校验: " + part);
            return;
        }
        String xml = readTextOrNull(zf, part);
        if (xml == null) {
            problems.add("工作表读取失败: " + part);
            return;
        }
        if (!xml.contains("<worksheet") || !xml.contains("</worksheet>"))
            problems.add("工作表结构不完整: " + part);
        if (!xml.contains("<sheetData"))
            problems.add("工作表缺少 sheetData: " + part);

        Set<String> refs = new HashSet<String>();
        Matcher m = CELL_REF.matcher(xml);
        while (m.find()) {
            String ref = m.group(1);
            if (!refs.add(ref)) {
                problems.add("工作表存在重复单元格引用 " + ref + ": " + part);
                break;
            }
        }
    }

    private static Map<String, String> readRels(ZipFile zf) {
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

    private static String readTextOrNull(ZipFile zf, String name) {
        ZipEntry e = zf.getEntry(name);
        if (e == null) return null;
        try {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            InputStream in = zf.getInputStream(e);
            try {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            } finally {
                in.close();
            }
            return new String(bos.toByteArray(), "UTF-8");
        } catch (Exception ex) {
            return null;
        }
    }

    private static String safeMessage(Exception e) {
        String s = e.getMessage();
        return s == null || s.length() > 120 ? e.getClass().getSimpleName() : s;
    }
}
