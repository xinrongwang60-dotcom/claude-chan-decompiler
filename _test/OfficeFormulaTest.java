/** v3.10.0 wxr：Excel 公式 / 合并单元格 / 单元格写回归（无第三方依赖） */
package cn.wxr.decompiler.core;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class OfficeFormulaTest {
    private static int pass, fail;

    public static void main(String[] args) throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"), "cc-formula-test-" + System.nanoTime());
        if (!dir.mkdirs()) throw new IOException("无法创建测试目录 " + dir);
        try {
            File xlsx = new File(dir, "公式报表.xlsx");
            zip(xlsx, map(
                    "[Content_Types].xml", "<Types xmlns='http://schemas.openxmlformats.org/package/2006/content-types'>"
                            + "<Default Extension='xml' ContentType='application/xml'/>"
                            + "<Override PartName='/xl/workbook.xml' ContentType='application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml'/>"
                            + "</Types>",
                    "_rels/.rels", "<Relationships xmlns='http://schemas.openxmlformats.org/package/2006/relationships'>"
                            + "<Relationship Id='rId1' Type='http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument' Target='xl/workbook.xml'/>"
                            + "</Relationships>",
                    "xl/workbook.xml", "<workbook><sheets>"
                            + "<sheet name='数据' state='visible' sheetId='1' r:id='rId1'/>"
                            + "<sheet name='隐藏表' state='hidden' sheetId='2' r:id='rId2'/>"
                            + "</sheets></workbook>",
                    "xl/_rels/workbook.xml.rels", "<Relationships>"
                            + "<Relationship Id='rId1' Target='worksheets/sheet1.xml'/>"
                            + "<Relationship Id='rId2' Target='worksheets/sheet2.xml'/>"
                            + "</Relationships>",
                    "xl/worksheets/sheet1.xml", "<worksheet><dimension ref='A1:C3'/><sheetData>"
                            + "<row r='1'>"
                            + "<c r='A1'><v>10</v></c><c r='B1'><v>20</v></c>"
                            + "<c r='C1'><f>SUM(A1:B1)</f><v>30</v></c>"
                            + "</row>"
                            + "<row r='2'>"
                            + "<c r='A2' t='inlineStr'><is><t>说明</t></is></c>"
                            + "<c r='C2'><f t='shared' si='0'>A1*2</f><v>20</v></c>"
                            + "</row>"
                            + "<row r='3'>"
                            + "<c r='C3'><f t='shared' si='0'/><v>40</v></c>"
                            + "</row></sheetData>"
                            + "<mergeCells count='1'><mergeCell ref='A1:B1'/></mergeCells>"
                            + "</worksheet>",
                    "xl/worksheets/sheet2.xml", "<worksheet><sheetData><row r='1'>"
                            + "<c r='A1'><v>99</v></c></row></sheetData></worksheet>"));

            Map<String, Object> a = OfficeText.analyze(xlsx);
            check("kind=excel", "excel".equals(a.get("kind")), true);
            check("公式总数", a.get("formulaCount"), 3);
            List<?> sheets = (List<?>) a.get("sheets");
            check("两个工作表", sheets != null && sheets.size() == 2, true);
            Map<?, ?> s0 = (Map<?, ?>) sheets.get(0);
            Map<?, ?> s1 = (Map<?, ?>) sheets.get(1);
            check("首表名", "数据".equals(s0.get("name")), true);
            check("隐藏表状态", "hidden".equals(s1.get("state")), true);
            check("使用区域", "A1:C3".equals(s0.get("dimension")), true);
            check("公式计数(单表)", s0.get("formulaCount"), 3);

            List<?> cells = (List<?>) s0.get("cells");
            Map<?, ?> c1 = (Map<?, ?>) ((List<?>) cells.get(0)).get(2);
            check("公式正文", "SUM(A1:B1)".equals(c1.get("f")), true);
            check("公式缓存值", "30".equals(c1.get("v")), true);
            Map<?, ?> c2 = (Map<?, ?>) ((List<?>) cells.get(1)).get(2);
            check("shared 公式还原", "A1*2".equals(c2.get("f")), true);
            Map<?, ?> c3 = (Map<?, ?>) ((List<?>) cells.get(2)).get(2);
            check("shared 公式跟随者", "A1*2".equals(c3.get("f")), true);
            Map<?, ?> inlineCell = (Map<?, ?>) ((List<?>) cells.get(1)).get(0);
            check("inlineStr 文本", "说明".equals(inlineCell.get("v")), true);
            check("inlineStr 类型", "inlineStr".equals(inlineCell.get("t")), true);

            List<?> merged = (List<?>) s0.get("merged");
            check("合并区域数量", merged != null && merged.size() == 1, true);
            check("合并区域 ref", "A1:B1".equals(((Map<?, ?>) merged.get(0)).get("ref")), true);

            // 写回普通值为文本：inlineStr，不动 sharedStrings
            File backup1 = OfficeEdit.editCell(xlsx, "数据", "A2", "改写文本", false);
            check("写回前生成备份", backup1 != null && backup1.isFile(), true);
            check("备份文件结构合法", OfficeValidator.isValid(backup1), true);
            check("写回后结构合法", OfficeValidator.isValid(xlsx), true);
            Map<String, Object> b = OfficeText.analyze(xlsx);
            List<?> bc = (List<?>) ((Map<?, ?>) ((List<?>) b.get("sheets")).get(0)).get("cells");
            check("写回文本值", "改写文本".equals(((Map<?, ?>) ((List<?>) bc.get(1)).get(0)).get("v")), true);

            // 写回公式：带 fx，且触发 fullCalcOnLoad
            OfficeEdit.editCell(xlsx, "数据", "C1", "A1+B1+1", true);
            check("公式写回后结构合法", OfficeValidator.isValid(xlsx), true);
            Map<String, Object> d = OfficeText.analyze(xlsx);
            Map<?, ?> dc = (Map<?, ?>) ((List<?>) ((List<?>) ((Map<?, ?>) ((List<?>) d.get("sheets")).get(0)).get("cells")).get(0)).get(2);
            check("写回公式正文", "A1+B1+1".equals(dc.get("f")), true);

            // Word / PPT 内嵌图片、图表、附件
            File rich = new File(dir, "图文混排.docx");
            zip(rich, map(
                    "word/document.xml", "<w:document xmlns:w='urn:w' xmlns:a='urn:a' xmlns:c='urn:c' xmlns:r='urn:r'>"
                            + "<w:body><w:p><w:r><w:t>图文正文</w:t></w:r></w:p>"
                            + "<w:p><w:r><w:drawing><a:blip r:embed='rId1'/></w:drawing></w:r></w:p>"
                            + "<w:p><w:r><c:chart r:id='rId2'/></w:r></w:p>"
                            + "</w:body></w:document>",
                    "word/_rels/document.xml.rels", "<Relationships>"
                            + "<Relationship Id='rId1' Target='media/image1.png'/>"
                            + "<Relationship Id='rId2' Target='charts/chart1.xml'/>"
                            + "<Relationship Id='rId3' Target='embeddings/book.xlsx'/>"
                            + "</Relationships>",
                    "word/media/image1.png", "PNGDATA",
                    "word/charts/chart1.xml", "<c:chartSpace xmlns:c='urn:c' xmlns:a='urn:a'>"
                            + "<c:chart><c:title><c:tx><c:rich><a:p><a:r><a:t>季度销售</a:t></a:r></a:p></c:rich></c:tx></c:title>"
                            + "<c:plotArea><c:barChart><c:ser>"
                            + "<c:tx><c:strRef><c:strCache><c:pt idx='0'><c:v>华东</c:v></c:pt></c:strCache></c:strRef></c:tx>"
                            + "<c:cat><c:strRef><c:strCache>"
                            + "<c:pt idx='0'><c:v>Q1</c:v></c:pt><c:pt idx='1'><c:v>Q2</c:v></c:pt>"
                            + "</c:strCache></c:strRef></c:cat>"
                            + "<c:val><c:numRef><c:numCache>"
                            + "<c:pt idx='0'><c:v>120</c:v></c:pt><c:pt idx='1'><c:v>180</c:v></c:pt>"
                            + "</c:numCache></c:numRef></c:val>"
                            + "</c:ser></c:barChart></c:plotArea></c:chart></c:chartSpace>",
                    "word/embeddings/book.xlsx", "OLE-DATA"));
            Map<String, Object> sr = OfficeText.analyze(rich);
            List<?> srBlocks = (List<?>) sr.get("blocks");
            boolean img = false, ch = false;
            for (Object o : srBlocks) {
                Map<?, ?> richBlock = (Map<?, ?>) o;
                if ("image".equals(richBlock.get("type"))) {
                    img = true;
                    check("图片部件路径", "word/media/image1.png".equals(richBlock.get("src")), true);
                }
                if ("chart".equals(richBlock.get("type"))) {
                    ch = true;
                    Map<?, ?> cd = (Map<?, ?>) richBlock.get("chart");
                    check("图表标题", "季度销售".equals(cd.get("title")), true);
                    List<?> ss = (List<?>) cd.get("series");
                    check("图表系列数", ss.size(), 1);
                    Map<?, ?> richSeries = (Map<?, ?>) ss.get(0);
                    check("系列名", "华东".equals(richSeries.get("name")), true);
                    check("分类值", "Q1".equals(((List<?>) richSeries.get("categories")).get(0)), true);
                    check("数值", "180".equals(((List<?>) richSeries.get("values")).get(1)), true);
                }
            }
            check("Word 图片块", img, true);
            check("Word 图表块", ch, true);
            List<?> atts = (List<?>) sr.get("attachments");
            check("内嵌附件数量", atts != null && atts.size() == 1, true);
            check("内嵌附件名", "book.xlsx".equals(((Map<?, ?>) atts.get(0)).get("name")), true);

            File richPpt = new File(dir, "图文演示.pptx");
            zip(richPpt, map(
                    "ppt/slides/slide1.xml", "<p:sld xmlns:p='urn:p' xmlns:a='urn:a' xmlns:r='urn:r' xmlns:c='urn:c'>"
                            + "<p:cSld><p:spTree><p:sp><p:txBody><a:p><a:r><a:t>幻灯片图文</a:t></a:r></a:p></p:txBody></p:sp>"
                            + "<p:pic><a:blip r:embed='rId1'/></p:pic>"
                            + "<c:chart r:id='rId2'/>"
                            + "</p:spTree></p:cSld></p:sld>",
                    "ppt/slides/_rels/slide1.xml.rels", "<Relationships>"
                            + "<Relationship Id='rId1' Target='../media/image2.png'/>"
                            + "<Relationship Id='rId2' Target='../charts/chart1.xml'/>"
                            + "</Relationships>",
                    "ppt/media/image2.png", "PPTIMG",
                    "ppt/charts/chart1.xml", "<c:chartSpace xmlns:c='urn:c'><c:chart><c:plotArea><c:pieChart><c:ser>"
                            + "<c:val><c:numRef><c:numCache><c:pt idx='0'><c:v>42</c:v></c:pt></c:numCache></c:numRef></c:val>"
                            + "</c:ser></c:pieChart></c:plotArea></c:chart></c:chartSpace>"));
            Map<String, Object> pr = OfficeText.analyze(richPpt);
            Map<?, ?> ps = (Map<?, ?>) ((List<?>) pr.get("slides")).get(0);
            List<?> pimgs = (List<?>) ps.get("images");
            check("PPT 图片", pimgs != null && pimgs.size() == 1, true);
            check("PPT 图片路径", "ppt/media/image2.png".equals(pimgs.get(0)), true);
            List<?> pcharts = (List<?>) ps.get("charts");
            check("PPT 图表", pcharts != null && pcharts.size() == 1, true);

            File part = ArchiveBrowser.extractPart(rich, "word/media/image1.png");
            check("内嵌部件抽取", "PNGDATA".equals(new String(java.nio.file.Files.readAllBytes(part.toPath()), "UTF-8")), true);

            // ODS 多工作表结构化
            File ods = new File(dir, "开源表格.ods");
            zip(ods, map("content.xml",
                    "<office:document-content xmlns:office='urn:o' xmlns:table='urn:t' xmlns:text='urn:x'>"
                            + "<office:body><office:spreadsheet>"
                            + "<table:table table:name='表一'><table:table-row>"
                            + "<table:table-cell><text:p>甲</text:p></table:table-cell>"
                            + "<table:table-cell office:value-type='float' office:value='7'><text:p>7</text:p></table:table-cell>"
                            + "</table:table-row></table:table>"
                            + "<table:table table:name='表二'><table:table-row>"
                            + "<table:table-cell><text:p>乙</text:p></table:table-cell>"
                            + "</table:table-row></table:table>"
                            + "</office:spreadsheet></office:body></office:document-content>"));
            Map<String, Object> so = OfficeText.analyze(ods);
            check("ods kind", "odf".equals(so.get("kind")), true);
            List<?> ss = (List<?>) so.get("sheets");
            check("ods 两个工作表", ss != null && ss.size() == 2, true);
            check("ods 首表名", "表一".equals(((Map<?, ?>) ss.get(0)).get("name")), true);
            check("ods 单元格", "7".equals(((List<?>) ((List<?>) ((Map<?, ?>) ss.get(0)).get("rows")).get(0)).get(1)), true);

            // 编辑不存在的工作表必须报错，不能悄悄新建
            boolean threw = false;
            try { OfficeEdit.editCell(xlsx, "不存在", "A1", "x", false); }
            catch (IOException e) { threw = true; }
            check("未知工作表拒绝", threw, true);

            // 已损坏的文件必须先被校验拦下，绝不能继续写回
            File broken = new File(dir, "损坏.xlsx");
            java.nio.file.Files.write(broken.toPath(), "这不是 zip".getBytes("UTF-8"));
            check("损坏文件校验失败", OfficeValidator.validate(broken).isEmpty(), false);
            boolean refused = false;
            try { OfficeEdit.editCell(broken, "数据", "A1", "x", false); }
            catch (IOException e) { refused = true; }
            check("损坏文件拒绝编辑", refused, true);
        } finally {
            del(dir);
        }
        System.out.println("OfficeFormulaTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    private static void check(String name, Object actual, Object expect) {
        boolean ok = String.valueOf(expect).equals(String.valueOf(actual));
        if (ok) pass++;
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
