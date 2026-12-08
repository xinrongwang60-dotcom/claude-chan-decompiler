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
 * v3.12.0 版本管理回归：打开即备份原版 / 原版不可变保险库 / 关闭成编辑版本 /
 * 内容指纹识别（改名与改过的文件）/ 版本文本预览 / 组定位安全。
 */
public class VersionHistory312Test {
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

    private static String text(File f) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    public static void main(String[] a) throws Exception {
        File work = new File(System.getProperty("java.io.tmpdir"), "ver312-" + System.nanoTime());
        Config.get().workRoot = work;
        Config.get().historyEnabled = true;
        Config.get().historyKeep = 5;
        Config.get().historyExpireDays = 0;
        Config.get().historyThrottleSec = 0;

        File src = new File(work, "notes.txt");
        write(src, "original content v1");

        // 1) 打开即备份原版（同步）
        File groupDir = HistoryStore.ensureOrigin(src);
        check("ensureOrigin 返回组目录", groupDir != null && groupDir.isDirectory());
        List<Version> vs = HistoryStore.versions(groupDir);
        check("打开后有 1 个原版", vs.size() == 1 && "origin".equals(vs.get(0).type));
        check("原版标记 immutable", vs.get(0).immutable);
        check("原版内容正确", "original content v1".equals(
                text(new File(groupDir, vs.get(0).file))));

        // 2) 原版封存到不可变保险库，清空历史后仍在
        File vault = HistoryStore.originVault();
        check("不可变保险库已建立", vault.isDirectory() && vault.listFiles() != null
                && vault.listFiles().length >= 1);
        Group g = HistoryStore.groups().get(0);
        HistoryStore.wipeGroup(g.dir);
        check("清空组后版本消失", HistoryStore.versions(g.dir).isEmpty());
        check("清空后原版仍在保险库", vault.listFiles() != null && vault.listFiles().length >= 1);

        // 3) 关闭落成编辑版本（含未保存内容）
        write(src, "edited content v2 unsaved");
        String ts = HistoryStore.commitSession(src, "edited content v2 unsaved", "关闭时自动留版");
        check("commitSession 生成版本", ts != null && !ts.isEmpty());
        Group g2 = HistoryStore.identify(src);
        check("identify 找到版本组", g2 != null);
        boolean hasSession = false;
        for (Version v : g2.versions) if ("session".equals(v.type)) hasSession = true;
        check("编辑版本类型 session", hasSession);

        // 4) 同内容重复提交去重
        String ts2 = HistoryStore.commitSession(src, "edited content v2 unsaved", "again");
        check("同内容提交去重", ts2 == null);

        // 5) 内容指纹识别：仅改名的文件
        File renamed = new File(work, "renamed-copy.txt");
        write(renamed, "edited content v2 unsaved");
        Group byContent = HistoryStore.identify(renamed);
        check("改名的同内容文件识别到历史", byContent != null && byContent.dir.equals(g2.dir));

        // 6) 内容指纹识别：改过的文件（同名 + 大小接近）
        File edited = new File(work, "notes.txt"); // 同名；ensureOrigin 组已清空再提交
        write(edited, "edited content v2 modified a bit");
        Group byName = HistoryStore.identify(edited);
        check("改过的同名文件识别到历史", byName != null);

        // 7) 组定位安全：路径穿越被拒
        check("组名路径穿越被拒", HistoryStore.groupByName("../evil") == null);
        check("版本文件路径穿越被拒",
                HistoryStore.versionText(g2.dir, "../secret", 100) == null);

        // 8) 版本文本预览
        String preview = HistoryStore.versionText(g2.dir, g2.versions.get(g2.versions.size() - 1).file, 1024);
        check("版本文本可预览", preview != null && preview.contains("edited content v2"));

        System.out.println("\nVersionHistory312Test: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
