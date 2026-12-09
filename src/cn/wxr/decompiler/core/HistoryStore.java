/**
 * HistoryStore —— 文件历史备份与滚动清理
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.zip.CRC32;

/**
 * 文件历史备份库（v2.9.5 新增）
 * 功能：按源文件分组的磁盘级版本历史——首次打开留「原版」，每次保存/写回前留
 *       「保存前」版本，打补丁/还原时留记录；防膨胀三层限额（每文件滚动窗口 /
 *       全局总预算 / 时间过期），启动与每次备份后自动在后台清理。
 * 目录：<workRoot>/history/<文件名>_<路径hash8>/，组内 manifest.txt 记录元数据。
 * 与 EditTool（项目内反编译源码操作快照）互补：本类管"源文件整体版本"，
 * EditTool 管"项目内文本替换的操作级 diff"。
 * 作者：wxr
 * 日期：2026-12-03
 */
public final class HistoryStore {
    private HistoryStore() {}

    /** 版本条目：type=origin/save/restore/record，file 为组内文件名（record 类型为 "-"） */
    public static final class Version {
        public final String type, ts, file, note;
        public final long size;
        /** v3.12.0：原版不可变标记——origin 类型恒为 true，任何清理/覆盖都不能删它 */
        public final boolean immutable;

        Version(String type, String ts, long size, String file, String note) {
            this(type, ts, size, file, note, "origin".equals(type));
        }

        Version(String type, String ts, long size, String file, String note, boolean immutable) {
            this.type = type;
            this.ts = ts;
            this.size = size;
            this.file = file;
            this.note = note;
            this.immutable = immutable;
        }

        public String display() {
            String label;
            switch (type) {
                case "origin": label = "原版"; break;
                case "save": label = "保存前"; break;
                case "restore": label = "还原前"; break;
                case "record": label = "记录"; break;
                case "autosave": label = "自动保存"; break; // v3.2.0
                case "session": label = "编辑版本"; break; // v3.12.0：打开→修改→关闭算一个版本
                default: label = type;
            }
            String base = ts + "  " + label;
            if ("record".equals(type)) return base + "  " + (note == null ? "" : note);
            return base + "  " + fmtSize(size) + (note == null || note.isEmpty() ? "" : "  " + note);
        }
    }

    /** 文件组：一个源文件的全部历史 */
    public static final class Group {
        public final File dir;
        public final String source;
        public final List<Version> versions;

        Group(File dir, String source, List<Version> versions) {
            this.dir = dir;
            this.source = source;
            this.versions = versions;
        }

        /** 最近一次活动时间（版本时间戳取 max，无版本用目录修改时间） */
        public String lastTs() {
            String max = "";
            for (Version v : versions) if (v.ts.compareTo(max) > 0) max = v.ts;
            if (max.isEmpty() && !versions.isEmpty()) max = versions.get(versions.size() - 1).ts;
            return max;
        }
    }

    // ---------- 配置便捷读取 ----------

    private static boolean enabled() {
        return Config.get().historyEnabled;
    }

    private static int keep() {
        return Math.max(1, Config.get().historyKeep);
    }

    private static long budgetBytes() {
        return Math.max(10, Config.get().historyBudgetMB) * 1024L * 1024L;
    }

    private static long expireMs() {
        int d = Config.get().historyExpireDays;
        return d <= 0 ? 0 : d * 24L * 3600L * 1000L; // v3.2.0: 0 = 永不过期
    }

    /** 历史根目录：<workRoot>/history */
    public static File root() {
        return new File(Config.get().workRoot, "history");
    }

    // ---------- 备份入口 ----------

    /**
     * 打开/拖入文件时调用：首次见到该文件则备份一份「原版」（永参与滚动清理）。
     * 可能在 EDT 调用，copy 放后台线程；返回组目录（可能尚在写入）。
     */
    public static File onOpen(final File src) {
        if (!enabled() || src == null || !src.isFile()) return null;
        final File group = groupFor(src, true);
        if (group == null) return null;
        Thread t = new Thread(new Runnable() {
            public void run() {
                synchronized (HistoryStore.class) {
                    boolean hasOrigin = false;
                    for (Version v : versions(group))
                        if ("origin".equals(v.type)) hasOrigin = true;
                    if (!hasOrigin) backupLocked(src, "origin", "首次打开", group);
                }
                cleanupAsync();
            }
        }, "history-origin");
        t.setDaemon(true);
        t.start();
        return group;
    }

