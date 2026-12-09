/**
 * ApiServer380Test —— 反编译工坊功能组件（本地 HTTP 桥接层端到端测试）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * 【测什么】
 * 1) /api/ping 与 /api/bootstrap 可达
 * 2) token 校验生效（无 token 返回 403）
 * 3) /api/project/open 能打开真实 jar，/api/project/tree 返回文件列表
 * 4) /api/file/read 能读出反编译源码
 * 5) /api/search 能搜到内容
 * 6) /api/nav/classes 能找到类
 * 7) /api/engine/list 返回三引擎信息
 * 8) 未知路由返回 404
 *
 * 用法：java -cp build/classes ApiServer380Test <jar路径>
 */
import cn.wxr.decompiler.core.http.ApiRoutes;
import cn.wxr.decompiler.core.http.LocalApiServer;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

public class ApiServer380Test {

    static int pass = 0;
    static int fail = 0;
    static LocalApiServer server;
    static String base;
    static String token;

    static void ok(String name) {
        pass++;
        System.out.println("  PASS  " + name);
    }

    static void bad(String name, String why) {
        fail++;
        System.out.println("  FAIL  " + name + " :: " + why);
    }

    static void check(String name, boolean cond, String why) {
        if (cond) ok(name);
        else bad(name, why);
    }

    /** 发请求，返回 [状态码, 响应体]。 */
    static Object[] req(String method, String path, String tk) throws Exception {
        return req(method, path, tk, null);
    }

    /** 带 JSON body 的请求；用来验证 /api/config 的白名单与规范化。 */
    static Object[] req(String method, String path, String tk, String body) throws Exception {
        URL u = new URL(base + path);
        HttpURLConnection c = (HttpURLConnection) u.openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(5000);
        c.setReadTimeout(120000);
        if (tk != null) c.setRequestProperty("X-CC-Token", tk);
        if (body != null) {
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            c.setDoOutput(true);
            OutputStream os = c.getOutputStream();
            try {
                os.write(body.getBytes("UTF-8"));
            } finally {
                os.close();
            }
        }
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        StringBuilder sb = new StringBuilder();
        if (in != null) {
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
            r.close();
        }
        return new Object[]{code, sb.toString()};
    }

