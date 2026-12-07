/**
 * Recompiler —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * 热修补闭环：把修改过的 .java 用 javac 编译回 .class，重打进原 jar 生成补丁包。
 * 流程：定位 javac → 组 classpath（解包目录 + 嵌套 jar）→ 编译 → 按 javaRel 映射回 jar 条目 → 重写 zip。
 */
public final class Recompiler {
    private Recompiler() {
    }

    public static final class Result {
        /** 成功替换/新增的 jar 条目（rel 路径） */
        public final List<String> replaced = new ArrayList<String>();
        /** javac 错误（已截断行） */
        public final List<String> errors = new ArrayList<String>();
        public final File outJar;
        public long ms;

        Result(File outJar, long ms) {
            this.outJar = outJar;
            this.ms = ms;
        }

        public boolean ok() {
            return errors.isEmpty() && !replaced.isEmpty();
        }
    }

    /** 定位 javac：CLAUDECHAN_JAVAC → 配置里的引擎 java 同目录 → 程序自带 runtime → JAVA_HOME → 常见 JDK 通配 */
    public static File findJavac() {
        String env = System.getenv("CLAUDECHAN_JAVAC");
        if (env != null && new File(env).isFile()) return new File(env);
        File ej = Config.get().engineJava;
        if (ej != null) {
            File c = new File(ej.getParentFile(), "javac.exe");
            if (c.isFile()) return c;
            // JBR/JRE 目录上一级找 jdk/bin/javac
            File up = ej.getParentFile() == null ? null : ej.getParentFile().getParentFile();
            if (up != null) {
                c = new File(up, "bin" + File.separator + "javac.exe");
                if (c.isFile()) return c;
            }
        }
        // wxr 2026-12-04: v3.3.0 MSI 内置 runtime（java.home 即安装目录下的 runtime，带 javac）——
        // 放在引擎 java 之后：绿色版用户配置了引擎 JDK 时不抢优先；MSI 小白机器在此命中自带 javac
        File own = new File(System.getProperty("java.home"), "bin" + File.separator + "javac.exe");
        if (own.isFile()) return own;
        String jh = System.getenv("JAVA_HOME");
        if (jh != null) {
            File c = new File(jh, "bin" + File.separator + "javac.exe");
            if (c.isFile()) return c;
        }
        for (String g : new String[]{
                "D:\\jdk8\\*\\bin\\javac.exe", "D:\\jdk17\\*\\bin\\javac.exe",
                "D:\\wxr-workspace\\IntelliJ IDEA*\\jbr\\bin\\javac.exe",
                "C:\\Program Files\\Java\\*\\bin\\javac.exe"}) {
            File f = Config.globFirst(g);
            if (f != null) return f;
        }
        return null;
    }

