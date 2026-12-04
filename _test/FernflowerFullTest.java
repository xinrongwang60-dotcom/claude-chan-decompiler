import cn.wxr.decompiler.core.Project;
import cn.wxr.decompiler.engine.Engine;
import cn.wxr.decompiler.engine.EngineLog;
import cn.wxr.decompiler.engine.FernflowerEngine;

import java.io.File;

/** v2.9.3 验收：Fernflower 并行全量反编译 fat jar（JBR 运行时） */
public class FernflowerFullTest {
    public static void main(String[] a) throws Exception {
        File jar = new File("D:\\源代码\\江西移动端\\稳定版本\\_发布\\江西移动端-后端标样过滤-生产环境-20261202\\lims-sampling-provider.jar");
        Engine e = new FernflowerEngine();
        System.out.println("engine available=" + e.available() + " " + e.unavailableReason());
        long t0 = System.currentTimeMillis();
        Project p = Project.open(jar, e);
        System.out.println("open ms=" + (System.currentTimeMillis() - t0) + " classes=" + p.classCount());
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
