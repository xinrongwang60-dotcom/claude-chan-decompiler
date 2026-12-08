/** v3.10.7 wxr：Word/PPT/Excel 图文混排、重复图片、页眉图片与绝对路径关系回归。 */
package cn.wxr.decompiler.core;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class OfficeMixedContentTest {
    private static int pass, fail;

    public static void main(String[] args) throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"), "cc-mixed-test-" + System.nanoTime());
        if (!dir.mkdirs()) throw new IOException("无法创建测试目录 " + dir);
        try {
            File docx = new File(dir, "混排图文.docx");
            zip(docx, map(
                    "[Content_Types].xml", "<Types/>",
                    "_rels/.rels", "<Relationships/>",
                    "word/document.xml",
                            "<w:document xmlns:w='urn:w' xmlns:r='urn:r' xmlns:a='urn:a' xmlns:v='urn:v'>"
                                    + "<w:body>"
                                    + "<w:p><w:r><w:t>正文</w:t></w:r>"
                                    + "<w:r><a:blip r:embed='rId1'/></w:r>"
                                    + "<w:r><a:blip r:embed='rId2'/></w:r>"
                                    + "<w:r><a:blip r:embed='rId1'/></w:r></w:p>"
                                    + "<w:tbl><w:tr><w:tc>"
                                    + "<w:p><w:r><w:t>单元格</w:t></w:r></w:p>"
                                    + "<w:p><w:r><a:blip r:embed='rId2'/></w:r></w:p>"
                                    + "</w:tc></w:tr></w:tbl>"
                                    + "<w:p><w:r><v:imagedata r:id='rId3'/></w:r></w:p>"
                                    + "</w:body></w:document>",
                    "word/_rels/document.xml.rels", "<Relationships>"
                            + "<Relationship Id='rId1' Target='media/image1.png'/>"
                            + "<Relationship Id='rId2' Target='media/image2.png'/>"
                            + "<Relationship Id='rId3' Target='media/vml.png'/>"
                            + "<Relationship Id='rId4' Target='header1.xml'/>"
                            + "</Relationships>",
                    "word/header1.xml",
                            "<w:hdr xmlns:w='urn:w' xmlns:r='urn:r' xmlns:a='urn:a'>"
                                    + "<w:p><w:r><w:t>页眉</w:t></w:r>"
                                    + "<w:r><a:blip r:embed='rId1'/></w:r></w:p></w:hdr>",
                    "word/_rels/header1.xml.rels", "<Relationships>"
                            + "<Relationship Id='rId1' Target='/word/media/header.png'/>"
                            + "</Relationships>",
                    "word/media/image1.png", "IMG1",
                    "word/media/image2.png", "IMG2",
                    "word/media/vml.png", "VML",
                    "word/media/header.png", "HEADER"));

            Map<String, Object> wr = OfficeText.analyze(docx);
            List<?> blocks = (List<?>) wr.get("blocks");
            check("Word 混排版块数", blocks.size(), 9);
            Map<?, ?> first = (Map<?, ?>) blocks.get(0);
            check("文字在图片之前", "paragraph".equals(first.get("type"))
                    && "正文".equals(first.get("text")), true);
            Map<?, ?> afterText = (Map<?, ?>) blocks.get(1);
            check("紧跟第一张图片", "image".equals(afterText.get("type"))
                    && "word/media/image1.png".equals(afterText.get("src")), true);
            check("同段重复图片保留", countImg(blocks, "word/media/image1.png"), 2);
            check("表格内图片保留", countImg(blocks, "word/media/image2.png"), 2);
            check("VML 图片保留", countImg(blocks, "word/media/vml.png"), 1);
            check("页眉绝对路径图片保留", countImg(blocks, "word/media/header.png"), 1);
            boolean hasTable = false, hasSection = false;
            for (Object o : blocks) {
                Map<?, ?> b = (Map<?, ?>) o;
                if ("table".equals(b.get("type"))) hasTable = true;
                if ("section".equals(b.get("type"))) hasSection = true;
            }
            check("表格块存在", hasTable, true);
            check("页眉文字块存在", hasSection, true);

            File xlsx = new File(dir, "插图报表.xlsx");
            zip(xlsx, map(
                    "[Content_Types].xml", "<Types/>",
                    "_rels/.rels", "<Relationships/>",
                    "xl/workbook.xml", "<workbook><sheets><sheet name='S1' r:id='rId1'/></sheets></workbook>",
                    "xl/_rels/workbook.xml.rels", "<Relationships><Relationship Id='rId1' Target='worksheets/sheet1.xml'/></Relationships>",
                    "xl/worksheets/sheet1.xml", "<worksheet><sheetData><row r='1'><c r='A1'><v>1</v></c></row></sheetData></worksheet>",
                    "xl/worksheets/_rels/sheet1.xml.rels", "<Relationships>"
                            + "<Relationship Id='rId1' Target='../drawings/drawing1.xml'/>"
                            + "</Relationships>",
                    "xl/drawings/drawing1.xml",
                            "<xdr:wsDr xmlns:xdr='urn:xdr' xmlns:a='urn:a' xmlns:r='urn:r'>"
                                    + "<xdr:twoCellAnchor><xdr:pic><a:blip r:embed='rId1'/></xdr:pic></xdr:twoCellAnchor>"
                                    + "<xdr:twoCellAnchor><xdr:pic><a:blip r:embed='rId2'/></xdr:pic></xdr:twoCellAnchor>"
                                    + "</xdr:wsDr>",
                    "xl/drawings/_rels/drawing1.xml.rels", "<Relationships>"
                            + "<Relationship Id='rId1' Target='../media/image1.png'/>"
                            + "<Relationship Id='rId2' Target='../media/image2.png'/>"
                            + "</Relationships>",
                    "xl/media/image1.png", "XLSIMG1",
                    "xl/media/image2.png", "XLSIMG2"));
            Map<String, Object> xr = OfficeText.analyze(xlsx);
            List<?> sheets = (List<?>) xr.get("sheets");
            Map<?, ?> sheet = (Map<?, ?>) sheets.get(0);
            List<?> imgs = (List<?>) sheet.get("images");
            check("Excel 工作表图片数", imgs == null ? -1 : imgs.size(), 2);
            check("Excel 图片路径 1", "xl/media/image1.png".equals(imgs.get(0)), true);
            check("Excel 图片路径 2", "xl/media/image2.png".equals(imgs.get(1)), true);

            File fallback = new File(dir, "裸图片报表.xlsx");
            zip(fallback, map(
                    "[Content_Types].xml", "<Types/>",
                    "_rels/.rels", "<Relationships/>",
                    "xl/workbook.xml", "<workbook><sheets><sheet name='S1' r:id='rId1'/></sheets></workbook>",
                    "xl/_rels/workbook.xml.rels", "<Relationships><Relationship Id='rId1' Target='worksheets/sheet1.xml'/></Relationships>",
                    "xl/worksheets/sheet1.xml", "<worksheet><sheetData/></worksheet>",
                    "xl/media/fallback.png", "FALLBACK"));
            Map<String, Object> fr = OfficeText.analyze(fallback);
            List<?> fimgs = (List<?>) fr.get("images");
            check("Excel media 兜底图片", fimgs != null && fimgs.size() == 1
                    && "xl/media/fallback.png".equals(fimgs.get(0)), true);

            File pptx = new File(dir, "重复图片.pptx");
            zip(pptx, map(
                    "[Content_Types].xml", "<Types/>",
                    "_rels/.rels", "<Relationships/>",
                    "ppt/slides/slide1.xml",
                            "<p:sld xmlns:p='urn:p' xmlns:a='urn:a' xmlns:r='urn:r'><p:cSld><p:spTree>"
                                    + "<p:pic><a:blip r:embed='rId1'/></p:pic>"
                                    + "<p:pic><a:blip r:embed='rId1'/></p:pic>"
                                    + "</p:spTree></p:cSld></p:sld>",
                    "ppt/slides/_rels/slide1.xml.rels", "<Relationships>"
                            + "<Relationship Id='rId1' Target='../media/image1.png'/>"
                            + "</Relationships>",
                    "ppt/media/image1.png", "PPTIMG"));
            Map<String, Object> pr = OfficeText.analyze(pptx);
            Map<?, ?> slide = (Map<?, ?>) ((List<?>) pr.get("slides")).get(0);
            check("PPT 同页重复图片保留", ((List<?>) slide.get("images")).size(), 2);

            System.out.println("=== 结果: " + pass + " 通过, " + fail + " 失败 ===");
            if (fail > 0) System.exit(1);
        } finally {
            del(dir);
        }
    }

    private static int countImg(List<?> blocks, String src) {
        int n = 0;
        for (Object o : blocks) {
            Map<?, ?> b = (Map<?, ?>) o;
            if ("image".equals(b.get("type")) && src.equals(b.get("src"))) n++;
        }
        return n;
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
