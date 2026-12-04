package cn.wxr.decompiler.core;

import cn.wxr.decompiler.engine.EngineLog;
import cn.wxr.decompiler.engine.Engine;

import java.io.File;

/** v2.8.0 验收：fat jar 作为工程打开 + 单类反编译 + 全量反编译（仅业务 class） */
public class FatJarFlowTest {
    public static void main(String[] a) throws Exception {
        File jar = new File("D:\\源代码\\江西移动端\\稳定版本\\_发布\\江西移动端-后端标样过滤-生产环境-20261202\\lims-sampling-provider.jar");
        if (!jar.isFile()) { System.out.println("MISS " + jar); System.exit(2); }
        long t0 = System.currentTimeMillis();
        Project p = Project.open(jar, null); // 引擎单独装
        long openMs = System.currentTimeMillis() - t0;
        System.out.println("open_ms=" + openMs + " class=" + p.classCount() + " files=" + p.relFiles().size());

        // 引擎走 CFR（JDK8 可跑）
        java.lang.reflect.Method pick = null;
        Engine cfr = null;
        try {
            cfr = (Engine) Class.forName("cn.wxr.decompiler.engine.CfrEngine").newInstance();
        } catch (Exception e) {
            System.out.println("no cfr: " + e);
        }
        if (cfr != null) {
            p.engine = cfr; // 挂引擎，否则 ensureDecompiled 空指针
            t0 = System.currentTimeMillis();
            StringBuilder msg = new StringBuilder();
            File java = p.ensureDecompiled("BOOT-INF/classes/com/jx/lims/sampling/cache/LRUCache.class", msg);
            long oneMs = System.currentTimeMillis() - t0;
            System.out.println("single_class_ms=" + oneMs + " produced=" + (java != null && java.isFile())
                    + (java == null ? " msg=" + msg : " size=" + java.length()));

            t0 = System.currentTimeMillis();
            p.ensureFullDecompiled(new EngineLog() {
                public void info(String s) { }
            });
            long fullMs = System.currentTimeMillis() - t0;
            int javas = 0;
            java.util.List<File> all = new java.util.ArrayList<File>();
            collect(p.decompiledDir, all);
            for (File f : all) if (f.getName().endsWith(".java")) javas++;
            System.out.println("full_ms=" + fullMs + " javas=" + javas);
        }
        System.exit(0);
    }

    private static void collect(File d, java.util.List<File> out) {
        File[] fs = d.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isDirectory()) collect(f, out);
            else out.add(f);
        }
    }
}
