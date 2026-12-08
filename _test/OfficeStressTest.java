/** v3.9.0 wxr：Office 抽取的性能与容错回归（大表 + 损坏的可选部件） */
package cn.wxr.decompiler.core;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class OfficeStressTest {
    private static int pass, fail;

    public static void main(String[] args) throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"), "cc-office-stress-" + System.nanoTime());
        if (!dir.mkdirs()) throw new IOException("无法创建测试目录 " + dir);
        try {
            // 1) 2 万行 x 20 列的大表：必须流式处理，不能把 XML 整段读进内存
            final int rows = 20000, cols = 20;
            File big = new File(dir, "大表.xlsx");
            ZipOutputStream zo = new ZipOutputStream(new FileOutputStream(big));
            zo.putNextEntry(new ZipEntry("xl/workbook.xml"));
            write(zo, "<workbook><sheets><sheet name='压力'/></sheets></workbook>");
            zo.closeEntry();
            zo.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml"));
            Writer w = new OutputStreamWriter(zo, "UTF-8");
            w.write("<worksheet><sheetData>");
            for (int r = 1; r <= rows; r++) {
                w.write("<row r='" + r + "'>");
                for (int c = 0; c < cols; c++) {
                    w.write("<c r='" + colName(c) + r + "'><v>" + r + "." + c + "</v></c>");
                }
                w.write("</row>");
            }
            w.write("</sheetData></worksheet>");
            w.flush();
            zo.closeEntry();
            zo.close();

            long t0 = System.currentTimeMillis();
            String text = OfficeText.extract(big);
            long ms = System.currentTimeMillis() - t0;
            System.out.println("  大表 " + rows + "x" + cols + " 抽取耗时 " + ms + "ms，输出 " + text.length() + " 字符");
            check("大表不超时（" + rows + "x" + cols + "，耗时 " + ms + "ms）", ms < 20000, true);
            check("大表首行", text, "1.0");
            check("大表末行", text, rows + "." + (cols - 1));
            check("大表体积合理", text.length() > rows * cols, true);

            // 2) 损坏的页眉不能让整份 docx 打不开
            File tolerant = new File(dir, "坏页眉.docx");
            ZipOutputStream z2 = new ZipOutputStream(new FileOutputStream(tolerant));
            z2.putNextEntry(new ZipEntry("word/document.xml"));
            write(z2, "<w:document xmlns:w='urn:w'><w:body><w:p><w:r><w:t>正文还在</w:t>"
                    + "</w:r></w:p></w:body></w:document>");
            z2.closeEntry();
            z2.putNextEntry(new ZipEntry("word/header1.xml"));
            write(z2, "<w:hdr xmlns:w='urn:w'><w:p><w:t>坏掉的页眉"); // 故意不闭合
            z2.closeEntry();
            z2.close();
            String t = OfficeText.extract(tolerant);
            check("坏页眉被跳过但正文保留", t, "正文还在");
            check("跳过提示存在", t, "[已跳过损坏的页眉");

            // 3) 正文坏了必须明确报错，不能给用户空文档
            File broken = new File(dir, "坏正文.docx");
            ZipOutputStream z3 = new ZipOutputStream(new FileOutputStream(broken));
            z3.putNextEntry(new ZipEntry("word/document.xml"));
            write(z3, "<w:document><w:body><w:p>未闭合");
            z3.closeEntry();
            z3.close();
            boolean threw = false;
            try { OfficeText.extract(broken); } catch (IOException e) { threw = true; }
            check("坏正文明确报错", threw, true);
        } finally {
            del(dir);
        }
        System.out.println("OfficeStressTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    private static void write(ZipOutputStream z, String xml) throws IOException {
        z.write(xml.getBytes("UTF-8"));
    }

    private static String colName(int n) {
        StringBuilder b = new StringBuilder();
        n++;
        while (n > 0) {
            int m = (n - 1) % 26;
            b.insert(0, (char) ('A' + m));
            n = (n - 1) / 26;
        }
        return b.toString();
    }

    private static void check(String name, String actual, String expect) {
        check(name, actual != null && actual.contains(expect), true);
    }
    private static void check(String name, boolean actual, boolean expect) {
        if (actual == expect) pass++;
        else { fail++; System.out.println("FAIL " + name + ": expected=" + expect + " actual=" + actual); }
    }

    private static void del(File f) {
        File[] cs = f.listFiles();
        if (cs != null) for (File c : cs) c.delete();
        f.delete();
    }
}