    /**
     * 保存/写回前调用：把磁盘上的旧内容备份一版（save）。
     * 内容与最近一版相同（CRC 一致）则跳过，避免反复保存撑爆目录。
     * @return 备份文件，未备份返回 null
     */
    public static File beforeWrite(File src) {
        if (!enabled() || src == null || !src.isFile() || src.length() == 0) return null;
        File group = groupFor(src, true);
        if (group == null) return null;
        // v3.2.0 保存节流：同一文件 throttle 秒内连续保存只记最后一次（防"别太离谱频繁"）
        int thr = Config.get().historyThrottleSec;
        if (thr > 0) {
            Long last = lastBackupAt.get(src.getAbsolutePath());
            long nowMs = System.currentTimeMillis();
            if (last != null && nowMs - last.longValue() < thr * 1000L) return null;
            lastBackupAt.put(src.getAbsolutePath(), Long.valueOf(nowMs));
        }
        synchronized (HistoryStore.class) {
            List<Version> vs = versions(group);
            // 组里还没有任何版本：首备即视为原版
            String type = vs.isEmpty() ? "origin" : "save";
            String note = vs.isEmpty() ? "首次备份（打开时未留）" : "保存前";
            return backupLocked(src, type, note, group);
        }
    }

    /**
     * v3.2.0 未保存内容自动快照（退出 / 定时兜底调用）：把编辑器当前内容直接写进该文件的历史组。
     * 类型 autosave，参与滚动窗口清理；内容与最近一版相同（CRC 一致）自动去重。
     * @param src 对应源文件（可为 null 的新建文件则跳过）
     * @param content 编辑器当前全文
     * @return 快照文件，未写入返回 null
     */
    public static File autosave(File src, String content) {
        if (!enabled() || src == null || content == null || content.isEmpty()) return null;
        File group = groupFor(src, true);
        if (group == null) return null;
        synchronized (HistoryStore.class) {
            try {
                String ts = now();
                String ext = extOf(src.getName());
                File out = new File(group, "autosave_" + ts + (ext.isEmpty() ? "" : "." + ext));
                BufferedWriter w = new BufferedWriter(new OutputStreamWriter(
                        new FileOutputStream(out), StandardCharsets.UTF_8));
                try { w.write(content); } finally { w.close(); }
                // CRC 去重：与最近一版相同就删掉刚写的
                List<Version> vs = versions(group);
                long crc = crcOf(out);
                if (!vs.isEmpty()) {
                    File lastFile = new File(group, vs.get(vs.size() - 1).file);
                    if (lastFile.isFile() && crcOf(lastFile) == crc) {
                        out.delete();
                        return null;
                    }
                }
                appendManifest(group, new Version("autosave", ts, out.length(), out.getName(), "自动保存（退出/定时）"));
                rollingTrimLocked(group);
                return out;
            } catch (Exception e) {
                return null;
            }
        }
    }

    /** 只记一条 manifest 记录（不复制内容），如补丁产物位置说明 */
    public static void record(final File src, final String reason, final String note) {
        if (!enabled() || src == null) return;
        final File group = groupFor(src, true);
        if (group == null) return;
        Thread t = new Thread(new Runnable() {
            public void run() {
                synchronized (HistoryStore.class) {
                    appendManifest(group, new Version(reason, now(), -1, "-", note));
                }
            }
        }, "history-record");
        t.setDaemon(true);
        t.start();
    }

    // ---------- v3.12.0 版本管理：打开即备份 / 关闭成版本 / 内容指纹识别 / 原版不可变 ----------

    /** 不可变原版保险库：<workRoot>/history/.origins，任何滚动清理/清空都不碰它 */
    public static File originVault() {
        return new File(root(), ".origins");
    }

