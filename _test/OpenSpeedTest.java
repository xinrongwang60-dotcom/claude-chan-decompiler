package cn.wxr.decompiler.core;

import java.io.File;

/** v2.8.0 归档解包验收：fat jar 开包速度 + 嵌套 jar 保留单文件 */
public class OpenSpeedTest {
    public static void main(String[] a) throws Exception {
        File jar = new File("D:\\源代码\\江西移动端\\稳定版本\\_发布\\江西移动端-后端标样过滤-生产环境-20261202\\lims-sampling-provider.jar");
        if (!jar.isFile()) { System.out.println("MISS " + jar); System.exit(2); }
        File out = new File(System.getProperty("java.io.tmpdir"), "dcn-openspeed");
        IoUtil.deleteDir(out);
        out.mkdirs();
        long t0 = System.currentTimeMillis();
        ArchiveOpener.open(jar, out);
        long ms = System.currentTimeMillis() - t0;
        int[] files = {0};
        java.util.concurrent.atomic.AtomicLong bytes = new java.util.concurrent.atomic.AtomicLong();
        countRec(out, files, bytes);
        System.out.println("extract_ms=" + ms + " files=" + files[0] + " MB=" + (bytes.get() / 1048576));
        int nestedJar = 0, classCnt = 0;
        java.util.List<String> rels = listRels(out);
        for (String r : rels) {
            String lr = r.toLowerCase();
            if (lr.endsWith(".jar")) nestedJar++;
            if (lr.endsWith(".class")) classCnt++;
        }
        System.out.println("nested_jar_files=" + nestedJar + " top_class=" + classCnt + " warnings=" + ArchiveOpener.takeWarnings().size());
        IoUtil.deleteDir(out);
        System.exit(0);
    }

    private static java.util.List<String> listRels(File dir) {
        java.util.List<String> r = new java.util.ArrayList<String>();
        rec(dir, "", r);
        return r;
    }

    private static void rec(File d, String p, java.util.List<String> out) {
        File[] fs = d.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            String rel = p.isEmpty() ? f.getName() : p + "/" + f.getName();
            if (f.isDirectory()) rec(f, rel, out);
            else out.add(rel);
        }
    }

    private static void countRec(File d, int[] n, java.util.concurrent.atomic.AtomicLong bytes) {
        File[] fs = d.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isDirectory()) countRec(f, n, bytes);
            else { n[0]++; bytes.addAndGet(f.length()); }
        }
    }
}
