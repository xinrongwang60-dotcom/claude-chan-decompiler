/**
 * SingleInstance —— 单实例文件锁与窗口激活请求
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.RandomAccessFile;
import java.io.Writer;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;

/**
 * 单实例控制：文件锁 + 请求目录。
 * 第二个实例不建窗口，把要打开的文件（或激活请求）写进请求目录后退出；
 * 第一个实例轮询请求目录，打开文件并把窗口带到前台。
 */
public final class SingleInstance {

    public interface RequestHandler {
        /** file 为 null 表示只激活窗口 */
        void onRequest(File file);
    }

    private static final String LOCK_NAME = "ClaudeChan.lock";
    private static final String REQ_DIR = "ClaudeChan-requests";

    private static RandomAccessFile lockRaf;
    private static FileLock lock;
    private static File reqDir;
    private static volatile boolean listening;

    private SingleInstance() {
    }

    /** 尝试成为主实例；拿到锁返回 true。锁不可用时按主实例处理，避免打不开 */
    public static synchronized boolean acquire() {
        try {
            File lockFile = new File(System.getProperty("java.io.tmpdir"), LOCK_NAME);
            lockRaf = new RandomAccessFile(lockFile, "rw");
            lock = lockRaf.getChannel().tryLock();
            if (lock == null) {
                lockRaf.close();
                lockRaf = null;
                return false;
            }
            reqDir = new File(System.getProperty("java.io.tmpdir"), REQ_DIR);
            File[] old = reqDir.listFiles();
            if (old != null)
                for (File f : old) f.delete();
            reqDir.mkdirs();
            return true;
        } catch (Exception e) {
            return true;
        }
    }

    public static synchronized void release() {
        try {
            if (lock != null) lock.release();
        } catch (Exception ignored) {
        }
        try {
            if (lockRaf != null) lockRaf.close();
        } catch (Exception ignored) {
        }
        lock = null;
        lockRaf = null;
        listening = false;
    }

    /** 主实例轮询请求目录（守护线程） */
    public static void startListener(final RequestHandler handler) {
        final File dir = reqDir;
        if (dir == null || listening) return;
        listening = true;
        Thread t = new Thread(new Runnable() {
            public void run() {
                while (true) {
                    File[] fs = dir.listFiles();
                    if (fs != null && fs.length > 0) {
                        Arrays.sort(fs, new Comparator<File>() {
                            public int compare(File a, File b) {
                                return a.getName().compareTo(b.getName());
                            }
                        });
                        for (File f : fs) {
                            if (!f.getName().endsWith(".req")) continue;
                            String path = readRequest(f);
                            f.delete();
                            if (handler != null) {
                                File target = path == null || path.isEmpty() ? null : new File(path);
                                handler.onRequest(target);
                            }
                        }
                    }
                    try {
                        Thread.sleep(500);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }
        }, "dcn-single-instance");
        t.setDaemon(true);
        t.start();
    }

    /** 副实例调用：把文件路径（null=仅激活）交给主实例 */
    public static void sendToPrimary(File file) {
        try {
            File dir = new File(System.getProperty("java.io.tmpdir"), REQ_DIR);
            dir.mkdirs();
            String name = String.format("req-%013d-%05d.req",
                    System.currentTimeMillis(), (int) (Math.random() * 100000));
            File req = new File(dir, name);
            Writer w = new OutputStreamWriter(new FileOutputStream(req), StandardCharsets.UTF_8);
            try {
                if (file != null) w.write(file.getAbsolutePath());
            } finally {
                w.close();
            }
        } catch (Exception ignored) {
        }
    }

    private static String readRequest(File f) {
        try {
            byte[] b = new byte[(int) Math.min(f.length(), 4096)];
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            try {
                int n = in.read(b);
                return n <= 0 ? "" : new String(b, 0, n, StandardCharsets.UTF_8).trim();
            } finally {
                in.close();
            }
        } catch (Exception e) {
            return "";
        }
    }
}