    /**
     * 打开文件后立即同步备份「原版」（API 线程调用，不走后台线程，保证返回即可列出版本）。
     * 若组里已有 origin 则不重复；同时把原版写入不可变保险库。
     * @return 组目录；失败返回 null（不打断打开）
     */
    public static File ensureOrigin(File src) {
        if (!enabled() || src == null || !src.isFile()) return null;
        File group = groupFor(src, true);
        if (group == null) return null;
        synchronized (HistoryStore.class) {
            boolean hasOrigin = false;
            for (Version v : versions(group)) if ("origin".equals(v.type)) { hasOrigin = true; break; }
            if (!hasOrigin) backupLocked(src, "origin", "打开时自动备份（原版）", group, false);
        }
        cleanupAsync();
        return group;
    }

    /**
     * v3.12.0：一次「打开→修改→关闭」算一个版本——把编辑器当前内容直接落成一个 session 版本。
     * 未保存内容也能进历史，避免关闭丢改动。CRC 与最近一版相同则跳过。
     * @param content 编辑器当前全文
     * @return 版本 ts；未写入返回 null
     */
    public static String commitSession(File src, String content, String note) {
        if (!enabled() || src == null || content == null || content.isEmpty()) return null;
        File group = groupFor(src, true);
        if (group == null) return null;
        synchronized (HistoryStore.class) {
            try {
                String ts = now();
                String ext = extOf(src.getName());
                File out = new File(group, "session_" + ts + (ext.isEmpty() ? "" : "." + ext));
                BufferedWriter w = new BufferedWriter(new OutputStreamWriter(
                        new FileOutputStream(out), StandardCharsets.UTF_8));
                try { w.write(content); } finally { w.close(); }
                long crc = crcOf(out);
                List<Version> vs = versions(group);
                if (!vs.isEmpty()) {
                    File last = new File(group, vs.get(vs.size() - 1).file);
                    if (last.isFile() && crcOf(last) == crc) { out.delete(); return null; }
                }
                appendManifest(group, new Version("session", ts, out.length(), out.getName(),
                        note == null ? "关闭时自动留版" : note));
                rollingTrimLocked(group);
                return ts;
            } catch (Exception e) {
                return null;
            }
        }
    }

    /**
     * v3.12.0：内容指纹识别。拖入/打开一个文件时，即使路径变了、是历史某个版本、
     * 或在此基础上改过，也尽量认出它属于哪个版本组。
     * 识别顺序：路径 hash → 内容 CRC 精确匹配 → 同文件名近似（大小最接近）。
     * @return 匹配到的组；认不出返回 null
     */
    public static Group identify(File src) {
        if (src == null || !src.isFile()) return null;
        // 1) 路径命中
        File byPath = groupFor(src, false);
        if (byPath != null && !versions(byPath).isEmpty()) {
            return new Group(byPath, readSource(byPath), versions(byPath));
        }
        long crc;
        try { crc = crcOf(src); } catch (Exception e) { return null; }
        // 2) 内容 CRC 命中（历史版本 / 仅改名的文件）
        List<Group> all = groups();
        for (Group g : all) {
            for (Version v : g.versions) {
                if ("-".equals(v.file)) continue;
                File vf = new File(g.dir, v.file);
                if (!vf.isFile()) continue;
                try {
                    if (crcOf(vf) == crc) return g;
                } catch (Exception ex) {
                    // v3.17.2：读不出 CRC 只影响这一条候选，不能中断整个查找；
                    // 但要留痕——否则用户看到"历史版本找不到"时完全无从排查。
                    Log.debug("history", "跳过无法计算 CRC 的版本: " + vf + " (" + ex + ")");
                }
            }
        }
        // 3) 同文件名 + 大小最接近（原文件被改过后拖进来）
        String name = src.getName();
        Group best = null;
        long bestDiff = Long.MAX_VALUE;
        for (Group g : all) {
            String srcName = g.source == null ? g.dir.getName() : new File(g.source).getName();
            if (!srcName.equals(name)) continue;
            for (Version v : g.versions) {
                if ("-".equals(v.file)) continue;
                long diff = Math.abs(v.size - src.length());
                if (diff < bestDiff) { bestDiff = diff; best = g; }
            }
        }
        return best;
    }

