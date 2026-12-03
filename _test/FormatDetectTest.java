package cn.wxr.decompiler.core;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** v2.9 多格式识别 + 并行解包自测 */
public class FormatDetectTest {
    static int pass = 0, fail = 0;

    public static void main(String[] a) throws Exception {
        File dir = new File("_test\\fmt");
        IoUtil.deleteDir(dir);
        dir.mkdirs();

        // 1. zip 写两个文件（够触发并行路径）
        File zip = new File(dir, "sample.zip");
        ZipOutputStream zo = new ZipOutputStream(new FileOutputStream(zip));
        for (int i = 0; i < 300; i++) {
            zo.putNextEntry(new ZipEntry("pkg/sub/file" + i + ".txt"));
            zo.write(("hello-" + i).getBytes(StandardCharsets.UTF_8));
            zo.closeEntry();
        }
        zo.close();
        eq("zip 扩展名 -> ARCHIVE_ZIP", FormatDetect.detect(zip).kind, FormatDetect.Kind.ARCHIVE_ZIP);
        File out1 = new File(dir, "out1");
        ArchiveOpener.open(zip, out1);
        eq("zip 解包文件数", countRec(out1), 300);

        // 2. 未知扩展名但 zip 魔数 -> 按内容识别解包
        File weird = new File(dir, "unknown.dat");
        copy(zip, weird);
        eq("dat + zip 魔数 -> ARCHIVE_ZIP", FormatDetect.detect(weird).kind, FormatDetect.Kind.ARCHIVE_ZIP);
        File out2 = new File(dir, "out2");
        ArchiveOpener.open(weird, out2);
        eq("dat(zip) 解包文件数", countRec(out2), 300);

        // 3. tgz：tar.gz
        File tar = new File(dir, "inner.tar");
        writeTar(tar, new String[][]{
                {"docs/readme.txt", "readme content"},
                {"docs/sub/a.txt", "aaa"},
                {"top.txt", "top"}});
        File tgz = new File(dir, "bundle.tgz");
        gzip(tar, tgz);
        eq("tgz -> GZIP", FormatDetect.detect(tgz).kind, FormatDetect.Kind.GZIP);
        File out3 = new File(dir, "out3");
        ArchiveOpener.open(tgz, out3);
        eq("tgz 解包文件数", countRec(out3), 3);
        eq("tgz 子目录文件内容", read(new File(out3, "docs/sub/a.txt")), "aaa");

        // 4. .gz 单文件
        File gz1 = new File(dir, "log.txt.gz");
        gzip(new File(dir, "__unused"), gz1, "2026-12-03 log line\n".getBytes(StandardCharsets.UTF_8));
        File out4 = new File(dir, "out4");
        ArchiveOpener.open(gz1, out4);
        eq("gz 解出单文件", read(new File(out4, "log.txt")), "2026-12-03 log line\n");

        // 5. tar 直开
        File out5 = new File(dir, "out5");
        ArchiveOpener.open(tar, out5);
        eq("tar 解包文件数", countRec(out5), 3);

        // 6. 7z / rar -> 友好报错
        File z7 = new File(dir, "fake.7z");
        FileOutputStream fo = new FileOutputStream(z7);
        fo.write(new byte[]{0x37, 0x7A, (byte) 0xBC, (byte) 0xAF, 0x27, 0x1C, 0, 0});
        fo.close();
        eq("7z 识别", FormatDetect.detect(z7).kind, FormatDetect.Kind.SEVENZ);
        try {
            ArchiveOpener.open(z7, new File(dir, "out6"));
            fail("7z 应当报错");
        } catch (java.io.IOException e) {
            pass("7z 友好报错: " + first(e.getMessage()));
        }
        File rar = new File(dir, "fake.rar");
        fo = new FileOutputStream(rar);
        fo.write(new byte[]{0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0, 0});
        fo.close();
        try {
            ArchiveOpener.open(rar, new File(dir, "out7"));
            fail("rar 应当报错");
        } catch (java.io.IOException e) {
            pass("rar 友好报错: " + first(e.getMessage()));
        }

        // 7. docx 伪 zip 容器不拆包（作为普通文件）
        File docx = new File(dir, "fake.docx");
        copy(zip, docx);
        eq("docx 容器 -> PLAIN", FormatDetect.detect(docx).kind, FormatDetect.Kind.PLAIN);
        Project p = Project.open(docx, null);
        eq("docx 打开为单文件", p.singleFile, true);

        // 8. 进度与取消
        final List<String> notes = new ArrayList<String>();
        final java.util.concurrent.atomic.AtomicBoolean cancel = new java.util.concurrent.atomic.AtomicBoolean(false);
        File out8 = new File(dir, "out8");
        ArchiveOpener.open(zip, out8, new Project.Progress() {
            public boolean on(String note, int done, int total) {
                notes.add(note);
                return !cancel.get();
            }
        }, cancel);
        eq("zip 进度回调有产出", notes.size() > 0, true);
        final java.util.concurrent.atomic.AtomicBoolean cancel2 = new java.util.concurrent.atomic.AtomicBoolean(true);
        try {
            ArchiveOpener.open(zip, new File(dir, "out9"), null, cancel2);
            fail("取消应当中止");
        } catch (java.io.IOException e) {
            pass("取消中止: " + first(e.getMessage()));
        }

        // 9. 大文件并行正确性：多次解包结果一致
        File outA = new File(dir, "parA"), outB = new File(dir, "parB");
        ArchiveOpener.open(zip, outA);
        ArchiveOpener.open(zip, outB);
        eq("并行解包可复现", countRec(outA) == 300 && countRec(outB) == 300, true);

        System.out.println("RESULT pass=" + pass + " fail=" + fail);
        System.exit(fail == 0 ? 0 : 1);
    }

