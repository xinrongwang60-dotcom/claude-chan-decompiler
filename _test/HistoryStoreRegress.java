import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.core.HistoryStore;
import cn.wxr.decompiler.core.HistoryStore.Group;
import cn.wxr.decompiler.core.HistoryStore.Version;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * v2.9.5 HistoryStore 自测：原版备份 / 保存前版本 / 同内容去重 / 滚动窗口 /
 * 全局预算 / 时间过期 / 还原（含还原前备份）。作者 wxr，日期 2026-12-03。
 */
public class HistoryStoreRegress {
    private static int pass, fail;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) pass++;
        else fail++;
    }

    private static void write(File f, String content) throws Exception {
        File p = f.getParentFile();
        if (p != null && !p.isDirectory()) p.mkdirs();
        Writer w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8);
        try { w.write(content); } finally { w.close(); }
    }

    public static void main(String[] a) throws Exception {
        File work = new File(System.getProperty("java.io.tmpdir"), "history-test-" + System.nanoTime());
        Config.get().workRoot = work;
        Config.get().historyKeep = 3;
        Config.get().historyEnabled = true;

        File src = new File(work, "src/app.jar");
        write(src, "version-1");

        // 1) 打开 → 原版备份
        HistoryStore.onOpen(src);
        Thread.sleep(300); // 等后台建组线程
        List<Group> gs = HistoryStore.groups();
        check("打开后生成 1 个文件组", gs.size() == 1);
        Group g = gs.get(0);
        check("组记录源路径", src.getAbsolutePath().equals(g.source));
        check("原版已备份", g.versions.size() == 1 && "origin".equals(g.versions.get(0).type));

        // 2) 两次保存（内容不同）→ 2 个 save 版本
        write(src, "version-2");
        HistoryStore.beforeWrite(src);
        write(src, "version-3");
        HistoryStore.beforeWrite(src);
        g = HistoryStore.groups().get(0);
        check("保存后共 3 版（origin+2 save）", g.versions.size() == 3);

        // 3) 同内容再保存 → 去重不新增
        File before = HistoryStore.beforeWrite(src);
        check("同内容保存去重", before == null);
        g = HistoryStore.groups().get(0);
        check("去重后仍 3 版", g.versions.size() == 3);

        // 4) 滚动窗口 keep=3（save 类型最多 3）
        for (int i = 4; i <= 8; i++) {
            write(src, "version-" + i);
            HistoryStore.beforeWrite(src);
        }
        g = HistoryStore.groups().get(0);
        int saves = 0;
        for (Version v : g.versions) if ("save".equals(v.type)) saves++;
        check("滚动窗口保留 3 个 save 版本", saves == 3);
        check("原版仍保留", "origin".equals(g.versions.get(0).type));

        // 5) 还原最早一版 → 内容回退，且当前态先被备份（restore）
        // 先改一次内容（模拟还原前文件已被改过），避免与最后一版同内容被去重
        write(src, "modified-after-save");
        Version earliestSave = null;
        for (Version v : g.versions) if ("save".equals(v.type) && earliestSave == null) earliestSave = v;
        HistoryStore.restore(g.dir, earliestSave);
        check("还原后内容回退", new String(java.nio.file.Files.readAllBytes(src.toPath()),
                StandardCharsets.UTF_8).equals("version-6"));
        g = HistoryStore.groups().get(0);
        boolean hasRestore = false;
        for (Version v : g.versions) if ("restore".equals(v.type)) hasRestore = true;
        check("还原前自动备份当前态", hasRestore);

        // 6) record 记录（补丁产物说明）
        HistoryStore.record(src, "record", "热修补 → app_patched.jar");
        Thread.sleep(300);
        g = HistoryStore.groups().get(0);
        boolean hasRecord = false;
        for (Version v : g.versions) if ("record".equals(v.type)) hasRecord = true;
        check("record 条目已写入", hasRecord);

        // 7) 时间过期：把组目录改成 40 天前，expire=30 → 整组清
        Config.get().historyExpireDays = 30;
        long old = System.currentTimeMillis() - 40L * 24 * 3600 * 1000;
        g.dir.setLastModified(old);
        HistoryStore.cleanupAsync();
        Thread.sleep(600);
        check("40 天未动的组已过期清理", HistoryStore.groups().isEmpty());

        // 8) 预算淘汰：budgetBytes() 有 Math.max(10, 配置) 的下限保护，
        //    测试按真实生效预算 10MB 设计：两组各约 6MB，总量约 12MB 超预算 → 最旧的组被整组淘汰
        Config.get().historyBudgetMB = 10;
        Config.get().historyExpireDays = 30;
        File g1 = new File(work, "src/a1.jar");
        File g2 = new File(work, "src/a2.jar");
        StringBuilder big = new StringBuilder();
        for (int i = 0; i < 150000; i++) big.append("0123456789012345678901234567890123456789"); // 约 6MB
        write(g1, big.toString());
        HistoryStore.onOpen(g1);
        Thread.sleep(200);
        write(g2, big.toString());
        HistoryStore.onOpen(g2);
        // a1 组最后修改时间更早
        File d1 = new File(HistoryStore.root(), "a1.jar_" + groupHashSuffix(g1));
        File d2 = new File(HistoryStore.root(), "a2.jar_" + groupHashSuffix(g2));
        Thread.sleep(100);
        d2.setLastModified(System.currentTimeMillis());
        HistoryStore.cleanupAsync();
        Thread.sleep(600);
        List<Group> left = HistoryStore.groups();
        boolean g1Gone = true, g2Alive = false;
        for (Group gg : left) {
            if (gg.dir.getName().equals(d1.getName())) g1Gone = false;
            if (gg.dir.getName().equals(d2.getName())) g2Alive = true;
        }
        check("超预算后最旧组被淘汰", g1Gone);
        check("较新组保留", g2Alive);

        // 清理测试现场
        deleteTree(work);
        System.out.println("RESULT pass=" + pass + " fail=" + fail);
        System.exit(fail == 0 ? 0 : 2);
    }

    private static String groupHashSuffix(File src) throws Exception {
        // 与 HistoryStore.groupFor 相同的 hash 规则：路径 CRC32 前 8 位
        java.util.zip.CRC32 c = new java.util.zip.CRC32();
        c.update(src.getAbsolutePath().getBytes(StandardCharsets.UTF_8));
        return String.format("%08x", c.getValue());
    }

    private static long dirSize(File d) {
        long t = 0;
        File[] fs = d.listFiles();
        if (fs != null) for (File f : fs) t += f.isFile() ? f.length() : dirSize(f);
        return t;
    }

    private static void deleteTree(File d) {
        File[] fs = d.listFiles();
        if (fs != null) for (File f : fs) {
            if (f.isDirectory()) deleteTree(f);
            else f.delete();
        }
        d.delete();
    }
}