    /** 读取组内某版本的可读文本（截断到 1MB），供版本内容预览。 */
    public static String versionText(File groupDir, String file, int maxChars) {
        if (groupDir == null || file == null || file.indexOf('/') >= 0 || file.indexOf('\\') >= 0
                || file.contains("..")) return null;
        File f = new File(groupDir, file);
        if (!f.isFile()) return null;
        int limit = maxChars <= 0 ? 1024 * 1024 : Math.min(maxChars, 1024 * 1024);
        BufferedReader r = null;
        try {
            r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8));
            char[] buf = new char[8192];
            StringBuilder sb = new StringBuilder();
            int n;
            while (sb.length() < limit && (n = r.read(buf, 0, Math.min(buf.length, limit - sb.length()))) > 0)
                sb.append(buf, 0, n);
            return sb.toString();
        } catch (Exception e) {
            return null;
        } finally {
            if (r != null) try { r.close(); } catch (Exception ignored) { /* 关闭失败无需处理 */ }
        }
    }

    /** 把某个组按名字定位（供 API 还原/预览），限定在历史根目录内。 */
    public static File groupByName(String name) {
        if (name == null || name.isEmpty() || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0
                || name.contains("..")) return null;
        File d = new File(root(), name);
        if (!d.isDirectory() || !new File(d, "manifest.txt").isFile()) return null;
        return d;
    }

    /** 写原版到不可变保险库（backupLocked 内部调用）。 */
    private static void sealOrigin(File src, File groupCopy) {
        try {
            File vault = originVault();
            if (!vault.isDirectory() && !vault.mkdirs()) return;
            File dest = new File(vault, hash8(src.getAbsolutePath()) + "__" + groupCopy.getName());
            if (dest.isFile()) return; // 保险库已有，绝不覆盖
            IoUtil.copyFile(src, dest);
            try {
                dest.setWritable(false);
            } catch (Exception ex) {
                // 只读属性设不上不影响内容完整性，记一条调试即可
                Log.debug("history", "保险库文件设为只读失败: " + dest + " (" + ex + ")");
            }
        } catch (Exception ex) {
            // v3.17.2：保险库写失败意味着"原版不可变副本"没落盘。
            // 这是数据安全问题，必须让用户看到，不能静默。
            Log.warn("history", "写入原版保险库失败: " + src + " (" + ex + ")");
        }
    }

    // ---------- 查询 ----------

    /** 列出全部文件组（按最近活动时间倒序） */
    public static List<Group> groups() {
        List<Group> out = new ArrayList<Group>();
        File root = root();
        File[] ds = root.listFiles();
        if (ds == null) return out;
        for (File d : ds) {
            if (!d.isDirectory() || !new File(d, "manifest.txt").isFile()) continue;
            String source = readSource(d);
            out.add(new Group(d, source == null ? d.getName() : source, versions(d)));
        }
        Collections.sort(out, new Comparator<Group>() {
            public int compare(Group a, Group b) {
                return b.lastTs().compareTo(a.lastTs());
            }
        });
        return out;
    }

    /** 组内版本列表（manifest 顺序 = 时间顺序） */
    public static List<Version> versions(File groupDir) {
        List<Version> out = new ArrayList<Version>();
        File mf = new File(groupDir, "manifest.txt");
        if (!mf.isFile()) return out;
        BufferedReader r = null;
        try {
            r = new BufferedReader(new InputStreamReader(new FileInputStream(mf), StandardCharsets.UTF_8));
            String line;
            while ((line = r.readLine()) != null) {
                if (!line.startsWith("v|")) continue;
                String[] p = line.split("\\|", -1);
                if (p.length < 5) continue;
                long size = 0;
                try {
                    size = Long.parseLong(p[3]);
                } catch (Exception ex) {
                    // 单行 size 坏了只影响显示的大小，不影响版本可用性
                    Log.debug("history", "manifest 中 size 无法解析: " + p[3]);
                }
                out.add(new Version(p[1], p[2], size, p[4], p[5]));
            }
        } catch (Exception ex) {
            // v3.17.2：这里吞掉异常会让历史面板显示"没有任何版本"，
            // 用户会误以为历史记录丢了。必须留痕。
            Log.warn("history", "读取 manifest 失败（历史列表可能不完整）: " + mf + " (" + ex + ")");
        } finally {
            if (r != null) try { r.close(); } catch (Exception ignored) { /* 关闭失败无需处理 */ }
        }
        return out;
    }

    // ---------- 还原 ----------

    /**
     * 把组内某个版本还原到源文件。
     * 还原前先把当前内容备份一版（restore 类型），防还原错回不去。
     * @return 源文件绝对路径；失败抛异常
     */
    public static String restore(File groupDir, Version v) throws Exception {
        if (v == null || "-".equals(v.file)) throw new IOException("该条目只是记录，没有可还原的文件内容");
        String source = readSource(groupDir);
        if (source == null) throw new IOException("manifest 缺少源路径，无法还原");
        File target = new File(source);
        File verFile = new File(groupDir, v.file);
        // v3.12.0：原版组内文件万一被清理，回退到不可变保险库
        if (!verFile.isFile() && "origin".equals(v.type)) {
            File sealed = new File(originVault(), hash8(source) + "__" + v.file);
            if (sealed.isFile()) verFile = sealed;
        }
        if (!verFile.isFile()) throw new IOException("版本文件不存在: " + v.file);
        synchronized (HistoryStore.class) {
            if (!verFile.isFile()) throw new IOException("版本文件不存在: " + v.file);
            // 还原前备份当前态（不触发滚动清理，防止清掉正要还原的版本）
            if (target.isFile()) backupLocked(target, "restore", "还原「" + v.ts + "」版本前", groupDir, false);
            IoUtil.copyFile(verFile, target);
            appendManifest(groupDir, new Version("record", now(), verFile.length(), "-",
                    "已还原版本 " + v.file + " → " + source));
        }
        return source;
    }

    // ---------- v3.2.0 手动清理入口 ----------

    /** 清空全部备份目录；返回释放的字节数（统计在删除前算好） */
    public static long wipeAll() {
        long freed;
        synchronized (HistoryStore.class) {
            freed = sizeOf(root());
            File[] ds = root().listFiles();
            // v3.12.0：不可变原版保险库永不删除
            if (ds != null) for (File d : ds) if (!isVault(d)) deleteTree(d);
        }
        lastBackupAt.clear();
        return freed;
    }

    /** 是否为不可变原版保险库目录（任何清理都跳过）。 */
    private static boolean isVault(File d) {
        return d != null && originVault().getAbsolutePath().equals(d.getAbsolutePath());
    }

    /** 清空某个文件组的全部版本；返回释放的字节数 */
    public static long wipeGroup(File groupDir) {
        if (groupDir == null || !groupDir.isDirectory()) return 0;
        long freed;
        synchronized (HistoryStore.class) {
            freed = sizeOf(groupDir);
            deleteTree(groupDir);
        }
        return freed;
    }

    /** 立即按当前设置跑一轮清理（同步执行，供"清理过期"按钮）；返回释放的字节数（近似=清理前总大小-清理后总大小） */
    public static long cleanNow() {
        long before, after;
        synchronized (HistoryStore.class) {
            before = sizeOf(root());
            cleanupLocked();
            after = sizeOf(root());
        }
        return before - after;
    }

    // ---------- 内部实现 ----------

    /** v3.2.0 保存节流：源路径 → 上次备份时间（autosave 不节流，靠 CRC 去重兜底） */
    private static final java.util.HashMap<String, Long> lastBackupAt =
            new java.util.HashMap<String, Long>();

    /** 实际执行备份（调用方需持 HistoryStore.class 锁）；返回备份文件 */
    private static File backupLocked(File src, String type, String note, File group) {
        return backupLocked(src, type, note, group, true);
    }

    /**
     * 实际执行备份。
     * @param trim 备份后是否做滚动清理——还原前备份传 false，避免清掉正要还原的版本
     */
    private static File backupLocked(File src, String type, String note, File group, boolean trim) {
        try {
            long crc = crcOf(src);
            // 与最近一版内容相同则跳过（反复保存不重复占空间）
            List<Version> vs = versions(group);
            if (!vs.isEmpty()) {
                Version last = vs.get(vs.size() - 1);
                File lastFile = new File(group, last.file);
                if (lastFile.isFile() && crcOf(lastFile) == crc) return null;
            }
            String ts = now();
            String ext = extOf(src.getName());
            File out = new File(group, type + "_" + ts + (ext.isEmpty() ? "" : "." + ext));
            IoUtil.copyFile(src, out);
            // v3.12.0：原版同时封存到不可变保险库，任何清理/清空/覆盖都动不了它
            if ("origin".equals(type)) sealOrigin(src, out);
            appendManifest(group, new Version(type, ts, out.length(), out.getName(),
                    note == null ? "" : note));
            if (trim) rollingTrimLocked(group);
            cleanupAsync();
            return out;
        } catch (Exception e) {
            return null; // 备份失败不打断主流程（保存/打开优先）
        }
    }

    /**
     * 每文件滚动窗口：非 origin 版本超过 keep() 时，从最旧开始删除（文件 + manifest 行重写）。
     * 调用方需持锁。
     */
    private static void rollingTrimLocked(File group) {
        List<Version> vs = versions(group);
        List<Version> keepList = new ArrayList<Version>();
        List<Version> droppable = new ArrayList<Version>();
        for (Version v : vs) {
            if ("origin".equals(v.type) || "-".equals(v.file)) keepList.add(v);
            else droppable.add(v);
        }
        while (droppable.size() > keep()) {
            Version drop = droppable.remove(0);
            new File(group, drop.file).delete();
        }
        if (droppable.size() == vs.size()) return; // 没删东西就不用重写
        keepList.addAll(droppable);
        writeManifest(group, keepList);
    }

    /**
     * 三层清理：时间过期（整组）→ 全局预算（最久未动的组整组淘汰）→ 每组滚动窗口。
     * 后台线程执行，不持 EDT。
     */
    public static void cleanupAsync() {
        Thread t = new Thread(new Runnable() {
            public void run() {
                try {
                    synchronized (HistoryStore.class) {
                        cleanupLocked();
                    }
                } catch (Exception ignored) {
                }
            }
        }, "history-cleanup");
        t.setDaemon(true);
        t.start();
    }

    private static void cleanupLocked() {
        File root = root();
        File[] ds = root.listFiles();
        if (ds == null) return;
        long now = System.currentTimeMillis();
        long exp = expireMs();
        List<File> alive = new ArrayList<File>();
        // 1) 时间过期：整组删除（含原版——过期的东西留原版意义不大且占预算）；0=永不过期跳过
        //    v3.12.0：.origins 不可变保险库永远跳过
        for (File d : ds) {
            if (!d.isDirectory() || isVault(d)) continue;
            if (!new File(d, "manifest.txt").isFile()) { deleteTree(d); continue; }
            if (exp > 0 && now - d.lastModified() > exp) deleteTree(d);
            else alive.add(d);
        }
        // 2) 全局预算：按最近修改时间从旧到新整组淘汰（至少留一组）
        long total = 0;
        final List<Object[]> sized = new ArrayList<Object[]>(); // [0]=File 目录 [1]=Long 大小
        for (File d : alive) {
            long s = sizeOf(d);
            total += s;
            sized.add(new Object[]{d, new Long(s)});
        }
        Collections.sort(sized, new Comparator<Object[]>() {
            public int compare(Object[] a, Object[] b) {
                File da = (File) a[0], db = (File) b[0];
                return Long.valueOf(da.lastModified()).compareTo(db.lastModified());
            }
        });
        int idx = 0;
        while (total > budgetBytes() && idx < sized.size() - 1) {
            File d = (File) sized.get(idx)[0];
            total -= (Long) sized.get(idx)[1];
            deleteTree(d);
            idx++;
        }
        // 3) 每组滚动窗口
        for (; idx < sized.size(); idx++) {
            File d = (File) sized.get(idx)[0];
            List<Version> vs = versions(d);
            List<Version> keepList = new ArrayList<Version>();
            List<Version> droppable = new ArrayList<Version>();
            for (Version v : vs) {
                if ("origin".equals(v.type) || "-".equals(v.file)) keepList.add(v);
                else droppable.add(v);
            }
            boolean changed = false;
            while (droppable.size() > keep()) {
                Version drop = droppable.remove(0);
                new File(d, drop.file).delete();
                changed = true;
            }
            if (changed) {
                keepList.addAll(droppable);
                writeManifest(d, keepList);
            }
        }
    }

    /** 找到（或创建）源文件所属组目录：<安全文件名>_<路径hash8>；新建时立即写入含 source 的初始 manifest */
    private static File groupFor(File src, boolean create) {
        String name = src.getName();
        String safe = name.replaceAll("[\\\\/:*?\"<>|]", "_");
        if (safe.length() > 40) safe = safe.substring(0, 40);
        String hash = hash8(src.getAbsolutePath());
        File dir = new File(root(), safe + "_" + hash);
        if (!dir.isDirectory()) {
            if (!create) return null;
            if (!dir.mkdirs() && !dir.isDirectory()) return null;
        }
        File mf = new File(dir, "manifest.txt");
        if (!mf.isFile()) {
            // 初始 manifest：先固定 source 行，后续每次重写都从这里保留（writeManifest 依赖它）
            BufferedWriter w = null;
            try {
                w = new BufferedWriter(new OutputStreamWriter(
                        new FileOutputStream(mf), StandardCharsets.UTF_8));
                w.write("group=" + dir.getName());
                w.newLine();
                w.write("source=" + src.getAbsolutePath());
                w.newLine();
            } catch (Exception ignored) {
            } finally {
                if (w != null) try { w.close(); } catch (Exception ignored) { /* 关闭失败无需处理 */ }
            }
        }
        return dir;
    }

    private static String readSource(File groupDir) {
        BufferedReader r = null;
        try {
            r = new BufferedReader(new InputStreamReader(
                    new FileInputStream(new File(groupDir, "manifest.txt")), StandardCharsets.UTF_8));
            String line;
            while ((line = r.readLine()) != null)
                if (line.startsWith("source=")) return line.substring(7);
        } catch (Exception ignored) {
        } finally {
            if (r != null) try { r.close(); } catch (Exception ignored) { /* 关闭失败无需处理 */ }
        }
        return null;
    }

    private static void appendManifest(File group, Version v) {
        List<Version> vs = versions(group);
        vs.add(v);
        writeManifest(group, vs);
    }

    private static void writeManifest(File group, List<Version> vs) {
        // 先读旧 source 再截断重写：FileOutputStream 打开即清空文件，读晚了永远拿不到
        String source = readSourceKeep(group);
        BufferedWriter w = null;
        try {
            w = new BufferedWriter(new OutputStreamWriter(
                    new FileOutputStream(new File(group, "manifest.txt")), StandardCharsets.UTF_8));
            w.write("group=" + group.getName());
            w.newLine();
            if (source != null) {
                w.write("source=" + source);
                w.newLine();
            }
            for (Version v : vs) {
                w.write("v|" + v.type + "|" + v.ts + "|" + v.size + "|" + v.file + "|" + safeLine(v.note));
                w.newLine();
            }
        } catch (Exception ignored) {
        } finally {
            if (w != null) try { w.close(); } catch (Exception ignored) { /* 关闭失败无需处理 */ }
        }
    }

    /** 重写 manifest 时保留原 source 行（readSource 会关流，这里直接重读一次） */
    private static String readSourceKeep(File groupDir) {
        return readSource(groupDir);
    }

    private static String safeLine(String s) {
        return s == null ? "" : s.replace('\n', ' ').replace('\r', ' ').replace('|', '/');
    }

    /** 版本时间戳：精确到毫秒——连续保存/还原会落同一秒，秒级会撞名互覆 */
    private static String now() {
        return new java.text.SimpleDateFormat("yyyyMMdd-HHmmss-SSS").format(new java.util.Date());
    }

    private static String extOf(String name) {
        int i = name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1);
    }

    private static String hash8(String s) {
        CRC32 c = new CRC32();
        c.update(s.getBytes(StandardCharsets.UTF_8));
        return String.format("%08x", c.getValue());
    }

    private static long crcOf(File f) throws IOException {
        CRC32 c = new CRC32();
        FileInputStream in = new FileInputStream(f);
        try {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) c.update(buf, 0, n);
        } finally {
            in.close();
        }
        return c.getValue();
    }

    private static long sizeOf(File d) {
        long total = 0;
        File[] fs = d.listFiles();
        if (fs != null) for (File f : fs) {
            if (f.isFile()) total += f.length();
            else if (f.isDirectory()) total += sizeOf(f);
        }
        return total;
    }

    private static void deleteTree(File d) {
        File[] fs = d.listFiles();
        if (fs != null) for (File f : fs) {
            if (f.isDirectory()) deleteTree(f);
            else f.delete();
        }
        d.delete();
    }

    private static String fmtSize(long n) {
        if (n < 1024) return n + "B";
        if (n < 1024 * 1024) return (n / 1024) + "KB";
        return String.format("%.1fMB", n / 1024.0 / 1024.0);
    }
}
