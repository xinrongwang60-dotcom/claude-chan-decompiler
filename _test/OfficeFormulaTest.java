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
            OfficeEdit.editCell(xlsx, "数据", "A2", "改写文本", false);
            Map<String, Object> b = OfficeText.analyze(xlsx);
            List<?> bc = (List<?>) ((Map<?, ?>) ((List<?>) b.get("sheets")).get(0)).get("cells");
            check("写回文本值", "改写文本".equals(((Map<?, ?>) ((List<?>) bc.get(1)).get(0)).get("v")), true);

            // 写回公式：带 fx，且触发 fullCalcOnLoad
            OfficeEdit.editCell(xlsx, "数据", "C1", "A1+B1+1", true);
            Map<String, Object> d = OfficeText.analyze(xlsx);
            Map<?, ?> dc = (Map<?, ?>) ((List<?>) ((List<?>) ((Map<?, ?>) ((List<?>) d.get("sheets")).get(0)).get("cells")).get(0)).get(2);
            check("写回公式正文", "A1+B1+1".equals(dc.get("f")), true);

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