    /** javac 大版本（javac -version 输出 "javac 21.0.5" / "javac 1.8.0_512"）；失败返回 -1 */
    static int javacMajor(File javac) {
        try {
            ProcessBuilder pb = new ProcessBuilder(javac.getAbsolutePath(), "-version");
            pb.redirectErrorStream(true);
            Process p = pb.start();
            StringBuilder sb = new StringBuilder();
            java.io.Reader r = new java.io.InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8);
            char[] buf = new char[512];
            int n;
            while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
            r.close();
            p.waitFor(10, java.util.concurrent.TimeUnit.SECONDS);
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("javac (\\d+)(?:\\.(\\d+))?").matcher(sb.toString());
            if (!m.find()) return -1;
            int first = Integer.parseInt(m.group(1));
            if (first == 1 && m.group(2) != null) return Integer.parseInt(m.group(2)); // 1.8 → 8
            return first;
        } catch (Exception e) {
            return -1;
        }
    }

    /** 按目标 Java 8 产出补丁 class：javac 9+ 用 --release 8（带 ct.sym 校验），JDK8 用 -source/-target */
    static void addTarget8Args(List<String> cmd, File javac) {
        int major = javacMajor(javac);
        if (major >= 9) {
            cmd.add("--release");
            cmd.add("8");
        } else if (major == 8) {
            cmd.add("-source");
            cmd.add("1.8");
            cmd.add("-target");
            cmd.add("1.8");
        } // 探测失败不加，尊重 javac 默认
    }

    /** 取 f 相对 base 的路径（统一正斜杠；javac 两种斜杠都认）—— v3.9.0 wxr */
    private static String relativeTo(File base, File f) {
        String b = base.getAbsolutePath().replace('\\', '/');
        String p = f.getAbsolutePath().replace('\\', '/');
        if (!b.endsWith("/")) b = b + "/";
        if (p.startsWith(b)) return p.substring(b.length());
        return p;
    }

    /** 组 classpath：解包目录本身 + 递归收集的嵌套 jar（上限 300 个） */
    static String buildClasspath(Project p) {
        StringBuilder cp = new StringBuilder();
        if (p.unpackedDir.isDirectory()) cp.append(p.unpackedDir.getAbsolutePath());
        List<File> jars = new ArrayList<File>();
        collectJars(p.unpackedDir, jars, 0, 300);
        for (File j : jars) {
            if (cp.length() > 0) cp.append(File.pathSeparator);
            cp.append(j.getAbsolutePath());
        }
        return cp.toString();
    }

    private static void collectJars(File dir, List<File> out, int depth, int cap) {
        if (dir == null || depth > 6 || out.size() >= cap) return;
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (out.size() >= cap) return;
            if (f.isDirectory()) collectJars(f, out, depth + 1, cap);
            else if (f.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".jar")) out.add(f);
        }
    }

    /**
     * 把一组 .java（jar 内 rel 路径，如 BOOT-INF/classes/com/foo/Bar.java）编译并打补丁。
     * 产出 <输入名>_patched.jar（或 outJar）。
     */
    public static Result patchJar(Project p, List<String> javaRels, File outJar, StringBuilder msg) {
        long t0 = System.currentTimeMillis();
        File javac = findJavac();
        if (javac == null) {
            msg.append("未找到 javac。请设环境变量 CLAUDECHAN_JAVAC，或在设置里指定引擎 JDK（需含 javac）。");
            return new Result(outJar, 0);
        }
        if (p.singleFile || p.input.isDirectory()) {
            msg.append("热修补只支持归档输入（jar/war/zip 等），目录输入请直接编译。");
            return new Result(outJar, 0);
        }
        File srcRoot = new File(p.decompiledDir.getParentFile() == null
                ? p.decompiledDir : p.decompiledDir, "patch-src");
        IoUtil.deleteDir(srcRoot);
        if (!srcRoot.mkdirs()) {
            msg.append("无法创建编译目录 ").append(srcRoot);
            return new Result(outJar, 0);
        }
        try {
            // 1. 拷贝待编译 java 到独立目录（保持包路径）
            List<File> toCompile = new ArrayList<File>();
            for (String rel : javaRels) {
                File src = p.javaFile(rel);
                if (!src.isFile()) {
                    msg.append("找不到反编译源码: ").append(rel).append('\n');
                    continue;
                }
                File dst = new File(srcRoot, rel);
                File parent = dst.getParentFile();
                if (parent != null) parent.mkdirs();
                IoUtil.copyFile(src, dst);
                toCompile.add(dst);
            }
            if (toCompile.isEmpty()) {
                msg.append("没有可编译的源码。");
                return new Result(outJar, 0);
            }

            // 2. javac 编译
            String cp = buildClasspath(p);
            File classesDir = new File(srcRoot, "classes");
            if (!classesDir.mkdirs()) {
                msg.append("无法创建 classes 目录");
                return new Result(outJar, 0);
            }
            List<String> cmd = new ArrayList<String>();
            cmd.add(javac.getAbsolutePath());
            cmd.add("-encoding");
            cmd.add("UTF-8");
            cmd.add("-nowarn");
            cmd.add("-g");
            // wxr 2026-12-04: 补丁 class 统一瞄准 Java 8（MSI 自带 JDK21 javac 也能编出兼容字节码）
            addTarget8Args(cmd, javac);
            if (cp.length() > 0) {
                cmd.add("-cp");
                cmd.add(cp);
            }
            cmd.add("-d");
            cmd.add(classesDir.getAbsolutePath());
            // 源码文件走 argfile，避免命令行长度限制
            File argfile = new File(srcRoot, "sources.txt");
            // v3.9.0 wxr：argfile 写「相对 srcRoot 的路径」+ 子进程字符集。
            // 旧写法是绝对路径 + Charset.defaultCharset()：本进程被 -Dfile.encoding=UTF-8
            // 启动时写成 UTF-8，而 javac 子进程按 GBK 解析 → 含中文的工程路径（如
            // D:\源代码\...）一律「找不到文件」，热修补直接失败。改相对路径后内容纯 ASCII。
            Writer w = new OutputStreamWriter(new FileOutputStream(argfile),
                    IoUtil.childProcessCharset());
            try {
                for (File f : toCompile) {
                    String rel = relativeTo(srcRoot, f);
                    w.write("\"" + rel + "\"" + System.lineSeparator());
                }
            } finally {
                w.close();
            }
            cmd.add("@" + argfile.getAbsolutePath());
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.redirectErrorStream(true);
            pb.directory(srcRoot);
            Process proc = pb.start();
            StringBuilder errOut = new StringBuilder();
            // v3.9.0 wxr：按子进程真实字符集读，否则中文错误行乱码、一行都匹配不到
            java.io.Reader r = new java.io.InputStreamReader(proc.getInputStream(),
                    IoUtil.childProcessCharset());
            try {
                char[] buf = new char[1024];
                int n;
                while ((n = r.read(buf)) > 0) errOut.append(buf, 0, n);
            } finally {
                r.close();
            }
            proc.waitFor();
            Result res = new Result(outJar, 0);
            if (proc.exitValue() != 0) {
                for (String line : errOut.toString().split("\r?\n")) {
                    if (line.contains("error") || line.contains("错误") || line.contains("警告"))
                        res.errors.add(line.length() > 200 ? line.substring(0, 200) + "…" : line);
                }
                if (res.errors.isEmpty() && errOut.length() > 0)
                    res.errors.add(errOut.substring(0, Math.min(errOut.length(), 800)));
                return res;
            }

            // 3. 收集产物 .class，映射回 jar 条目路径（按 javaRel 同目录替换/新增）
            Map<String, byte[]> replace = new LinkedHashMap<String, byte[]>();
            for (String rel : javaRels) {
                // ".java" 5 个字符 → ".class"
                String clsRel = rel.substring(0, rel.length() - 5) + ".class"; // .java -> .class
                File expected = new File(classesDir, clsRel);
                if (expected.isFile()) {
                    replace.put(clsRel, java.nio.file.Files.readAllBytes(expected.toPath()));
                }
                // 内部类：classesDir 里同目录 Bar$*.class
                File dir = expected.getParentFile();
                String simple = clsRel.substring(clsRel.lastIndexOf('/') + 1);
                String base = simple.substring(0, simple.length() - 6);
                File[] fs = dir.listFiles();
                if (fs != null) {
                    for (File f : fs) {
                        String n = f.getName();
                        if (n.startsWith(base + "$") && n.endsWith(".class")) {
                            String innerRel = clsRel.substring(0, clsRel.lastIndexOf('/') + 1) + n;
                            if (!replace.containsKey(innerRel))
                                replace.put(innerRel, java.nio.file.Files.readAllBytes(f.toPath()));
                        }
                    }
                }
            }
            if (replace.isEmpty()) {
                msg.append("javac 未产出任何 .class（exit=").append(proc.exitValue()).append("）。\n");
                msg.append("[argfile] ").append(argfile.getAbsolutePath()).append('\n');
                List<File> produced = new ArrayList<File>();
                listClasses(classesDir, produced, 0);
                msg.append("[classes 目录] ").append(produced.size()).append(" 个文件\n");
                String out2 = errOut.toString();
                if (out2.length() > 1200) out2 = out2.substring(0, 1200) + "…";
                msg.append("[javac 输出]\n").append(out2);
                return res;
            }

            // 4. 重写 jar：原条目照抄，命中替换；新增条目追加
            if (outJar.getAbsoluteFile().equals(p.input.getAbsoluteFile())) {
                String noExt = p.input.getName().replaceAll("\\.[^.]+$", "");
                outJar = new File(p.input.getParentFile(), noExt + "_patched.jar");
                res = new Result(outJar, res.ms);
            }
            repackage(p.input, replace, outJar);
            res.replaced.addAll(replace.keySet());
            res.ms = System.currentTimeMillis() - t0;
            return res;
        } catch (Exception e) {
            msg.append("热修补失败: ").append(e.getMessage());
            return new Result(outJar, System.currentTimeMillis() - t0);
        } finally {
            IoUtil.deleteDir(srcRoot);
        }
    }

    private static void listClasses(File dir, List<File> out, int depth) {
        if (dir == null || depth > 8) return;
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isDirectory()) listClasses(f, out, depth + 1);
            else if (out.size() < 100) out.add(f);
        }
    }

    private static void repackage(File input, Map<String, byte[]> replace, File out) throws Exception {
        File parent = out.getParentFile();
        if (parent != null) parent.mkdirs();
        ZipOutputStream zo = new ZipOutputStream(new FileOutputStream(out));
        ZipFile zf = new ZipFile(input);
        try {
            java.util.Set<String> done = new java.util.HashSet<String>();
            Enumeration<? extends ZipEntry> en = zf.entries();
            byte[] buf = new byte[65536];
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                String name = e.getName();
                byte[] data = replace.get(name);
                if (data != null) {
                    done.add(name);
                } else {
                    InputStream in = zf.getInputStream(e);
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    try {
                        int n;
                        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                    } finally {
                        in.close();
                    }
                    data = bo.toByteArray();
                }
                ZipEntry ne = new ZipEntry(name);
                zo.putNextEntry(ne);
                zo.write(data);
                zo.closeEntry();
            }
            for (Map.Entry<String, byte[]> en2 : replace.entrySet()) {
                if (done.contains(en2.getKey())) continue;
                zo.putNextEntry(new ZipEntry(en2.getKey()));
                zo.write(en2.getValue());
                zo.closeEntry();
            }
        } finally {
            zf.close();
            zo.close();
        }
    }
}
