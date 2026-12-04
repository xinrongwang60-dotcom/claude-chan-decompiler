/**
 * IoUtil —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

public final class IoUtil {
    private IoUtil() {
    }

    public static void deleteDir(File d) {
        if (d == null || !d.exists()) return;
        File[] fs = d.listFiles();
        if (fs != null)
            for (File f : fs) {
                if (f.isDirectory()) deleteDir(f);
                else f.delete();
            }
        d.delete();
    }

    public static void copyStream(InputStream in, File dst) throws IOException {
        OutputStream out = new BufferedOutputStream(new FileOutputStream(dst));
        try {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } finally {
            out.close();
        }
    }

    public static void copyFile(File src, File dst) throws IOException {
        File parent = dst.getParentFile();
        if (parent != null) parent.mkdirs();
        InputStream in = new BufferedInputStream(new FileInputStream(src));
        try {
            copyStream(in, dst);
        } finally {
            in.close();
        }
    }

    public static int copyDir(File srcDir, File dstDir) throws IOException {
        int[] count = {0};
        copyDirRec(srcDir, dstDir, count);
        return count[0];
    }

    private static void copyDirRec(File s, File d, int[] count) throws IOException {
        if (!d.isDirectory() && !d.mkdirs()) throw new IOException("无法创建目录 " + d);
        File[] fs = s.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            File t = new File(d, f.getName());
            if (f.isDirectory()) copyDirRec(f, t, count);
            else {
                copyFile(f, t);
                count[0]++;
            }
        }
    }

    /** 导出指定相对前缀下的 .java（prefix 为空表示全部），保持原目录结构 */
    public static int copyJavaFiltered(File srcDir, File dstDir, String prefix) throws IOException {
        int[] count = {0};
        String pre = prefix == null ? "" : prefix.replace('\\', '/');
        if (pre.endsWith("/")) pre = pre.substring(0, pre.length() - 1);
        copyJavaRec(srcDir, dstDir, "", pre, count);
        return count[0];
    }

    private static void copyJavaRec(File src, File dst, String relPrefix, String filter, int[] count) throws IOException {
        File[] fs = src.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            String rel = relPrefix.isEmpty() ? f.getName() : relPrefix + "/" + f.getName();
            if (f.isDirectory()) {
                copyJavaRec(f, new File(dst, f.getName()), rel, filter, count);
                continue;
            }
            if (!f.getName().endsWith(".java")) continue;
            if (!filter.isEmpty() && !rel.startsWith(filter + "/")) continue;
            copyFile(f, new File(dst, f.getName()));
            count[0]++;
        }
    }

    /** 由 路径+大小+修改时间 生成的缓存键 */
    public static String hashOf(File f) {
        String key;
        try {
            key = f.getCanonicalPath() + "|" + f.length() + "|" + f.lastModified();
        } catch (IOException e) {
            key = f.getAbsolutePath() + "|" + f.length() + "|" + f.lastModified();
        }
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] b = md.digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 6; i++) sb.append(String.format("%02x", b[i] & 0xFF));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(key.hashCode());
        }
    }
}
