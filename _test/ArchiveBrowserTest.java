/** v3.10.0 wxr：压缩包树形浏览回归（ZIP / 嵌套 ZIP / TAR / TAR.GZ） */
package cn.wxr.decompiler.core;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class ArchiveBrowserTest {
    private static int pass, fail;

    public static void main(String[] args) throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"), "cc-archive-test-" + System.nanoTime());
        if (!dir.mkdirs()) throw new IOException("无法创建测试目录 " + dir);
        try {
            // 内层压缩包
            ByteArrayOutputStream innerBytes = new ByteArrayOutputStream();
            ZipOutputStream inner = new ZipOutputStream(innerBytes);
            put(inner, "deep/内层.py", "print('中文')\n");
            put(inner, "deep/data.json", "{\"ok\":true}");
            inner.close();

            File zip = new File(dir, "示例 包.zip");
            ZipOutputStream z = new ZipOutputStream(new FileOutputStream(zip));
            put(z, "README.txt", "第一行\n第二行");
            put(z, "src/main.go", "package main\n");
            put(z, "docs/说明.docx", "fake-docx");
            put(z, "media/v.png", "fake-png");
            z.putNextEntry(new ZipEntry("nested.zip"));
            z.write(innerBytes.toByteArray());
            z.closeEntry();
            z.close();

            check("识别 zip", ArchiveBrowser.isArchive(zip), true);
            check("不误判 docx", ArchiveBrowser.isArchive(new File("a.docx")), false);
            check("7z 提示可读", ArchiveBrowser.unsupportedReason("a.7z").contains("zip"), true);

            Map<String, Object> tree = ArchiveBrowser.list(zip, new ArrayList<String>());
            check("条目总数", tree.get("total"), 5);
            boolean hasGo = false, hasNested = false, hasOffice = false;
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> entries = (List<Map<String, Object>>) tree.get("entries");
            for (Map<String, Object> e : entries) {
                String p = String.valueOf(e.get("path"));
                if (p.equals("src/main.go")) { hasGo = true; check("go 归类", e.get("kind"), "text"); }
                if (p.equals("nested.zip")) { hasNested = true; check("嵌套包归类", e.get("kind"), "archive"); }
                if (p.equals("docs/说明.docx")) { hasOffice = true; check("办公归类", e.get("kind"), "office"); }
            }
            check("go 条目存在", hasGo, true);
            check("嵌套包存在", hasNested, true);
            check("办公条目存在", hasOffice, true);

            Map<String, Object> txt = ArchiveBrowser.readText(zip, new ArrayList<String>(), "README.txt");
            check("文本编码", txt.get("encoding"), "UTF-8");
            check("文本内容", String.valueOf(txt.get("text")).contains("第二行"), true);

            List<String> chain = new ArrayList<String>();
            chain.add("nested.zip");
            Map<String, Object> innerTree = ArchiveBrowser.list(zip, chain);
            check("嵌套包条目数", innerTree.get("total"), 2);
            Map<String, Object> py = ArchiveBrowser.readText(zip, chain, "deep/内层.py");
            check("嵌套文本", String.valueOf(py.get("text")).contains("中文"), true);

            File extracted = ArchiveBrowser.extract(zip, chain, "deep/内层.py");
            check("抽取后文件名", extracted.getName(), "内层.py");
            check("抽取后存在", extracted.isFile(), true);

            // tar + gzip 归一化
            byte[] tar = tar(map("a.txt", "tar 内容", "lib/b.py", "print(1)"));
            File tarFile = new File(dir, "归档.tar");
            write(tarFile, tar);
            check("识别 tar", ArchiveBrowser.isArchive(tarFile), true);
            Map<String, Object> tt = ArchiveBrowser.list(tarFile, new ArrayList<String>());
            check("tar 条目数", tt.get("total"), 2);
            Map<String, Object> tr = ArchiveBrowser.readText(tarFile, new ArrayList<String>(), "a.txt");
            check("tar 文本", String.valueOf(tr.get("text")), "tar 内容");

            File tgz = new File(dir, "归档.tar.gz");
            ByteArrayOutputStream gz = new ByteArrayOutputStream();
            GZIPOutputStream gout = new GZIPOutputStream(gz);
            gout.write(tar);
            gout.close();
            write(tgz, gz.toByteArray());
            Map<String, Object> gt = ArchiveBrowser.list(tgz, new ArrayList<String>());
            check("tgz 条目数", gt.get("total"), 2);

            // 不存在的条目要报错而不是返回空
            boolean threw = false;
            try { ArchiveBrowser.readText(zip, new ArrayList<String>(), "missing.txt"); }
            catch (IOException e) { threw = true; }
            check("缺失条目报错", threw, true);
        } finally {
            del(dir);
        }
        System.out.println("ArchiveBrowserTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    private static void put(ZipOutputStream z, String name, String text) throws IOException {
        z.putNextEntry(new ZipEntry(name));
        z.write(text.getBytes("UTF-8"));
        z.closeEntry();
    }

    private static byte[] tar(Map<String, String> files) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        for (Map.Entry<String, String> e : files.entrySet()) {
            byte[] data = e.getValue().getBytes("UTF-8");
            byte[] h = new byte[512];
            putStr(h, 0, 100, e.getKey());
            putOct(h, 124, 12, data.length);
            h[156] = '0';
            System.arraycopy("ustar\0".getBytes("UTF-8"), 0, h, 257, 6);
            bos.write(h);
            bos.write(data);
            int pad = (512 - (data.length % 512)) % 512;
            for (int i = 0; i < pad; i++) bos.write(0);
        }
        bos.write(new byte[1024]);
        return bos.toByteArray();
    }

    private static void putStr(byte[] b, int off, int len, String s) {
        byte[] src = s.getBytes(java.nio.charset.Charset.forName("UTF-8"));
        System.arraycopy(src, 0, b, off, Math.min(src.length, len));
    }

    private static void putOct(byte[] b, int off, int len, long value) {
        String s = Long.toOctalString(value);
        for (int i = 0; i < len - 1; i++) b[off + i] = '0';
        byte[] src = s.getBytes(java.nio.charset.Charset.forName("UTF-8"));
        System.arraycopy(src, 0, b, off + len - 1 - src.length, src.length);
    }

    private static void write(File f, byte[] data) throws IOException {
        FileOutputStream fo = new FileOutputStream(f);
        fo.write(data);
        fo.close();
    }

    private static Map<String, String> map(String... kv) {
        Map<String, String> m = new java.util.LinkedHashMap<String, String>();
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    private static void check(String name, Object actual, Object expect) {
        boolean ok = String.valueOf(expect).equals(String.valueOf(actual));
        if (ok) pass++;
        else { fail++; System.out.println("FAIL " + name + ": expected=" + expect + " actual=" + actual); }
    }

    private static void del(File f) {
        File[] cs = f.listFiles();
        if (cs != null) for (File c : cs) c.delete();
        f.delete();
    }
}
