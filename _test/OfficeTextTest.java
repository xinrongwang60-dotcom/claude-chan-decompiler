/** v3.9.0 wxr：Office/ODF 文本抽取回归（无第三方依赖，运行时生成最小 OOXML 包） */
package cn.wxr.decompiler.core;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class OfficeTextTest {
    private static int pass, fail;

    public static void main(String[] args) throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"), "cc-office-test-" + System.nanoTime());
        if (!dir.mkdirs()) throw new IOException("无法创建测试目录 " + dir);
        try {
            File docx = new File(dir, "测试 文档.docx");
            zip(docx, map(
                    "word/document.xml", "<w:document xmlns:w='urn:w'><w:body>"
                            + "<w:p><w:r><w:t>Hello 中文</w:t></w:r></w:p>"
                            + "<w:p><w:r><w:t>Second line</w:t></w:r></w:p>"
                            + "</w:body></w:document>"));
            String d = OfficeText.extract(docx);
            check("docx 正文", d, "Hello 中文");
            check("docx 第二段", d, "Second line");
            check("docx 分段落", d.contains("Hello 中文\nSecond line"), true);
            Map<String, Object> sd = OfficeText.analyze(docx);
            check("docx 结构化 kind", "word".equals(sd.get("kind")), true);
            List<?> blocks = (List<?>) sd.get("blocks");
            check("docx 结构化段落数", blocks != null && blocks.size() >= 2, true);
            check("docx 结构化首段", String.valueOf(((Map<?, ?>) blocks.get(0)).get("text")), "Hello 中文");
            check("docx 结构化 text 回退", String.valueOf(sd.get("text")).contains("Second line"), true);

            File xlsx = new File(dir, "表格.xlsx");
            zip(xlsx, map(
                    "xl/workbook.xml", "<workbook><sheets><sheet name='数据'/></sheets></workbook>",
                    "xl/sharedStrings.xml", "<sst><si><t>姓名</t></si><si><t>年龄</t></si><si><t>张三</t></si></sst>",
                    "xl/worksheets/sheet1.xml", "<worksheet><sheetData>"
                            + "<row r='1'><c r='A1' t='s'><v>0</v></c><c r='B1' t='s'><v>1</v></c></row>"
                            + "<row r='2'><c r='A2' t='s'><v>2</v></c><c r='B2'><v>28</v></c></row>"
                            + "</sheetData></worksheet>"));
            String x = OfficeText.extract(xlsx);
            check("xlsx 表名", x, "工作表: 数据");
            check("xlsx 表头", x, "姓名\t年龄");
            check("xlsx 数据行", x, "张三\t28");
            check("xlsx 数字值", x.contains("28"), true);
            Map<String, Object> sx = OfficeText.analyze(xlsx);
            check("xlsx 结构化 kind", "excel".equals(sx.get("kind")), true);
            List<?> sheets = (List<?>) sx.get("sheets");
            check("xlsx 结构化工作表数", sheets != null && sheets.size() == 1, true);
            Map<?, ?> sheet0 = (Map<?, ?>) sheets.get(0);
            check("xlsx 结构化表名", "数据".equals(sheet0.get("name")), true);
            List<?> rows = (List<?>) sheet0.get("rows");
            check("xlsx 结构化数据行", rows != null && rows.size() == 2, true);
            check("xlsx 结构化单元格", "张三".equals(((List<?>) rows.get(1)).get(0)), true);

            File pptx = new File(dir, "演示.pptx");
            zip(pptx, map(
                    "ppt/slides/slide1.xml", "<p:sld xmlns:p='urn:p' xmlns:a='urn:a'><p:cSld><p:spTree>"
                            + "<p:sp><p:txBody><a:p><a:r><a:t>幻灯片标题</a:t></a:r></a:p></p:txBody></p:sp>"
                            + "</p:spTree></p:cSld></p:sld>"));
            String p = OfficeText.extract(pptx);
            check("pptx 幻灯片标题", p, "幻灯片标题");
            check("pptx 章节标记", p, "===== 幻灯片 1 =====");
            Map<String, Object> sp = OfficeText.analyze(pptx);
            check("pptx 结构化 kind", "ppt".equals(sp.get("kind")), true);
            List<?> slides = (List<?>) sp.get("slides");
            check("pptx 结构化幻灯片数", slides != null && slides.size() == 1, true);
            Map<?, ?> slide0 = (Map<?, ?>) slides.get(0);
            List<?> slideLines = (List<?>) slide0.get("lines");
            check("pptx 结构化正文", slideLines != null && slideLines.contains("幻灯片标题"), true);

            File bad = new File(dir, "坏的.docx");
            FileOutputStream fo = new FileOutputStream(bad);
            fo.write(new byte[]{0x50, 0x4B, 0x03, 0x04, 0, 0, 0, 0});
            fo.close();
            boolean threw = false;
            try { OfficeText.extract(bad); } catch (IOException e) { threw = true; }
            check("损坏容器报错", threw, true);

            File txt = new File(dir, "中文.txt");
            java.nio.file.Files.write(txt.toPath(), "第一行\n第二行".getBytes("GBK"));
            check("GBK 文本回退", TextFile.read(txt), "第一行\n第二行");
            check("文本扩展名识别", TextFile.isTextExt("a.PY"), true);
            check("二进制不误判", TextFile.looksTextual(bad), false);
        } finally {
            del(dir);
        }
        System.out.println("OfficeTextTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    private static void check(String name, String actual, String expect) {
        check(name, actual != null && actual.contains(expect), true);
    }
    private static void check(String name, boolean actual, boolean expect) {
        if (actual == expect) pass++;
        else { fail++; System.out.println("FAIL " + name + ": expected=" + expect + " actual=" + actual); }
    }

    private static Map<String, String> map(String... kv) {
        Map<String, String> m = new LinkedHashMap<String, String>();
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    private static void zip(File f, Map<String, String> parts) throws IOException {
        ZipOutputStream z = new ZipOutputStream(new FileOutputStream(f));
        for (Map.Entry<String, String> e : parts.entrySet()) {
            z.putNextEntry(new ZipEntry(e.getKey()));
            z.write(e.getValue().getBytes("UTF-8"));
            z.closeEntry();
        }
        z.close();
    }

    private static void del(File f) {
        File[] cs = f.listFiles();
        if (cs != null) for (File c : cs) c.delete();
        f.delete();
    }
}