    /** 带自定义请求头的请求；用来验证 Range / Content-Type。 */
    static Object[] req(String method, String path, String tk, String header, String value) throws Exception {
        URL u = new URL(base + path);
        HttpURLConnection c = (HttpURLConnection) u.openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(5000);
        c.setReadTimeout(120000);
        if (tk != null) c.setRequestProperty("X-CC-Token", tk);
        if (header != null) c.setRequestProperty(header, value);
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        StringBuilder sb = new StringBuilder();
        if (in != null) {
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.ISO_8859_1));
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
            r.close();
        }
        return new Object[]{code, sb.toString(), c.getHeaderField("Content-Range"),
                c.getHeaderField("Content-Type"), c.getHeaderField("Accept-Ranges")};
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            System.out.println("用法: java -cp build/classes ApiServer380Test <jar路径>");
            System.exit(2);
        }
        String jar = args[0];

        System.out.println("=== v3.8.0 HTTP 桥接层端到端测试 ===");
        server = new LocalApiServer(0);
        ApiRoutes routes = new ApiRoutes(server);
        routes.register();
        server.start();
        base = server.baseUrl();
        token = server.token();
        System.out.println("服务已启动: " + base);

        try {
            // 1) ping
            Object[] r = req("GET", "/api/ping", null);
            check("ping 可达", ((Integer) r[0]) == 200, "code=" + r[0] + " body=" + r[1]);

            // 2) bootstrap 返回 token
            r = req("GET", "/api/bootstrap", null);
            check("bootstrap 返回 token", ((Integer) r[0]) == 200 && String.valueOf(r[1]).contains(token),
                    "code=" + r[0] + " body=" + r[1]);

            // 3) 无 token 访问业务接口 → 403
            r = req("GET", "/api/project/info", null);
            check("无 token 被拒(403)", ((Integer) r[0]) == 403, "code=" + r[0] + " body=" + r[1]);

            // 4) 错误 token → 403
            r = req("GET", "/api/project/info", "wrong-token");
            check("错 token 被拒(403)", ((Integer) r[0]) == 403, "code=" + r[0] + " body=" + r[1]);

            // 5) 打开工程（path 走查询参数）
            r = req("POST", "/api/project/open?path=" + urlEnc(jar), token);
            String body = String.valueOf(r[1]);
            check("打开工程成功", ((Integer) r[0]) == 200 && body.contains("\"ok\":true"),
                    "code=" + r[0] + " body=" + body);

            // 6) 文件树
            r = req("GET", "/api/project/tree", token);
            body = String.valueOf(r[1]);
            check("文件树非空", ((Integer) r[0]) == 200 && body.contains("\"files\""),
                    "code=" + r[0] + " body=" + body);

            // 7) 取第一个 class 文件并读取
            String rel = firstClassRel(String.valueOf(r[1]));
            check("能解析出 class 相对路径", rel != null, "tree=" + String.valueOf(r[1]).substring(0,
                    Math.min(300, String.valueOf(r[1]).length())));
            if (rel != null) {
                r = req("GET", "/api/file/read?rel=" + urlEnc(rel), token);
                body = String.valueOf(r[1]);
                check("读取文件返回内容", ((Integer) r[0]) == 200 && body.contains("\"text\""),
                        "code=" + r[0] + " body=" + body.substring(0, Math.min(200, body.length())));
                check("读取文件带字节数（右上角统计用）", body.contains("\"size\""),
                        "body=" + body.substring(0, Math.min(200, body.length())));
            }

            // 8) 搜索
            r = req("GET", "/api/search?q=class", token);
            body = String.valueOf(r[1]);
            check("搜索接口可用", ((Integer) r[0]) == 200 && body.contains("\"hits\""),
                    "code=" + r[0] + " body=" + body.substring(0, Math.min(200, body.length())));

            // 8b) v3.11.1 一键全量反编译整个工程
            r = req("POST", "/api/project/decompile", token);
            body = String.valueOf(r[1]);
            check("一键全量反编译接口可用", ((Integer) r[0]) == 200
                            && body.contains("\"ok\":true") && body.contains("\"javaCount\""),
                    "code=" + r[0] + " body=" + body.substring(0, Math.min(240, body.length())));

            // 9) 引擎列表
            r = req("GET", "/api/engine/list", token);
            body = String.valueOf(r[1]);
            check("引擎列表含三引擎", ((Integer) r[0]) == 200 && body.contains("Fernflower")
                    && body.contains("CFR") && body.contains("jadx"),
                    "code=" + r[0] + " body=" + body.substring(0, Math.min(300, body.length())));

            // 10) 导航：找类
            r = req("GET", "/api/nav/classes?name=Object", token);
            body = String.valueOf(r[1]);
            check("导航查类可用", ((Integer) r[0]) == 200 && body.contains("\"targets\""),
                    "code=" + r[0] + " body=" + body.substring(0, Math.min(200, body.length())));

            // 11) 配置：读、写规范化、非法值拒绝
            r = req("GET", "/api/config", token);
            body = String.valueOf(r[1]);
            check("配置接口可用", ((Integer) r[0]) == 200 && body.contains("\"version\""),
                    "code=" + r[0] + " body=" + body);
            String oldTheme = jsonStr(body, "theme");
            String oldLang = jsonStr(body, "lang");

            r = req("POST", "/api/config", token,
                    "{\"theme\":\"  DARK  \",\"lang\":\" zh-tw \"}");
            body = String.valueOf(r[1]);
            check("配置写入规范化主题/语言",
                    ((Integer) r[0]) == 200
                            && body.contains("\"theme\":\"dark\"")
                            && body.contains("\"lang\":\"zh-TW\""),
                    "code=" + r[0] + " body=" + body);

            r = req("POST", "/api/config", token,
                    "{\"theme\":\"blink\",\"lang\":\"xx-pirate\"}");
            body = String.valueOf(r[1]);
            check("配置写入拒绝非法主题/语言",
                    ((Integer) r[0]) == 200
                            && body.contains("\"theme\":\"dark\"")
                            && body.contains("\"lang\":\"zh-TW\""),
                    "code=" + r[0] + " body=" + body);

            if (oldTheme != null && oldLang != null) {
                r = req("POST", "/api/config", token,
                        "{\"theme\":\"" + oldTheme + "\",\"lang\":\"" + oldLang + "\"}");
                check("配置测试后恢复原值", ((Integer) r[0]) == 200,
                        "code=" + r[0] + " body=" + r[1]);
            }

            // 12) v3.9.0：Notepad++ 式本地文件读取（普通文本 + Office 抽取）
            java.io.File tmp = java.io.File.createTempFile("cc-doc-test-", ".txt");
            java.nio.file.Files.write(tmp.toPath(), "API_DOC_MARK 中文".getBytes("GBK"));
            try {
                r = req("POST", "/api/document/read?path=" + urlEnc(tmp.getAbsolutePath()), token);
                body = String.valueOf(r[1]);
                check("本地文本读取接口", ((Integer) r[0]) == 200 && body.contains("API_DOC_MARK 中文"),
                        "code=" + r[0] + " body=" + body.substring(0, Math.min(200, body.length())));
                check("本地文本返回原始字节数", body.contains("\"size\":" + tmp.length()),
                        "body=" + body.substring(0, Math.min(200, body.length())));
            } finally {
                tmp.delete();
            }

            // v3.11.1：PDF 即使被误命名为 .txt 也绝不能按文本吐正文（乱码根因回归）
            java.io.File fakeTxt = java.io.File.createTempFile("cc-pdf-as-txt-", ".txt");
            java.nio.file.Files.write(fakeTxt.toPath(),
                    "%PDF-1.5\n1 0 obj\n<< /Type /Catalog >>\nendobj\n%%EOF\n".getBytes("ISO-8859-1"));
            try {
                r = req("POST", "/api/document/read?path=" + urlEnc(fakeTxt.getAbsolutePath()), token);
                body = String.valueOf(r[1]);
                check("PDF 二进制阻止按文本读取", ((Integer) r[0]) == 200
                                && body.contains("\"blocked\":true")
                                && body.contains("\"kind\":\"pdf\"")
                                && !body.contains("%PDF-1.5"),
                        "code=" + r[0] + " body=" + body.substring(0, Math.min(240, body.length())));
            } finally {
                fakeTxt.delete();
            }

            java.io.File docx = java.io.File.createTempFile("cc-doc-test-", ".docx");
            java.util.zip.ZipOutputStream zo = new java.util.zip.ZipOutputStream(
                    new java.io.FileOutputStream(docx));
            zo.putNextEntry(new java.util.zip.ZipEntry("word/document.xml"));
            zo.write(("<w:document xmlns:w='urn:w'><w:body><w:p><w:r><w:t>OFFICE_API_MARK</w:t>"
                    + "</w:r></w:p></w:body></w:document>").getBytes("UTF-8"));
            zo.closeEntry();
            zo.putNextEntry(new java.util.zip.ZipEntry("word/media/p.png"));
            zo.write("OFFICE_PART_MARK".getBytes("UTF-8"));
            zo.closeEntry();
            zo.close();
            try {
                r = req("POST", "/api/document/read?path=" + urlEnc(docx.getAbsolutePath()), token);
                body = String.valueOf(r[1]);
                check("Office 抽取接口", ((Integer) r[0]) == 200 && body.contains("OFFICE_API_MARK"),
                        "code=" + r[0] + " body=" + body.substring(0, Math.min(200, body.length())));

                r = req("POST", "/api/document/analyze?path=" + urlEnc(docx.getAbsolutePath()), token);
                body = String.valueOf(r[1]);
                check("Office 结构化接口", ((Integer) r[0]) == 200
                                && body.contains("\"kind\":\"word\"")
                                && body.contains("\"blocks\"")
                                && body.contains("OFFICE_API_MARK"),
                        "code=" + r[0] + " body=" + body.substring(0, Math.min(300, body.length())));

                String purl = "/api/office/part?path=" + urlEnc(docx.getAbsolutePath())
                        + "&part=word%2Fmedia%2Fp.png&token=" + urlEnc(token);
                Object[] pr = req("GET", purl, null, null, null);
                check("Office 内嵌图片部件接口", ((Integer) pr[0]) == 200
                                && "OFFICE_PART_MARK".equals(pr[1]) && "image/png".equals(pr[3]),
                        "code=" + pr[0] + " body=" + pr[1] + " type=" + pr[3]);
            } finally {
                docx.delete();
            }

            // 13) v3.9.0：媒体元信息 + Range 流式输出（img/video 用 query token）
            java.io.File media = java.io.File.createTempFile("cc-media-test-", ".png");
            java.nio.file.Files.write(media.toPath(), "MEDIA_RANGE_MARK".getBytes("US-ASCII"));
            try {
                r = req("GET", "/api/media/info?path=" + urlEnc(media.getAbsolutePath()), token);
                body = String.valueOf(r[1]);
                check("媒体元信息接口", ((Integer) r[0]) == 200
                                && body.contains("\"kind\":\"image\"")
                                && body.contains("\"mime\":\"image/png\"")
                                && body.contains("\"size\":" + media.length()),
                        "code=" + r[0] + " body=" + body);

                String queryUrl = "/api/media/file?path=" + urlEnc(media.getAbsolutePath())
                        + "&token=" + urlEnc(token);
                Object[] rr = req("GET", queryUrl, null, "Range", "bytes=0-3");
                check("媒体 Range 返回 206", ((Integer) rr[0]) == 206,
                        "code=" + rr[0] + " body=" + rr[1]);
                check("媒体 Range 正文正确", "MEDI".equals(rr[1]), "body=" + rr[1]);
                check("媒体 Range 响应头", String.valueOf(rr[2]).contains("bytes 0-3/")
                                && "image/png".equals(rr[3]) && "bytes".equals(rr[4]),
                        "range=" + rr[2] + " type=" + rr[3] + " accept=" + rr[4]);

                rr = req("GET", queryUrl, null, "Range", "bytes=99999-");
                check("媒体非法 Range 返回 416", ((Integer) rr[0]) == 416, "code=" + rr[0]);
            } finally {
                media.delete();
            }

            // 13.3) v3.10.2：无扩展名文件按内容嗅探 + 读取接口返回语言
            java.io.File sniff = java.io.File.createTempFile("cc-sniff-api-", "");
            java.nio.file.Files.write(sniff.toPath(),
                    "<?xml version=\"1.0\"?><root xmlns:x=\"urn:x\"><x:a>1</x:a></root>".getBytes("UTF-8"));
            try {
                r = req("GET", "/api/file/sniff?path=" + urlEnc(sniff.getAbsolutePath()), token);
                body = String.valueOf(r[1]);
                check("无扩展名嗅探接口", ((Integer) r[0]) == 200
                                && body.contains("\"binary\":false")
                                && body.contains("\"lang\":\"xml\"")
                                && body.contains("\"kind\":\"text\""),
                        "code=" + r[0] + " body=" + body);

                r = req("POST", "/api/document/read?path=" + urlEnc(sniff.getAbsolutePath()), token);
                body = String.valueOf(r[1]);
                check("文本读取返回语言", ((Integer) r[0]) == 200
                                && body.contains("\"lang\":\"xml\""),
                        "code=" + r[0] + " body=" + body.substring(0, Math.min(200, body.length())));
            } finally {
                sniff.delete();
            }

            // 13.4) v3.10.1：PDF 走媒体 Range 通道，pdf.js 按页取流
            java.io.File pdf = java.io.File.createTempFile("cc-pdf-test-", ".pdf");
            java.nio.file.Files.write(pdf.toPath(), "%PDF-1.7 PDF_RANGE_MARK".getBytes("US-ASCII"));
            try {
                r = req("GET", "/api/media/info?path=" + urlEnc(pdf.getAbsolutePath()), token);
                body = String.valueOf(r[1]);
                check("PDF 元信息接口", ((Integer) r[0]) == 200
                                && body.contains("\"kind\":\"pdf\"")
                                && body.contains("\"mime\":\"application/pdf\""),
                        "code=" + r[0] + " body=" + body);
                String purl = "/api/media/file?path=" + urlEnc(pdf.getAbsolutePath())
                        + "&token=" + urlEnc(token);
                Object[] pr = req("GET", purl, null, "Range", "bytes=0-4");
                check("PDF Range 206 + MIME", ((Integer) pr[0]) == 206
                                && "%PDF-".equals(pr[1]) && "application/pdf".equals(pr[3]),
                        "code=" + pr[0] + " body=" + pr[1] + " type=" + pr[3]);
            } finally {
                pdf.delete();
            }

            // 13.5) v3.10.0：压缩包树 / 读取 / Range + XLSX 单元格写回
            java.io.File zipf = java.io.File.createTempFile("cc-archive-api-", ".zip");
            java.util.zip.ZipOutputStream zo2 = new java.util.zip.ZipOutputStream(
                    new java.io.FileOutputStream(zipf));
            zo2.putNextEntry(new java.util.zip.ZipEntry("a.txt"));
            zo2.write("ARCHIVE_API_MARK".getBytes("UTF-8"));
            zo2.closeEntry();
            // v3.18.0 wxr：多放一个二进制条目，验证回写只动目标条目、且拒绝改二进制
            zo2.putNextEntry(new java.util.zip.ZipEntry("b.bin"));
            zo2.write(new byte[]{0x00, 0x01, 0x02, 0x03});
            zo2.closeEntry();
            zo2.close();
            try {
                String ap = jsonEsc(zipf.getAbsolutePath());
                r = req("POST", "/api/archive/tree", token,
                        "{\"path\":\"" + ap + "\",\"chain\":[]}");
                body = String.valueOf(r[1]);
                check("压缩包树接口", ((Integer) r[0]) == 200 && body.contains("\"entries\"")
                                && body.contains("a.txt"),
                        "code=" + r[0] + " body=" + body.substring(0, Math.min(200, body.length())));

                r = req("POST", "/api/archive/read", token,
                        "{\"path\":\"" + ap + "\",\"chain\":[],\"entry\":\"a.txt\"}");
                body = String.valueOf(r[1]);
                check("压缩包内文本读取", ((Integer) r[0]) == 200 && body.contains("ARCHIVE_API_MARK"),
                        "code=" + r[0] + " body=" + body.substring(0, Math.min(200, body.length())));

                String aurl = "/api/archive/file?path=" + urlEnc(zipf.getAbsolutePath())
                        + "&chain=%5B%5D&entry=a.txt&token=" + urlEnc(token);
                Object[] ar = req("GET", aurl, null, "Range", "bytes=0-3");
                check("压缩包内媒体 Range 206", ((Integer) ar[0]) == 206 && "ARCH".equals(ar[1]),
                        "code=" + ar[0] + " body=" + ar[1]);

                // v3.18.0 wxr：包内回写接口。界面上 Ctrl+S 保存压缩包内条目走的就是这条，
                // 前面那些只验证了「能读」，这里补「能改且改得对」。
                r = req("POST", "/api/archive/write", token,
                        "{\"path\":\"" + ap + "\",\"chain\":[],\"entry\":\"a.txt\","
                                + "\"text\":\"WRITTEN_VIA_HTTP\"}");
                body = String.valueOf(r[1]);
                check("压缩包内文本回写", ((Integer) r[0]) == 200 && body.contains("\"size\""),
                        "code=" + r[0] + " body=" + body.substring(0, Math.min(200, body.length())));

                r = req("POST", "/api/archive/read", token,
                        "{\"path\":\"" + ap + "\",\"chain\":[],\"entry\":\"a.txt\"}");
                body = String.valueOf(r[1]);
                check("回写后读到新内容", ((Integer) r[0]) == 200 && body.contains("WRITTEN_VIA_HTTP")
                                && !body.contains("ARCHIVE_API_MARK"),
                        "code=" + r[0] + " body=" + body.substring(0, Math.min(200, body.length())));

                // 二进制条目不能硬改，否则 class / 图片会被写成文本而彻底损坏
                r = req("POST", "/api/archive/write", token,
                        "{\"path\":\"" + ap + "\",\"chain\":[],\"entry\":\"b.bin\",\"text\":\"X\"}");
                check("二进制条目拒绝回写", ((Integer) r[0]) >= 400,
                        "code=" + r[0] + " body=" + String.valueOf(r[1]).substring(0,
                                Math.min(160, String.valueOf(r[1]).length())));

                r = req("POST", "/api/archive/tree", token,
                        "{\"path\":\"" + ap + "\",\"chain\":[]}");
                body = String.valueOf(r[1]);
                check("回写后条目集合不变", ((Integer) r[0]) == 200
                                && body.contains("a.txt") && body.contains("b.bin"),
                        "code=" + r[0] + " body=" + body.substring(0, Math.min(200, body.length())));
            } finally {
                zipf.delete();
            }

            java.io.File xlsxEdit = java.io.File.createTempFile("cc-edit-api-", ".xlsx");
            java.util.zip.ZipOutputStream zo3 = new java.util.zip.ZipOutputStream(
                    new java.io.FileOutputStream(xlsxEdit));
            zo3.putNextEntry(new java.util.zip.ZipEntry("[Content_Types].xml"));
            zo3.write("<Types xmlns='http://schemas.openxmlformats.org/package/2006/content-types'>"
                    .getBytes("UTF-8"));
            zo3.write("<Default Extension='xml' ContentType='application/xml'/></Types>".getBytes("UTF-8"));
            zo3.closeEntry();
            zo3.putNextEntry(new java.util.zip.ZipEntry("_rels/.rels"));
            zo3.write("<Relationships xmlns='http://schemas.openxmlformats.org/package/2006/relationships'/>"
                    .getBytes("UTF-8"));
            zo3.closeEntry();
            zo3.putNextEntry(new java.util.zip.ZipEntry("xl/workbook.xml"));
            zo3.write("<workbook><sheets><sheet name='S1' r:id='rId1'/></sheets></workbook>".getBytes("UTF-8"));
            zo3.closeEntry();
            zo3.putNextEntry(new java.util.zip.ZipEntry("xl/_rels/workbook.xml.rels"));
            zo3.write(("<Relationships><Relationship Id='rId1' Target='worksheets/sheet1.xml'/>"
                    + "</Relationships>").getBytes("UTF-8"));
            zo3.closeEntry();
            zo3.putNextEntry(new java.util.zip.ZipEntry("xl/worksheets/sheet1.xml"));
            zo3.write("<worksheet><sheetData><row r='1'><c r='A1'><v>1</v></c></row>"
                    .getBytes("UTF-8"));
            zo3.write("</sheetData></worksheet>".getBytes("UTF-8"));
            zo3.closeEntry();
            zo3.close();
            try {
                String ep = jsonEsc(xlsxEdit.getAbsolutePath());
                r = req("POST", "/api/document/edit-cell", token,
                        "{\"path\":\"" + ep + "\",\"sheet\":\"S1\",\"ref\":\"A1\","
                                + "\"value\":\"SUM(1,2)\",\"formula\":true}");
                check("单元格写回接口", ((Integer) r[0]) == 200 && String.valueOf(r[1]).contains("\"ok\":true"),
                        "code=" + r[0] + " body=" + r[1]);
                check("写回返回校验与备份", String.valueOf(r[1]).contains("\"validated\":true")
                                && String.valueOf(r[1]).contains("\"backup\":\""),
                        "body=" + r[1]);
                r = req("GET", "/api/document/validate?path=" + urlEnc(xlsxEdit.getAbsolutePath()), token);
                check("结构校验接口", ((Integer) r[0]) == 200
                                && String.valueOf(r[1]).contains("\"valid\":true"),
                        "code=" + r[0] + " body=" + r[1]);
                r = req("POST", "/api/document/analyze?path=" + urlEnc(xlsxEdit.getAbsolutePath()), token);
                body = String.valueOf(r[1]);
                check("写回后公式可识别", ((Integer) r[0]) == 200 && body.contains("SUM(1,2)"),
                        "code=" + r[0] + " body=" + body.substring(0, Math.min(300, body.length())));
            } finally {
                xlsxEdit.delete();
            }

            // 13b) v3.12.0 文件版本历史 HTTP 端到端
            java.io.File verSrc = java.io.File.createTempFile("cc-version-test-", ".txt");
            java.nio.file.Files.write(verSrc.toPath(), "version-api-content-1".getBytes("UTF-8"));
            try {
                r = req("POST", "/api/history/open?path=" + urlEnc(verSrc.getAbsolutePath()), token);
                body = String.valueOf(r[1]);
                check("history/open 打开即备份原版", ((Integer) r[0]) == 200
                                && body.contains("\"matched\":true") && body.contains("\"origin\""),
                        "code=" + r[0] + " body=" + body.substring(0, Math.min(240, body.length())));
                r = req("GET", "/api/history/versions?path=" + urlEnc(verSrc.getAbsolutePath()), token);
                check("history/versions 列出版本", ((Integer) r[0]) == 200
                                && String.valueOf(r[1]).contains("\"versions\""),
                        "code=" + r[0]);
                r = req("GET", "/api/history/groups", token);
                check("history/groups 列出版本组", ((Integer) r[0]) == 200
                                && String.valueOf(r[1]).contains("\"groups\""),
                        "code=" + r[0]);
                r = req("POST", "/api/history/session?path=" + urlEnc(verSrc.getAbsolutePath()), token,
                        "{\"text\":\"version-api-content-2\"}");
                check("history/session 关闭留编辑版本", ((Integer) r[0]) == 200
                                && String.valueOf(r[1]).contains("\"ok\":true"),
                        "code=" + r[0] + " body=" + r[1]);
                r = req("GET", "/api/history/content?group=nope&file=origin_x", token);
                // 不存在的组返回明确错误，不能静默 200 也不允许进程崩溃
                check("history/content 接口可达", ((Integer) r[0]) >= 400
                                && String.valueOf(r[1]).contains("版本组不存在"),
                        "code=" + r[0] + " body=" + r[1]);
                r = req("POST", "/api/history/wipe", token, "{\"group\":\"../evil\"}");
                check("history/wipe 拒绝路径穿越", ((Integer) r[0]) != 200, "code=" + r[0]);
            } finally {
                verSrc.delete();
            }

            // 13b) v3.13.0 二进制查看器 HTTP 接口
            java.io.File binSrc = java.io.File.createTempFile("cc-binary-test-", ".dll");
            byte[] peHead = new byte[0x80];
            peHead[0] = 'M'; peHead[1] = 'Z'; peHead[0x3C] = 0x40;
            peHead[0x40] = 'P'; peHead[0x41] = 'E';
            java.nio.file.Files.write(binSrc.toPath(), peHead);
            try {
                String binPath = binSrc.getAbsolutePath();
                r = req("GET", "/api/binary/info?path=" + urlEnc(binPath), token);
                body = String.valueOf(r[1]);
                check("binary/info 解析 PE 头", ((Integer) r[0]) == 200
                                && body.contains("\"format\"") && (body.contains("PE") || body.contains("DLL")),
                        "code=" + r[0] + " body=" + body.substring(0, Math.min(160, body.length())));
                r = req("GET", "/api/binary/dump?path=" + urlEnc(binPath) + "&offset=0&length=16", token);
                body = String.valueOf(r[1]);
                check("binary/dump 返回三列", ((Integer) r[0]) == 200
                                && body.contains("\"hex\"") && body.contains("\"ascii\"") && body.contains("\"offset\""),
                        "code=" + r[0]);
                r = req("GET", "/api/binary/strings?path=" + urlEnc(binPath) + "&minLen=4", token);
                check("binary/strings 接口可达", ((Integer) r[0]) == 200
                                && String.valueOf(r[1]).contains("\"strings\""),
                        "code=" + r[0]);
                // qi 对非法值容错降级为 0：不能崩、不能 500，offset 回落 0
                r = req("GET", "/api/binary/dump?path=" + urlEnc(binPath) + "&offset=abc&length=16", token);
                check("binary/dump 非法 offset 安全降级", ((Integer) r[0]) == 200
                                && String.valueOf(r[1]).contains("\"offset\":0"),
                        "code=" + r[0] + " body=" + r[1]);
                r = req("GET", "/api/binary/info?path=" + urlEnc(binPath + ".notexist"), token);
                check("binary/info 拒绝不存在文件", ((Integer) r[0]) != 200, "code=" + r[0]);
            } finally {
                binSrc.delete();
            }

            // 13c) v3.13.1 文件磁盘指纹接口（外部改动检测）
            java.io.File statSrc = java.io.File.createTempFile("cc-stat-test-", ".txt");
            java.nio.file.Files.write(statSrc.toPath(), "stat-content".getBytes("UTF-8"));
            try {
                r = req("GET", "/api/file/stat?path=" + urlEnc(statSrc.getAbsolutePath()), token);
                body = String.valueOf(r[1]);
                check("file/stat 返回 mtime 与 size", ((Integer) r[0]) == 200
                                && body.contains("\"mtime\"") && body.contains("\"size\"")
                                && body.contains("\"size\":12"),
                        "code=" + r[0] + " body=" + body);
                long oldMtime = statSrc.lastModified();
                java.nio.file.Files.write(statSrc.toPath(), "stat-content-changed!!".getBytes("UTF-8"));
                statSrc.setLastModified(oldMtime + 5000);
                r = req("GET", "/api/file/stat?path=" + urlEnc(statSrc.getAbsolutePath()), token);
                body = String.valueOf(r[1]);
                check("file/stat 反映外部改动后的 mtime/size", ((Integer) r[0]) == 200
                                && body.contains("\"size\":22"),
                        "code=" + r[0] + " body=" + body);
                r = req("GET", "/api/file/stat?path=" + urlEnc(statSrc.getAbsolutePath() + ".notexist"), token);
                check("file/stat 拒绝不存在文件", ((Integer) r[0]) != 200, "code=" + r[0]);
            } finally {
                statSrc.delete();
            }

            // 14) 未知路由 404
            r = req("GET", "/api/no-such-api", token);
            check("未知路由 404", ((Integer) r[0]) == 404, "code=" + r[0]);
        } finally {
            server.stop();
        }

        System.out.println("=== 结果: " + pass + " 通过, " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }

    /** 从 tree 响应 JSON 里抠出第一个 .class 相对路径。 */
    static String firstClassRel(String json) {
        int i = json.indexOf("\"path\":\"");
        while (i >= 0) {
            int s = i + 8;
            int e = json.indexOf('"', s);
            if (e < 0) return null;
            String p = json.substring(s, e);
            if (p.endsWith(".class")) return p;
            i = json.indexOf("\"path\":\"", e);
        }
        return null;
    }

    /** 极简 JSON 字符串取值；测试响应里的 theme/lang 都是普通值，不需要完整解析器。 */
    static String jsonStr(String json, String key) {
        String needle = "\"" + key + "\":\"";
        int i = json.indexOf(needle);
        if (i < 0) return null;
        int start = i + needle.length();
        int end = json.indexOf('"', start);
        return end < 0 ? null : json.substring(start, end);
    }

    static String jsonEsc(String s) {
        return String.valueOf(s).replace("\\", "\\\\").replace("\"", "\\\"");
    }

    static String urlEnc(String s) {
        try {
            return java.net.URLEncoder.encode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }
}