    static void eq(String name, Object a, Object b) {
        boolean ok = a == null ? b == null : a.equals(b);
        System.out.println((ok ? "PASS " : "FAIL ") + name + (ok ? "" : "  got=" + a + " want=" + b));
        if (ok) pass++;
        else fail++;
    }

    static void pass(String s) {
        System.out.println("PASS " + s);
        pass++;
    }

    static void fail(String s) {
        System.out.println("FAIL " + s);
        fail++;
    }

    static String first(String s) {
        int i = s == null ? -1 : s.indexOf('\n');
        return i < 0 ? s : s.substring(0, i);
    }

    static int countRec(File d) {
        int n = 0;
        File[] fs = d.listFiles();
        if (fs == null) return 0;
        for (File f : fs) n += f.isDirectory() ? countRec(f) : 1;
        return n;
    }

    static void copy(File s, File d) throws Exception {
        FileInputStream in = new FileInputStream(s);
        FileOutputStream out = new FileOutputStream(d);
        byte[] b = new byte[65536];
        int n;
        while ((n = in.read(b)) > 0) out.write(b, 0, n);
        in.close();
        out.close();
    }

    static String read(File f) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        FileInputStream in = new FileInputStream(f);
        byte[] b = new byte[4096];
        int n;
        while ((n = in.read(b)) > 0) bo.write(b, 0, n);
        in.close();
        return new String(bo.toByteArray(), StandardCharsets.UTF_8);
    }

    static void gzip(File ignore, File out) throws Exception {
        gzip(ignore, out, null);
    }

    static void gzip(File src, File out, byte[] raw) throws Exception {
        GZIPOutputStream go = new GZIPOutputStream(new FileOutputStream(out));
        if (raw != null) {
            go.write(raw);
        } else {
            FileInputStream in = new FileInputStream(src);
            byte[] b = new byte[65536];
            int n;
            while ((n = in.read(b)) > 0) go.write(b, 0, n);
            in.close();
        }
        go.close();
    }

    /** 写简单 tar：name/content 的普通文件 + 自动目录条目 */
    static void writeTar(File f, String[][] files) throws Exception {
        OutputStream o = new FileOutputStream(f);
        List<String> dirs = new ArrayList<String>();
        for (String[] e : files) {
            int i = e[0].lastIndexOf('/');
            if (i > 0) dirs.add(e[0].substring(0, i));
        }
        for (String d : dirs) tarEntry(o, d + "/", null, (byte) '5');
        for (String[] e : files) tarEntry(o, e[0], e[1].getBytes(StandardCharsets.UTF_8), (byte) '0');
        byte[] zero = new byte[1024];
        o.write(zero);
        o.close();
    }

    static void tarEntry(OutputStream o, String name, byte[] data, byte type) throws Exception {
        byte[] h = new byte[512];
        byte[] nb = name.getBytes(StandardCharsets.UTF_8);
        System.arraycopy(nb, 0, h, 0, Math.min(nb.length, 100));
        System.arraycopy("0000644\0".getBytes(), 0, h, 100, 8);
        System.arraycopy("0000000\0".getBytes(), 0, h, 108, 8);
        System.arraycopy("0000000\0".getBytes(), 0, h, 116, 8);
        long size = data == null ? 0 : data.length;
        String sz = String.format("%011o\0", size);
        System.arraycopy(sz.getBytes(), 0, h, 124, 12);
        System.arraycopy("00000000000\0".getBytes(), 0, h, 136, 12);
        h[156] = type;
        System.arraycopy("ustar\0".getBytes(), 0, h, 257, 6);
        System.arraycopy("00".getBytes(), 0, h, 263, 2);
        int chk = 0;
        java.util.Arrays.fill(h, 148, 156, (byte) ' '); // 校验和字段按空格参与计算
        for (int i = 0; i < 512; i++) chk += h[i] & 0xFF;
        String cks = String.format("%06o\0 ", chk);
        System.arraycopy(cks.getBytes(), 0, h, 148, 8);
        o.write(h);
        if (data != null) {
            o.write(data);
            int pad = (int) ((512 - (data.length % 512)) % 512);
            o.write(new byte[pad]);
        }
    }
}
