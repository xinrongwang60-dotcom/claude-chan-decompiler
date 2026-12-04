/**
 * JadxEngine —— jadx 反编译引擎封装
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.engine;

import cn.wxr.decompiler.core.ClassInfo;
import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.core.EngineOptions;
import cn.wxr.decompiler.core.IoUtil;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * jadx 1.5.x 第三引擎 · v2.9.3 起线程数自适应
 * 功能：把 class 目录/组打包成临时 jar，交给 jadx CLI 反编译；
 *       --threads-count 按本机 CPU 核数自动给足（4~16），大包反编译提速。
 * 作者：wxr
 * 日期：2026-12-03
 */
public class JadxEngine implements Engine {
    private volatile Process process;

    public String name() {
        String v = versionOf();
        return "jadx" + (v.isEmpty() ? "" : " " + v) + "（现代引擎）";
    }

    private static String versionOf() {
        File j = Config.get().jadxJar;
        if (j == null) return "";
        String n = j.getName();
        int i = n.indexOf("jadx-");
        int k = n.indexOf("-all", i);
        if (i >= 0 && k > i) return n.substring(i + 5, k);
        return "";
    }

    private String reason() {
        Config c = Config.get();
        if (c.jadxJar == null || !c.jadxJar.isFile())
            return "未找到 jadx 内核（可在【引擎-引擎设置】指定 jadx-*-all.jar，或解压到 D:\\wxr-tools\\jadx）";
        if (c.engineJava == null || !c.engineJava.isFile())
            return "未找到引擎运行所需的 Java，请在【引擎-引擎设置】中指定";
        int major = c.engineJavaMajor();
        if (major >= 0 && major < 11)
            return "jadx 需要 Java 11+ 运行时，当前 Java 为 " + major;
        return null;
    }

    public boolean available() {
        return reason() == null;
    }

    public String unavailableReason() {
        String r = reason();
        return r == null ? "" : r;
    }

    public void decompileDir(File inDir, File outDir, EngineLog log) throws Exception {
        List<File> classes = new ArrayList<File>();
        collect(inDir, classes);
        if (classes.isEmpty()) return;
        File jar = pack(classes, null);
        try {
            runJadx(jar, outDir, log);
        } finally {
            jar.delete();
        }
    }

    public List<File> decompileFiles(List<File> classFiles, File outDir, EngineLog log) throws Exception {
        if (classFiles == null || classFiles.isEmpty()) return new ArrayList<File>();
        File jar = pack(classFiles, null);
        try {
            runJadx(jar, outDir, log);
        } finally {
            jar.delete();
        }
        return FernflowerEngine.listJava(outDir);
    }

    private static void collect(File dir, List<File> out) {
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isDirectory()) collect(f, out);
            else if (f.getName().endsWith(".class") && !f.getName().endsWith("module-info.class"))
                out.add(f);
        }
    }

    /** 把 class 文件按内部名打包成临时 jar（jadx 输入为 jar） */
    private static File pack(List<File> classes, File baseDir) throws IOException {
        File jar = File.createTempFile("dcn-jadx-", ".jar");
        ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(jar));
        Set<String> seen = new HashSet<String>();
        byte[] buf = new byte[65536];
        try {
            for (File f : classes) {
                String internal = null;
                ClassInfo ci = ClassInfo.parse(f);
                if (ci != null) internal = ci.internalName;
                if (internal == null && baseDir != null) {
                    String rel = f.getAbsolutePath().substring(baseDir.getAbsolutePath().length() + 1)
                            .replace('\\', '/');
                    if (rel.endsWith(".class")) internal = rel.substring(0, rel.length() - 6);
                }
                if (internal == null || internal.isEmpty() || !seen.add(internal)) continue;
                zos.putNextEntry(new ZipEntry(internal + ".class"));
                FileInputStream in = new FileInputStream(f);
                try {
                    int n;
                    while ((n = in.read(buf)) > 0) zos.write(buf, 0, n);
                } finally {
                    in.close();
                }
                zos.closeEntry();
            }
        } finally {
            zos.close();
        }
        return jar;
    }

    private void runJadx(File inputJar, File outDir, EngineLog log) throws Exception {
        if (!outDir.isDirectory() && !outDir.mkdirs())
            throw new IOException("无法创建输出目录: " + outDir);
        Config c = Config.get();
        File tmpOut = new File(System.getProperty("java.io.tmpdir"),
                "dcn-jadx-out-" + Long.toHexString(System.nanoTime()));
        try {
            List<String> cmd = new ArrayList<String>();
            cmd.add(c.engineJava.getAbsolutePath());
            cmd.add("-Dfile.encoding=UTF-8");
            cmd.add("-cp");
            cmd.add(c.jadxJar.getAbsolutePath());
            cmd.add("jadx.cli.JadxCLI");
            cmd.add("-d");
            cmd.add(tmpOut.getAbsolutePath());
            cmd.add("--no-res");
            cmd.add("--threads-count");
            // 按核数给足线程，大包反编译明显提速；上限 16 防止小核机器抖动
            cmd.add(String.valueOf(EngineOptions.jadxThreads(c))); // v3.5.0 线程数可调
            cmd.add(inputJar.getAbsolutePath());
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.redirectErrorStream(true);
            process = pb.start();
            StringBuilder tail = new StringBuilder();
            BufferedReader r = new BufferedReader(new InputStreamReader(
                    process.getInputStream(), StandardCharsets.UTF_8));
            try {
                String line;
                while ((line = r.readLine()) != null) {
                    if (line.contains("ERROR") || line.contains("Exception")
                            || line.startsWith("WARN")) {
                        if (log != null) log.info(line);
                        tail.append(line).append('\n');
                    }
                }
            } finally {
                r.close();
            }
            int code = process.waitFor();
            process = null;
            File sources = new File(tmpOut, "sources");
            if (!sources.isDirectory()) {
                String t = tail.toString();
                if (t.length() > 800) t = t.substring(t.length() - 800);
                throw new Exception("jadx 未产出源码（退出码 " + code + "）\n" + t);
            }
            int n = IoUtil.copyDir(sources, outDir);
            if (log != null) log.info("jadx 产出 " + n + " 个文件");
        } finally {
            IoUtil.deleteDir(tmpOut);
        }
    }

    public void destroy() {
        Process p = process;
        if (p != null) p.destroy();
    }
}
